"""Public ``mzpackcore.localization`` module: MzPack strings (MZGram layout)."""

from mzpack_runtime.localization import (
    DEFAULT_LOCALE,
    Strings,
    get_current_locale,
    load_strings_from_dir,
    load_strings_from_zip,
    locale_from_filename,
    set_locale_override,
)
from mzpack_runtime.facade import gen
from mzpack_runtime.utils import LazyDict

MZPACK_ID = "mzpackcore"
_debug_logs = False

_PROXIES = frozenset((
    "Callback",
    "Callback2",
    "Callback3",
    "CallbackReturn",
    "OnClickListener",
    "Runnable",
))

__all__ = (
    "DEFAULT_LOCALE",
    "MZPACK_ID",
    "Callback",
    "Callback2",
    "Callback3",
    "CallbackReturn",
    "LazyDict",
    "OnClickListener",
    "Runnable",
    "Strings",
    "dlog",
    "gen",
    "get_current_locale",
    "load_strings_from_dir",
    "load_strings_from_zip",
    "locale_from_filename",
    "set_locale_override",
    "strings",
)


def dlog(msg: str) -> None:
    if not _debug_logs:
        return
    try:
        from android_utils import log
        log(msg)
    except Exception:
        print(msg)


def __getattr__(name):
    if name not in _PROXIES:
        raise AttributeError(f"module {__name__!r} has no attribute {name!r}")
    import mzpackcore

    value = getattr(mzpackcore, name)
    globals()[name] = value
    return value


strings = Strings(all_strings={
    "en": {
        "allowed_extensions": "Allowed archive extensions",
        "allowed_extensions_desc": "Comma separated list of allowed archive extensions. For example: mzpack,plugin",
        "archive_password_title": "Archive encryption password",
        "enter_password": "Enter password",
        "decrypt": "Decrypt",
        "failed_validate": "Failed to validate plugin",
        "error_plural": ["error", "errors", "errors"],
        "copy": "Copy",
        "failed_install": "Failed to install plugin",
        "version": "Version",
        "trusted_source": "Trusted source",
        "unknown_source": "Unknown source",
        "update_plugin": "Update plugin",
        "install_plugin": "Install plugin",
        "install_required_plugins": "Required plugins are missing",
        "update_required_plugins": "Required plugins are missing",
        "install_required_desc": "This plugin needs extra plugins to work properly",
        "update_required_desc": "This plugin needs extra plugins to work properly",
        "language": "Force language for plugin texts (en/uk/...)",
        "language_desc": "Set empty to use app language",
        "debug_logs": "Debug logs",
        "debug_logs_desc": "Enable verbose logging for MzPackCore",
        "install_from_file": "Install from file",
    },
    "ru": {
        "allowed_extensions": "Разрешённые расширения архивов",
        "allowed_extensions_desc": "Список разрешённых расширений архивов. Например: mzpack,plugin",
        "archive_password_title": "Пароль зашифрованного архива",
        "enter_password": "Введите пароль",
        "decrypt": "Расшифровать",
        "failed_validate": "Не удалось проверить плагин",
        "error_plural": ["ошибка", "ошибки", "ошибок"],
        "copy": "Копировать",
        "failed_install": "Не удалось установить плагин",
        "version": "Версия",
        "trusted_source": "Доверенный источник",
        "unknown_source": "Неизвестный источник",
        "update_plugin": "Обновить плагин",
        "install_plugin": "Установить плагин",
        "install_required_plugins": "Необходимо установить доп. плагины",
        "update_required_plugins": "Необходимо установить доп. плагины",
        "install_required_desc": "Для работы плагина нужны доп. плагины",
        "update_required_desc": "Для работы плагина нужны доп. плагины",
        "language": "Язык для плагинов (en/uk/...)",
        "language_desc": "Оставьте пустым, чтобы использовать язык приложения",
        "debug_logs": "Дебаг логи",
        "debug_logs_desc": "Включить подробное логирование MzPackCore",
        "install_from_file": "Установить из файла",
    },
    "uk": {
        "allowed_extensions": "Дозволені розширення архівів",
        "allowed_extensions_desc": "Дозволені розширення архівів через кому. Наприклад: mzpack,plugin",
        "archive_password_title": "Пароль зашифрованого архіву",
        "enter_password": "Введіть пароль",
        "decrypt": "Розшифрувати",
        "failed_validate": "Не вдалося перевірити плагін",
        "error_plural": ["помилка", "помилки", "помилок"],
        "copy": "Копіювати",
        "failed_install": "Не вдалося встановити плагін",
        "version": "Версія",
        "trusted_source": "Надійне джерело",
        "unknown_source": "Невідоме джерело",
        "update_plugin": "Оновити плагін",
        "install_plugin": "Встановити плагін",
        "install_required_plugins": "Потрібні додаткові плагіни",
        "update_required_plugins": "Потрібні додаткові плагіни",
        "install_required_desc": "Для роботи цього плагіна потрібні додаткові плагіни",
        "update_required_desc": "Для роботи цього плагіна потрібні додаткові плагіни",
        "language": "Мова текстів плагінів (en/uk/...)",
        "language_desc": "Залиште порожнім, щоб використовувати мову застосунку",
        "debug_logs": "Журнал налагодження",
        "debug_logs_desc": "Докладний журнал MzPackCore",
        "install_from_file": "Встановити з файлу",
    },
})
