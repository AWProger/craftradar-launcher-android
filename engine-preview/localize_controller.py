"""Localize the bundled FCL touch layout before Android packages the assets."""

import json
import sys
from pathlib import Path


BUTTON_LABELS = {
    "Esc": "Меню",
    "T": "Чат",
    "Input": "Текст",
    "Enter": "Ввод",
    "BackSp": "Стереть",
}


def localize(layout):
    if layout["id"] != "00000000":
        raise ValueError("Expected the bundled default layout")
    if layout["name"] == "Default":
        layout["name"] = "Основная"
    if layout["description"] == "Default controller of Fold Craft Launcher.":
        layout["description"] = "Стандартная раскладка сенсорного управления."
    for group in layout["viewGroups"]:
        if group["name"] == "Default":
            group["name"] = "Основные кнопки"
        for button in group["viewData"]["buttonList"]:
            label = button["text"]
            button["text"] = BUTTON_LABELS.get(label, label)


if __name__ == "__main__":
    path = Path(sys.argv[1]) / "assets" / "controllers" / "00000000.json"
    layout = json.loads(path.read_text(encoding="utf-8"))
    localize(layout)
    path.write_text(json.dumps(layout, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
