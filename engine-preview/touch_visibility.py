"""Style the built-in Minecraft touch controller while building the game APK."""

import argparse
import json
from pathlib import Path


PRESET_ID = "ee0789b3-2dfb-4fc6-9bd6-c64b60b697ef"
STOCK_STYLE = "CraftRadar · Основная 1"
PRESET_STYLE = "CraftRadar · Контрастная 1"

# Install beside the layouts already loaded from disk. On a fresh install,
# checkControllers() first creates and selects FCL's normal default ID.
INSTALL_PRESET = """
    private static void installCraftRadarContrast() {
        String id = "__PRESET_ID__";
        File directory = new File(FCLPath.CONTROLLER_DIR);
        File target = new File(directory, id + ".json");
        if (target.exists() || new File(directory, target.getName() + ".bak").exists()
                || controllers.stream().anyMatch(existing -> id.equals(existing.getId()))) return;

        File temporary = null;
        try (java.io.InputStream input = Controllers.class.getResourceAsStream("/assets/controllers/" + target.getName())) {
            if (input == null || !directory.isDirectory()) return;
            temporary = File.createTempFile("craftradar-controls-", ".tmp", directory);
            java.nio.file.Files.copy(input, temporary.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            // Same-directory publication. An already existing destination is not replaced.
            java.nio.file.Files.move(temporary.toPath(), target.toPath());
            controllers.add(Controller.parseLightweight(target));
        } catch (java.nio.file.FileAlreadyExistsException addedConcurrently) {
            addControllersFromDisk();
        } catch (IOException | JsonParseException problem) {
            Logging.LOG.log(Level.WARNING, "Unable to install CraftRadar touch preset", problem);
        } finally {
            if (temporary != null && temporary.exists()) temporary.delete();
        }
    }

    public static Controller addCraftRadarContrastCopy() throws IOException {
        if (!isInitialized()) throw new IOException("Controllers are still loading");
        try (java.io.InputStream input = Controllers.class.getResourceAsStream("/assets/controllers/__PRESET_ID__.json")) {
            if (input == null) throw new IOException("CraftRadar touch preset is unavailable");
            String id = Controller.generateRandomId();
            String suffix = id.substring(0, 6);
            // FCL indexes style names across controllers. A clean copy gets its own styles.
            String json = IOUtils.readFullyAsString(input).replace("__PRESET_STYLE__", "CraftRadar · Восстановленная " + id);
            com.google.gson.JsonObject data = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            data.addProperty("id", id);
            data.addProperty("name", "Контрастная · Восстановленная " + suffix);
            Controller restored = Controller.GSON.fromJson(data, Controller.class);
            addController(restored);
            return restored;
        }
    }
""".replace("__PRESET_ID__", PRESET_ID).replace("__PRESET_STYLE__", PRESET_STYLE)


def register_preset(src):
    loader = src / "java/com/tungsten/fcl/setting/Controllers.java"
    code = loader.read_text(encoding="utf-8")
    if "private static void installCraftRadarContrast()" in code:
        return
    before_init = "            checkControllers();\n\n            initialized = true;"
    method = "    public static void init() {"
    if code.count(before_init) != 1 or code.count(method) != 1:
        raise ValueError("Review updated upstream controller initialization")
    code = code.replace(before_init, "            checkControllers();\n            installCraftRadarContrast();\n\n            initialized = true;")
    loader.write_text(code.replace(method, INSTALL_PRESET + "\n" + method), encoding="utf-8")


def argb(value):
    """FCL serializes Android colors as signed 32-bit integers."""
    return int.from_bytes(bytes.fromhex(value), "big", signed=True)


BUTTON_FACE = {
    "textColor": argb("FFFFFFFF"),
    "textSize": 13,
    "fillColor": argb("C8182230"),
    "strokeColor": argb("E0E2EEFC"),
    # FCL stores stroke widths in tenths of a density-independent pixel.
    "strokeWidth": 18,
    "textColorPressed": argb("FFFFFFFF"),
    "textSizePressed": 13,
    "fillColorPressed": argb("EF25496C"),
    "strokeColorPressed": argb("FFFFD06B"),
    "strokeWidthPressed": 25,
}

# Labels describe the standard Minecraft bindings. Keep the text short for
# the smallest supplied controls, whose width is 10% of landscape height.
ACTION_LABELS = {
    ("pressEvent", 1000): "Удар",
    ("pressEvent", 57): "Прыг",
    ("pressEvent", 1002): "ПКМ",
    ("pressEvent", 18): "Вещи",
    ("clickEvent", 42): "Тише",
    ("clickEvent", 16): "Брос.",
}


def improve(layout):
    if layout["id"] != "00000000":
        raise ValueError("Expected the packaged default controller")
    button_style, = layout["buttonStyles"]
    direction_style, = layout["directionStyles"]
    if button_style["name"] not in ("Default", STOCK_STYLE) or direction_style["name"] not in ("Default", STOCK_STYLE):
        raise ValueError("Review updated upstream controller styles")
    button_style.update(BUTTON_FACE)
    direction_style["buttonStyle"].update(BUTTON_FACE)
    direction_style["rockerStyle"].update({
        "bgFillColor": BUTTON_FACE["fillColor"],
        "bgStrokeColor": BUTTON_FACE["strokeColor"],
        "bgStrokeWidth": 18,
        "rockerFillColor": BUTTON_FACE["fillColorPressed"],
        "rockerStrokeColor": BUTTON_FACE["strokeColorPressed"],
        "rockerStrokeWidth": 25,
    })
    found = set()
    for group in layout["viewGroups"]:
        for button in group["viewData"]["buttonList"]:
            for event in ("pressEvent", "clickEvent"):
                codes = button["event"][event]["outputKeycodes"]
                if len(codes) == 1 and (event, codes[0]) in ACTION_LABELS:
                    binding = (event, codes[0])
                    button["text"] = ACTION_LABELS[binding]
                    found.add(binding)
    if found != ACTION_LABELS.keys():
        raise ValueError("Review updated upstream Minecraft button bindings")
    rename_style(layout, STOCK_STYLE)


def rename_style(layout, name):
    # FCL shares styles between layouts by *name*. Distinct names prevent an
    # imported preset from recoloring somebody else's saved "Default" buttons.
    for family in ("buttonStyles", "directionStyles"):
        layout[family][0]["name"] = name
    for group in layout["viewGroups"]:
        for kind in ("buttonList", "directionList"):
            for view in group["viewData"][kind]:
                view["style"] = name


def write_layout(path, layout):
    path.write_text(json.dumps(layout, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("src", type=Path, help="FCL/src/main")
    parser.add_argument("--export", type=Path, help="Also write a separately selectable layout for existing installations.")
    args = parser.parse_args()
    bundled = args.src / "assets/controllers/00000000.json"
    layout = json.loads(bundled.read_text(encoding="utf-8"))
    improve(layout)
    write_layout(bundled, layout)
    layout["id"] = PRESET_ID
    layout["name"] = "CraftRadar · Контрастная"
    rename_style(layout, PRESET_STYLE)
    write_layout(bundled.with_name(PRESET_ID + ".json"), layout)
    register_preset(args.src)
    if args.export:
        write_layout(args.export, layout)
