"""Check the first screen and phone form in the compiled Android resource table."""

import re
import sys

# English lives in the default configuration.
LOCALES = {"", "uk-rUA", "ru-rRU", "pl-rPL", "es", "de", "fr", "pt-rBR", "tr-rTR", "ar", "be", "kk"}
STRINGS = """
MZWelcomeStart MZWelcomeHelloText MZWelcomePrivacy MZWelcomePrivacyText
MZWelcomeLook MZWelcomeLookText MZWelcomePlugins MZWelcomePluginsText
YourNumber StartText Country PhoneNumber LoginAccessibilityCountryCode AllowFillNumber
Continue AccDescrSwitchToDayTheme AccDescrSwitchToNightTheme Done SyncContacts
WrongCountry YourPhone StartTextPasskey SyncContactsOn SyncContactsOff
""".split()


def missing_translations(lines):
    found = {name: set() for name in STRINGS}
    current = None
    for line in lines:
        line = line.strip()
        if line.startswith("resource "):
            resource = re.match(r"resource \S+ string/(\w+)", line)
            current = found.get(resource[1]) if resource else None
        elif current is not None and line.startswith("("):
            locale, sep, value = line[1:].partition(") ")
            if sep and value and value != '""':
                current.add(locale)
    return {name: LOCALES - locales for name, locales in found.items() if not LOCALES <= locales}


if __name__ == "__main__":
    missing = missing_translations(sys.stdin)
    for name, locales in missing.items():
        labels = ", ".join(sorted(locale or "default" for locale in locales))
        print(f"::error::APK is missing {name} translations for {labels}")
    if missing:
        sys.exit(1)
    print(f"Verified {len(STRINGS)} first-run strings in {len(LOCALES)} languages in the APK.")
