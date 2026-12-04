"""Verify the selected pre-31 and API 31 splash styles from aapt dump --values resources."""
from pathlib import Path
import re
import sys


dump = Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace")
ids = dict((name, value) for value, name in re.findall(
    r"spec resource (0x[0-9a-f]+) ru\.craftradar\.launcher\.debug:([^:]+):", dump))
styles = {}
config = None
style = None
for line in dump.splitlines():
    if match := re.match(r"\s*config (.+):$", line):
        config, style = match[1], None
    elif match := re.match(r"\s*resource \w+ [^:]+:([^:]+):", line):
        style = {}
        styles[config, match[1]] = style
    elif style is not None and (match := re.search(r"\(Key=(0x[0-9a-f]+)\): \(\w+\) (\S+)", line)):
        style[match[1]] = match[2].lower()


def expect(config, style, attribute, value):
    key = ids.get(attribute, attribute)
    expected = ids.get(value, value)
    got = styles.get((config, "style/" + style), {}).get(key)
    if got != expected:
        sys.exit(f"Incorrect compiled {config} {style} / {attribute}: expected {expected}, found {got}")


background, system_bg, system_icon = "0x01010054", "0x0101062c", "0x0101062d"
blank = "drawable/cr_startup_blank"
dark = "#ff0b1014"
for style in ("CraftRadarEntryBase", "CraftRadarStartupContent", "Theme.Splash"):
    expect("(default)", style, background, dark)
expect("(default)", "Theme.Splash", "attr/windowSplashScreenAnimatedIcon", blank)
expect("(default)", "Theme.Splash", "attr/windowSplashScreenBackground", dark)
for style in ("Theme.Splash", "CraftRadarEntryTheme"):
    expect("v31", style, system_icon, blank)
    expect("v31", style, system_bg, dark)
expect("v31", "Theme.Splash", background, dark)
for config in ("(default)", "v31"):
    expect(config, "Theme.Splash", "attr/postSplashScreenTheme", "style/CraftRadarStartupContent")
print("Verified flat startup windows before and after the Android 12 splash transition.")
