"""Builds the "i" explanations of MZGram's settings.

  python Tools/setting-info/build.py          check the data and write the Java list and the strings
  python Tools/setting-info/build.py check    only check

The data is in Tools/setting-info/*.txt, one block per settings row:

  ## rowKey OtherKey
  scene: chat|hdr|in|out(t,k,+e)
  en: What the setting does, in one or two plain sentences.
  uk: Те саме українською.
  labels.en: Small|Big          (optional: names of the two pictures instead of Off / On)
  labels.uk: Малі|Великі

A row is found by its key: the addRow() key on MZGram's screens, the config key on the core
screens. When one setting is on both, list both keys after ##. The scene line is described in
InfoScene.java. Any of the app's 12 languages may be given;
a language without a text shows the English one.
"""
import glob
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
DATA = os.path.join(ROOT, "Tools", "setting-info")
JAVA = os.path.join(ROOT, "TMessagesProj", "src", "main", "java", "org", "mzgram", "settings", "info")
RES = os.path.join(ROOT, "TMessagesProj", "src", "main", "res")
LANGS = {"en": "values", "uk": "values-uk-rUA", "ru": "values-ru-rRU", "pl": "values-pl-rPL", "es": "values-es",
         "de": "values-de", "fr": "values-fr", "pt": "values-pt-rBR", "tr": "values-tr-rTR", "ar": "values-ar",
         "be": "values-be", "kk": "values-kk"}
BS = chr(92)

# The words of the sheet itself, in every language.
SHARED = {
    "MZInfoWhatIsThis": {"en": "What is this?", "uk": "Що це?", "ru": "Что это?", "pl": "Co to jest?",
                         "es": "¿Qué es esto?", "de": "Was ist das?", "fr": "Qu’est-ce que c’est ?",
                         "pt": "O que é isto?", "tr": "Bu nedir?", "ar": "ما هذا؟", "be": "Што гэта?",
                         "kk": "Бұл не?"},
    "MZInfoOff": {"en": "Off", "uk": "Вимкнено", "ru": "Выключено", "pl": "Wyłączone", "es": "Desactivado",
                  "de": "Aus", "fr": "Désactivé", "pt": "Desativado", "tr": "Kapalı", "ar": "متوقف",
                  "be": "Выключана", "kk": "Өшірулі"},
    "MZInfoOn": {"en": "On", "uk": "Увімкнено", "ru": "Включено", "pl": "Włączone", "es": "Activado",
                 "de": "An", "fr": "Activé", "pt": "Ativado", "tr": "Açık", "ar": "مفعّل", "be": "Уключана",
                 "kk": "Қосулы"},
    "MZInfoNow": {"en": "Now", "uk": "Зараз", "ru": "Сейчас", "pl": "Teraz", "es": "Ahora", "de": "Jetzt",
                  "fr": "Actuel", "pt": "Agora", "tr": "Şu an", "ar": "الآن", "be": "Цяпер", "kk": "Қазір"},
    "MZInfoTurnOn": {"en": "Turn on", "uk": "Увімкнути", "ru": "Включить", "pl": "Włącz", "es": "Activar",
                     "de": "Einschalten", "fr": "Activer", "pt": "Ativar", "tr": "Aç", "ar": "تفعيل",
                     "be": "Уключыць", "kk": "Қосу"},
    "MZInfoTurnOff": {"en": "Turn off", "uk": "Вимкнути", "ru": "Выключить", "pl": "Wyłącz", "es": "Desactivar",
                      "de": "Ausschalten", "fr": "Désactiver", "pt": "Desativar", "tr": "Kapat", "ar": "إيقاف",
                      "be": "Выключыць", "kk": "Өшіру"},
    "MZInfoExample": {"en": "Example", "uk": "Приклад", "ru": "Пример", "pl": "Przykład", "es": "Ejemplo",
                      "de": "Beispiel", "fr": "Exemple", "pt": "Exemplo", "tr": "Örnek", "ar": "مثال",
                      "be": "Прыклад", "kk": "Мысал"},
    "MZInfoBefore": {"en": "Usual", "uk": "Звичайно", "ru": "Обычно", "pl": "Zwykle", "es": "Normal",
                     "de": "Normal", "fr": "Normal", "pt": "Normal", "tr": "Normal", "ar": "عادي",
                     "be": "Звычайна", "kk": "Әдеттегі"},
    "MZInfoAfter": {"en": "Changed", "uk": "Змінено", "ru": "Изменено", "pl": "Zmienione", "es": "Cambiado",
                    "de": "Geändert", "fr": "Modifié", "pt": "Alterado", "tr": "Değişmiş", "ar": "بعد التغيير",
                    "be": "Зменена", "kk": "Өзгертілген"},
    "MZInfoShowButtons": {"en": "Show “i” next to settings", "uk": "Показувати «і» біля налаштувань",
                          "ru": "Показывать «i» рядом с настройками", "pl": "Pokazuj „i” przy ustawieniach",
                          "es": "Mostrar «i» junto a los ajustes", "de": "„i“ neben Einstellungen zeigen",
                          "fr": "Afficher « i » à côté des réglages", "pt": "Mostrar “i” ao lado das definições",
                          "tr": "Ayarların yanında “i” göster", "ar": "إظهار «i» بجانب الإعدادات",
                          "be": "Паказваць «і» побач з наладамі", "kk": "Баптаулардың жанында «i» көрсету"},
    "MZInfoShowButtonsInfo": {"en": "Tap it to see on a picture what a setting changes.",
                              "uk": "Натисніть його, щоб побачити на картинці, що змінює налаштування.",
                              "ru": "Нажмите на него, чтобы увидеть на картинке, что меняет настройка.",
                              "pl": "Dotknij go, aby zobaczyć na obrazku, co zmienia ustawienie.",
                              "es": "Tócalo para ver en una imagen qué cambia un ajuste.",
                              "de": "Tippe darauf, um auf einem Bild zu sehen, was eine Einstellung ändert.",
                              "fr": "Touchez-le pour voir sur une image ce que change un réglage.",
                              "pt": "Toque nele para ver numa imagem o que uma definição muda.",
                              "tr": "Bir ayarın neyi değiştirdiğini resimde görmek için ona dokunun.",
                              "ar": "اضغط عليه لترى في صورة ما الذي يغيّره الإعداد.",
                              "be": "Націсніце на яго, каб убачыць на малюнку, што змяняе налада.",
                              "kk": "Баптау нені өзгертетінін суреттен көру үшін оны түртіңіз."},
}

# What each picture may contain, so a typo is caught here and not on a phone.
ICON_OPTIONS = "__icons__"
ELEMENTS = {
    "chat": {
        "hdr": {"av", "noav", "st", "nost", "online", "typing", "bk", "pill", "c", ICON_OPTIONS},
        "inp": {"emo", "txt", "ph", "sendas", "pill", ICON_OPTIONS},
        "menu": {"react", "sep", "glass", ICON_OPTIONS},
        "pinbar": set(),
        "in": {"w", "l", "rad", "fs", "nm", "fw", "rp", "img", "ih", "blur", "voice", "speed", "file", "tr", "lnk",
               "t", "k", "e", "em", "dm", "id", "pin", "views", "r", "kb", "av", "sel", "spoil", "link", "fwd", "tip", "ew", "rpc", "rpb", "rpe", "tail", "share", "fade"},
        "svc": {"w", "t"},
        "stk": {"out", "s", "e", "t"},
        "round": {"s", "out"},
        "gap": {"h"},
        "down": set(),
        "greet": {"s"},
        "pnl": {"grp", "trend"},
        "att": {"cam", "money"},
    },
    "list": {
        "hdr": {"back", "nomenu", "t", "es", "c", "snow", "compact", ICON_OPTIONS},
        "search": set(),
        "tabs": {"n", "ic", "cnt", "bottom", "all"},
        "stories": set(),
        "row": {"n", "rad", "mini", "pinbg", "story", "online", "sel", "secret", "ver", "mute", "not", "ticks", "draft", "media",
                "typing", "l", "badge", "pin", "mention", "open"},
        "banner": {"i"},
        "fab": {"cam", "sq"},
        "nav": {"n", "act", "nolbl", "ios"},
    },
    "profile": {
        "phdr": {"story", "nost"},
        "pbtn": {ICON_OPTIONS},
        "prow": {"i", "t", "h", "music"},
    },
    "drawer": {"drawer": {"sep", ICON_OPTIONS}},
    "notif": {"ntf": {"n", "act", "hide", "img", "noav"}},
    "settings": {"shdr": set(), "srow": {"i", "t", "sub", "sw", "val", "info"}, "sgap": set(), "sect": {"r", "div", "sep"}},
    "media": {"photo": {"video"}, "mtop": {ICON_OPTIONS}, "ctrl": {"speed", ICON_OPTIONS}},
    "cap": {"cap": {"i", "x", "t"}},
}
ELEMENTS["chat"]["out"] = ELEMENTS["chat"]["in"]
ELEMENTS["list"]["arch"] = ELEMENTS["list"]["row"]
ELEMENTS["list"]["saved"] = ELEMENTS["list"]["row"]
ELEMENTS["profile"]["pcard"] = ELEMENTS["profile"]["prow"]
ICON_VALUES = {"i"}


def icon_names():
    src = open(os.path.join(JAVA, "InfoSceneView.java"), encoding="utf-8").read()
    body = src[src.index("static int iconRes"):]
    return set(re.findall(r'case "([a-z0-9]+)":', body))


def split(text, sep):
    parts, depth, start = [], 0, 0
    for i, c in enumerate(text):
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        elif c == sep and depth == 0:
            parts.append(text[start:i])
            start = i + 1
    parts.append(text[start:])
    return parts


def part(text):
    body = text.lstrip("+-*").strip()
    name, _, value = body.partition("=")
    return name.strip(), value.strip()


def check_scene(key, scene, icons):
    errors = []
    if scene.count("(") != scene.count(")"):
        return [f"{key}: brackets do not match"]
    chunks = split(scene, "|")
    frame = chunks[0].strip()
    if frame not in ELEMENTS:
        return [f"{key}: unknown picture '{frame}'"]
    known = ELEMENTS[frame]
    for chunk in chunks[1:]:
        chunk = chunk.strip()
        if not chunk:
            continue
        head, _, rest = chunk.partition("(")
        name, _ = part(head)
        if name not in known:
            errors.append(f"{key}: '{name}' is not part of a {frame} picture")
            continue
        allowed = known[name]
        for option in split(rest.rstrip(")"), ",") if rest else []:
            option = option.strip()
            if not option:
                continue
            oname, value = part(option)
            if oname in allowed:
                if oname in ICON_VALUES and value and value not in icons:
                    errors.append(f"{key}: no icon '{value}'")
                continue
            if ICON_OPTIONS in allowed and oname in icons:
                continue
            errors.append(f"{key}: '{oname}' is not an option of {name}")
    return errors


def res_name(key):
    return "MZInfo_" + re.sub(r"[^A-Za-z0-9_]", "_", key)


def load():
    entries, order, errors, owner = {}, [], [], {}
    for path in sorted(glob.glob(os.path.join(DATA, "*.txt"))):
        current = None
        for number, line in enumerate(open(path, encoding="utf-8"), 1):
            line = line.rstrip("\n")
            if not line.strip() or line.startswith("#") and not line.startswith("## "):
                continue
            if line.startswith("## "):
                keys = line[3:].split()
                key = keys[0]
                for k in keys:
                    if k in owner:
                        errors.append(f"{os.path.basename(path)}:{number}: {k} is there twice")
                    owner[k] = key
                current = {"_file": os.path.basename(path), "_keys": keys}
                entries[key] = current
                order.append(key)
                continue
            if current is None:
                errors.append(f"{os.path.basename(path)}:{number}: text before the first ## key")
                continue
            field, sep, value = line.partition(":")
            if not sep:
                errors.append(f"{os.path.basename(path)}:{number}: not a 'field: value' line")
                continue
            current[field.strip()] = value.strip()
    return entries, order, errors


def esc(t):
    t = t.replace("&", "&amp;").replace("<", "&lt;")
    t = t.replace(BS, BS + BS).replace("'", BS + "'").replace('"', BS + '"')
    t = t.replace("\n", BS + "n")
    return t


def java_string(t):
    return '"' + t.replace(BS, BS + BS).replace('"', BS + '"') + '"'


def main():
    only_check = len(sys.argv) > 1 and sys.argv[1] == "check"
    entries, order, errors = load()
    icons = icon_names()
    for key in order:
        e = entries[key]
        for lang in ("en", "uk"):
            if not e.get(lang):
                errors.append(f"{key}: no {lang} text")
        for field in e:
            if field.startswith("_") or field == "scene":
                continue
            base = field.split(".")[-1] if field.startswith("labels.") else field
            if base not in LANGS:
                errors.append(f"{key}: unknown field '{field}'")
        if e.get("scene"):
            errors.extend(check_scene(key, e["scene"], icons))
        if ("labels.en" in e) != ("labels.uk" in e):
            errors.append(f"{key}: labels need both en and uk")
        for field in e:
            if field.startswith("labels.") and e[field].count("|") != 1:
                errors.append(f"{key}: {field} must be 'off name|on name'")
    if errors:
        print("\n".join(errors))
        sys.exit(f"{len(errors)} problem(s)")
    print(f"{len(order)} settings explained, data is fine")
    if only_check:
        return

    # The Java list.
    lines = []
    for key in order:
        e = entries[key]
        scene = java_string(e["scene"]) if e.get("scene") else "null"
        n = res_name(key)
        if "labels.en" in e:
            made = f'new SettingInfo(R.string.{n}, {scene}, R.string.{n}_off, R.string.{n}_on)'
        else:
            made = f'new SettingInfo(R.string.{n}, {scene})'
        if len(e["_keys"]) == 1:
            lines.append(f'        m.put({java_string(key)}, {made});')
        else:
            lines.append(f'        put(m, {made}, {", ".join(java_string(k) for k in e["_keys"])});')
    java = (
        "package org.mzgram.settings.info;\n\n"
        "import org.telegram.messenger.R;\n\n"
        "import java.util.HashMap;\n\n"
        "/** Generated by Tools/setting-info/build.py from Tools/setting-info/*.txt. Do not edit by hand. */\n"
        "final class SettingInfoRegistry {\n\n"
        "    private SettingInfoRegistry() {\n    }\n\n"
        "    private static void put(HashMap<String, SettingInfo> m, SettingInfo info, String... keys) {\n"
        "        for (String key : keys) {\n"
        "            m.put(key, info);\n"
        "        }\n"
        "    }\n\n"
        "    static void fill(HashMap<String, SettingInfo> m) {\n"
        + "\n".join(lines) + "\n"
        "    }\n"
        "}\n"
    )
    with open(os.path.join(JAVA, "SettingInfoRegistry.java"), "w", encoding="utf-8", newline="\n") as f:
        f.write(java)

    # The strings, one file per language.
    for lang, folder in LANGS.items():
        out = ['<?xml version="1.0" encoding="utf-8"?>',
               "<!-- Generated by Tools/setting-info/build.py. Do not edit by hand. -->",
               "<resources>"]
        for name, per in SHARED.items():
            out.append(f'    <string name="{name}">{esc(per[lang])}</string>')
        for key in order:
            e = entries[key]
            text = e.get(lang)
            if text:
                out.append(f'    <string name="{res_name(key)}">{esc(text)}</string>')
            labels = e.get("labels." + lang)
            if labels:
                off, on = labels.split("|")
                out.append(f'    <string name="{res_name(key)}_off">{esc(off.strip())}</string>')
                out.append(f'    <string name="{res_name(key)}_on">{esc(on.strip())}</string>')
        out.append("</resources>")
        path = os.path.join(RES, folder, "strings_mz_info.xml")
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write("\n".join(out) + "\n")
    print("wrote SettingInfoRegistry.java and strings_mz_info.xml in", len(LANGS), "languages")


if __name__ == "__main__":
    main()
