#!/usr/bin/env python3
"""Builds the emoji list the keyboard ships (ime/src/main/assets/emoji/emoji.txt) from two files by
Unicode: emoji-test.txt (which emoji there are, in keyboard order) and CLDR's annotations/en.xml
(English search words). See docs/EMOJI.md. Standard library only; it never downloads anything.

    python3 -I tools/emoji/emoji.py emoji-test.txt en.xml ime/src/main/assets/emoji/emoji.txt
"""
import re
import sys
import xml.etree.ElementTree as ET

GROUPS = {
    "Smileys & Emotion": "smileys", "People & Body": "people", "Animals & Nature": "nature",
    "Food & Drink": "food", "Travel & Places": "travel", "Activities": "activities",
    "Objects": "objects", "Symbols": "symbols", "Flags": "flags",
}
TONES = [chr(c) for c in range(0x1F3FB, 0x1F400)]
LINE = re.compile(r"^([0-9A-F ]+?)\s*;\s*fully-qualified\s*#\s*\S+\s+E\d+\.\d+\s+(.+?)\s*$")


def plain(text):
    return text.replace("\ufe0f", "")


def base_of(text):
    """The emoji without skin tones and presentation marks: what its toned versions share."""
    return "".join(c for c in plain(text) if c not in TONES)


def words(text):
    return re.findall(r"[^\W_]+", text.lower().replace("'", "").replace("\u2019", ""))


def parse_test(lines):
    """Returns (version, [(emoji, name, group, tones)]). Tones are the five versions in one skin
    tone, light to dark; two people in different tones are left out."""
    version, group, found, toned = None, None, [], {}
    for line in lines:
        if line.startswith("# Version:"):
            version = line.split(":")[1].strip()
        elif line.startswith("# group:"):
            group = GROUPS.get(line.split(":", 1)[1].strip())
        elif (match := LINE.match(line)) and group:
            text = "".join(chr(int(c, 16)) for c in match[1].split())
            used = {c for c in text if c in TONES}
            if not used:
                found.append((text, match[2], group))
            elif len(used) == 1:
                toned.setdefault(base_of(text), {})[used.pop()] = text
    out = []
    for text, name, group in found:
        tones = toned.get(base_of(text), {})
        if tones and len(tones) != 5:
            raise ValueError(f"{name} has {len(tones)} skin tones")
        out.append((text, name, group, [tones[t] for t in TONES] if tones else []))
    return version, out


def parse_words(xml_text):
    """CLDR's search words for each emoji, by its plain form."""
    out = {}
    for note in ET.fromstring(xml_text).iter("annotation"):
        if note.get("type") is None and note.text:
            out[plain(note.get("cp"))] = [w for part in note.text.split("|") for w in words(part)]
    return out


def flag_code(text):
    """"FR" for the flag of France."""
    if len(text) == 2 and all(0x1F1E6 <= ord(c) <= 0x1F1FF for c in text):
        return "".join(chr(ord(c) - 0x1F1E6 + ord("a")) for c in text)
    return None


def build(test_lines, xml_text):
    version, emoji = parse_test(test_lines)
    search = parse_words(xml_text)
    out = [f"# Emoji {version}, by tools/emoji/emoji.py from Unicode's emoji-test.txt and CLDR annotations.",
           "# Copyright (c) 1991-2026 Unicode, Inc. Unicode License V3. Do not edit: see docs/EMOJI.md.",
           "# emoji TAB name TAB search words TAB the five skin tones, light to dark"]
    current = None
    for text, name, group, tones in emoji:
        if group != current:
            out.append(f"@{group}")
            current = group
        extra = [w for w in dict.fromkeys(search.get(plain(text), [])) if w not in words(name)]
        if code := flag_code(text):
            extra.append(code)
        out.append("\t".join([text, name, " ".join(extra), " ".join(tones)]).rstrip("\t"))
    return "\n".join(out) + "\n"


def main():
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    with open(sys.argv[1], encoding="utf-8") as test, open(sys.argv[2], encoding="utf-8") as notes:
        text = build(test.read().splitlines(), notes.read())
    with open(sys.argv[3], "w", encoding="utf-8") as out:
        out.write(text)
    rows = [l for l in text.splitlines() if l[0] not in "#@"]
    print(f"{len(rows)} emoji, {sum(l.count(chr(9)) == 3 for l in rows)} with skin tones, {len(text.encode()) // 1024} KB")


if __name__ == "__main__":
    main()
