"""Verify launcher entry and startup radar from the assembled APK's decoded resources."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET


manifest = ET.parse(sys.argv[1]).getroot()
layout = ET.parse(sys.argv[2]).getroot()
resources = Path(sys.argv[3]).read_text(encoding="utf-8", errors="replace")
android = "{http://schemas.android.com/apk/res/android}"
package = manifest.get("package")


def require(condition, message):
    if not condition:
        sys.exit(message)


def matches_resource(value, name):
    # apkanalyzer can print either the symbolic name or the APK's numeric ID.
    match = re.search(r"\bspec resource (0x[0-9a-fA-F]+) " + re.escape(f"{package}:{name}:"),
                      resources)
    require(match, f"APK resource table is missing {name}")
    return value in ("@" + name, "@" + package + ":" + name, "@ref/" + match[1], "@" + match[1])


app = manifest.find("application")
require(app is not None, "APK manifest is missing the application")
for key in ("icon", "roundIcon"):
    value = app.get(android + key)
    require(matches_resource(value, "drawable/craftradar"),
            f"APK application {key} must resolve to @drawable/craftradar, found {value}")

alias_name = "ru.craftradar.mobile.MainActivity"
target_name = "ru.craftradar.mobile.GameEntryActivity"
alias = app.find(f"activity-alias[@{android}name='{alias_name}']")
require(alias is not None, f"APK is missing launcher alias {alias_name}")
require(alias.get(android + "exported") == "true", "APK launcher alias must be exported")
require(alias.get(android + "targetActivity") == target_name, f"APK launcher alias must target {target_name}")
target = app.find(f"activity[@{android}name='{target_name}']")
require(target is not None, "APK launcher target activity is missing")
require(matches_resource(target.get(android + "theme"), "style/CraftRadarEntryTheme"),
        "APK launcher entry must use its plain startup window")
native_splash = app.find(f"activity[@{android}name='com.tungsten.fcl.activity.SplashActivity']")
require(native_splash is not None and matches_resource(native_splash.get(android + "theme"), "style/Theme.Splash"),
        "APK engine splash must use Theme.Splash")
require(any(intent.find(f"action[@{android}name='android.intent.action.MAIN']") is not None
            and intent.find(f"category[@{android}name='android.intent.category.LAUNCHER']") is not None
            for intent in alias.findall("intent-filter")),
        "APK launcher alias needs MAIN and LAUNCHER in the same intent filter")
radar = layout.find("ru.craftradar.mobile.StartupRadar")
require(radar is not None, "Compiled activity_splash.xml is missing the StartupRadar view")
require(matches_resource(radar.get(android + "id"), "id/cr_startup_radar"),
        "Compiled StartupRadar must have the ID @id/cr_startup_radar")
print("Verified APK launcher alias, icon, round icon and startup radar.")
