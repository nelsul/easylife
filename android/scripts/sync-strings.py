#!/usr/bin/env python3
"""Writes the Android app's text table from the iOS String Catalogs, the one source of both apps.

Reads ios/EasyLife/Resources/Localizable.xcstrings, the kit's (ios/EasyLifeKit/.../Localizable.xcstrings)
and the widgets' (ios/EasyLifeWidgets/Localizable.xcstrings: they only add keys the app's catalogs don't
have) and writes android/core/src/main/assets/strings.json:

    {"pt-BR": {key: entry}, "en": {key: entry}}

Keys stay the iOS keys verbatim ("Hi, %@"), so Kotlin code ports iOS text as t("Hi, %@", name). Values
have Java format specifiers (%@ -> %s, %lld -> %d, %1$@ -> %1$s). An entry is a string, a plural
({"one": ..., "other": ...}) or substitutions ({"format": "... %#@items@", "subs": {"items": {"arg": 2,
"one": ..., "other": ...}}}). English entries are written only when they differ from the key (the code
shows a missing key as itself, like iOS).

Text only Android shows (a phone where iOS says iPhone) is in android/scripts/android-strings.json:
{key: {"pt-BR": ..., "en": ...}} ("en" only when it differs from the key). It is added after the
catalogs, and a key the catalogs already have is an error (put shared text in the iOS catalog).

Run it after changing the catalogs: python3 android/scripts/sync-strings.py
"""
import json
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
CATALOGS = [
    "ios/EasyLife/Resources/Localizable.xcstrings",
    "ios/EasyLifeKit/Sources/EasyLifeKit/Localizable.xcstrings",
]
ANDROID_ONLY = "android/scripts/android-strings.json"
# The widgets' words (Android draws its widgets and shopping notification in the app): keys the
# catalogs above don't have.
EXTRA_CATALOGS = [
    "ios/EasyLifeWidgets/Localizable.xcstrings",
]
OUT = "android/core/src/main/assets/strings.json"

SPEC = re.compile(r"%(\d+\$)?(@|lld|ld|d|lf|f)")


def convert(s):
    """iOS format specifiers to Java's."""
    def repl(m):
        pos = m.group(1) or ""
        kind = m.group(2)
        if kind == "@":
            return "%" + pos + "s"
        if kind in ("lf", "f"):
            return "%" + pos + "f"
        return "%" + pos + "d"
    return SPEC.sub(repl, s)


def plural_forms(variations):
    return {form: convert(v["stringUnit"]["value"]) for form, v in variations["plural"].items()}


def entry(loc):
    """One localization (a stringUnit, plural variations, or substitutions) as a table entry."""
    if "substitutions" in loc:
        subs = {}
        for name, sub in loc["substitutions"].items():
            arg = int(sub.get("argNum", 1))
            spec = "s" if sub.get("formatSpecifier") == "@" else "d"
            forms = {}
            for form, v in sub["variations"]["plural"].items():
                forms[form] = convert(v["stringUnit"]["value"].replace("%arg", "%" + str(arg) + "$" + spec))
            subs[name] = dict(arg=arg, **forms)
        return {"format": convert(loc["stringUnit"]["value"]), "subs": subs}
    if "variations" in loc:
        return plural_forms(loc["variations"])
    if "stringUnit" in loc:
        return convert(loc["stringUnit"]["value"])
    return None


def main():
    pt, en = {}, {}
    seen = set()
    for path in CATALOGS + EXTRA_CATALOGS:
        with open(os.path.join(ROOT, path), encoding="utf-8") as f:
            catalog = json.load(f)
        extra = path in EXTRA_CATALOGS
        for key, value in catalog["strings"].items():
            if extra and key in seen:
                continue
            if not extra:
                seen.add(key)
            locs = value.get("localizations", {})
            if "pt-BR" in locs:
                e = entry(locs["pt-BR"])
                if e is not None:
                    pt[key] = e
            if "en" in locs:
                e = entry(locs["en"])
                if e is not None and e != convert(key):
                    en[key] = e
    with open(os.path.join(ROOT, ANDROID_ONLY), encoding="utf-8") as f:
        android_only = json.load(f)
    for key, locs in android_only.items():
        if key.startswith("_"):
            continue
        if key in pt or key in en:
            sys.exit("%s: %r is in the iOS catalogs already" % (ANDROID_ONLY, key))
        pt[key] = convert(locs["pt-BR"])
        if "en" in locs and convert(locs["en"]) != convert(key):
            en[key] = convert(locs["en"])
    out = {"pt-BR": dict(sorted(pt.items())), "en": dict(sorted(en.items()))}
    dest = os.path.join(ROOT, OUT)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    with open(dest, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=1)
        f.write("\n")
    print("%d Portuguese and %d English entries in %s" % (len(pt), len(en), OUT))


if __name__ == "__main__":
    sys.exit(main())
