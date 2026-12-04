"""Use the desktop radar during real FCL initialization, behind FCL's dialogs."""
from pathlib import Path
import shutil
import sys
import xml.etree.ElementTree as ET


src = Path(sys.argv[1])
android = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", android)
ET.register_namespace("app", "http://schemas.android.com/apk/res-auto")
ET.register_namespace("tools", "http://schemas.android.com/tools")
a = "{" + android + "}"
layout = src / "res/layout/activity_splash.xml"
tree = ET.parse(layout)
root = tree.getroot()
if len(root) != 1 or root[0].get(a + "id") != "@+id/fragment":
    raise ValueError("Unexpected FCL startup fragment layout")
root.insert(0, ET.Element("ru.craftradar.mobile.StartupRadar", {
    a + "id": "@+id/cr_startup_radar",
    a + "layout_width": "match_parent", a + "layout_height": "match_parent",
    a + "visibility": "gone",
}))
tree.write(layout, encoding="utf-8", xml_declaration=True)

theme = src / "res/values/themes.xml"
styles = ET.parse(theme)
startup = styles.find("style[@name='Theme.Splash']")
blank = Path(__file__).resolve().parents[1] / "android/app/src/main/res/drawable/cr_startup_blank.xml"
shutil.copyfile(blank, src / "res/drawable" / blank.name)
startup.find("item[@name='windowSplashScreenAnimatedIcon']").text = "@drawable/cr_startup_blank"
startup.find("item[@name='windowSplashScreenBackground']").text = "#0B1014"
ET.SubElement(startup, "item", {"name": "android:windowBackground"}).text = "#0B1014"
post = startup.find("item[@name='postSplashScreenTheme']")
content = ET.SubElement(styles.getroot(), "style", {"name": "CraftRadarStartupContent", "parent": post.text})
ET.SubElement(content, "item", {"name": "android:windowBackground"}).text = "#0B1014"
post.text = "@style/CraftRadarStartupContent"
styles.write(theme, encoding="utf-8", xml_declaration=True)
# Upstream replaces the entire splash style on Android 12. Override the
# framework attributes here even when a night theme changes the inherited icon.
api31_theme = src / "res/values-v31/themes.xml"
api31 = ET.parse(api31_theme)
api31_startup = api31.find("style[@name='Theme.Splash']")
if api31_startup is None:
    raise ValueError("Missing FoldCraftLauncher Android 12 splash style")
for name, value in (
    ("android:windowBackground", "#0B1014"),
    ("android:windowSplashScreenBackground", "#0B1014"),
    ("android:windowSplashScreenAnimatedIcon", "@drawable/cr_startup_blank"),
    ("postSplashScreenTheme", "@style/CraftRadarStartupContent"),
):
    ET.SubElement(api31_startup, "item", {"name": name}).text = value
api31.write(api31_theme, encoding="utf-8", xml_declaration=True)
for folder, messages in (("values", ("Preparing Minecraft", "Scan complete", "Skip animation")),
                         ("values-ru", ("Подготовка Minecraft", "Проверка завершена", "Пропустить заставку"))):
    resources = ET.Element("resources")
    for key, message in zip(("check", "complete", "skip"), messages):
        ET.SubElement(resources, "string", {"name": "cr_startup_" + key}).text = message
    ET.ElementTree(resources).write(src / f"res/{folder}/cr_startup.xml", encoding="utf-8", xml_declaration=True)

activity = src / "java/com/tungsten/fcl/activity/SplashActivity.kt"
code = activity.read_text(encoding="utf-8")
wallpaper = """        ImageUtil.loadInto(
            binding.background, ThemeEngine.getInstance().getTheme().getBackground(this)
        )"""
if code.count(wallpaper) != 1:
    raise ValueError("Unexpected FCL splash wallpaper setup")
code = code.replace(wallpaper, "        binding.background.setBackgroundColor(android.graphics.Color.rgb(11, 16, 20))")
code = code.replace("import com.mio.util.ImageUtil\n", "").replace("import com.tungsten.fcllibrary.component.theme.ThemeEngine\n", "")
for anchor, change in (
    ("    private fun init() {", "        binding.crStartupRadar.begin()"),
    ("            }.await()", "            binding.crStartupRadar.checked(java21, lwjgl, cacio17, jna)"),
    ("    fun start() {", "        binding.crStartupRadar.visibility = android.view.View.GONE"),
):
    if code.count(anchor) != 1:
        raise ValueError("Unexpected startup hook: " + anchor)
    code = code.replace(anchor, anchor + "\n" + change)
begin = code.index("            startActivity(", code.index("    fun enterLauncher() {"))
end = code.index("            finish()", begin) + len("            finish()")
transition = "\n".join("    " + line for line in code[begin:end].splitlines())
# Keep the rendered radar behind the incoming window until the home surface
# is ready. Clip the window instead of scaling its buttons or character.
window_options = "ActivityOptionsCompat.makeCustomAnimation(this@SplashActivity, 0, 0).toBundle()"
if transition.count(window_options) != 1:
    raise ValueError("Unexpected FCL home window animation setup")
transition = transition.replace(window_options, """if (binding.crStartupRadar.shouldRevealHome()) {
                        val radar = binding.crStartupRadar
                        val size = maxOf(1, (8 * resources.displayMetrics.density).toInt())
                        android.app.ActivityOptions.makeClipRevealAnimation(
                            radar, (radar.width - size) / 2, (radar.height - size) / 2, size, size
                        ).toBundle()
                    } else ActivityOptionsCompat.makeCustomAnimation(this@SplashActivity, 0, 0).toBundle()""")
code = code[:begin] + "            binding.crStartupRadar.launchAfterMotion {\n" + transition + "\n            }" + code[end:]
activity.write_text(code, encoding="utf-8")
