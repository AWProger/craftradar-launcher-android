"""Preserve both files on a mod toggle conflict and report the persisted state."""
from pathlib import Path
import sys

root = Path(sys.argv[1]) / "java/com/tungsten"


def replace(source, old, new):
    if source.count(old) != 1:
        raise ValueError(f"Unexpected mod toggle hook: {old[:80]}")
    return source.replace(old, new)


manager = root / "fclcore/mod/ModManager.java"
code = manager.read_text(encoding="utf-8")
for target in ("disabled", "enabled"):
    old = f"""        if (Files.exists(file)) {{
            Files.move(file, {target}, StandardCopyOption.REPLACE_EXISTING);
            renameSnapshotEntry(file, {target});
        }}"""
    code = replace(code, old, f"""        Files.move(file, {target});
        renameSnapshotEntry(file, {target});""")
manager.write_text(code, encoding="utf-8")

local = root / "fclcore/mod/LocalModFile.java"
code = local.read_text(encoding="utf-8")
code = replace(code, """            protected void invalidated() {
                if (isOld()) return;""", """            public void set(boolean active) {
                if (get() == active || isOld()) return;""")
code = replace(code, "                    if (get())\n", "                    if (active)\n")
code = replace(code, "                        LocalModFile.this.file = modManager.disableMod(path);",
               "                        LocalModFile.this.file = modManager.disableMod(path);\n                    super.set(active);")
local.write_text(code, encoding="utf-8")

adapter = root / "fcl/ui/manage/LocalModListAdapter.kt"
code = adapter.read_text(encoding="utf-8")
code = replace(code, "            modInfoObject.active.set(checked)", """            if (modInfoObject.active.get() == checked) return@setOnCheckedChangeListener
            modInfoObject.active.set(checked)
            if (modInfoObject.active.get() != checked) {
                binding.check.isChecked = modInfoObject.active.get()
                ru.craftradar.mobile.CrNotice.show(context, R.string.cr_mod_toggle_failed, android.widget.Toast.LENGTH_LONG)
                return@setOnCheckedChangeListener
            }""")
adapter.write_text(code, encoding="utf-8")

for folder, message in (
    ("values", "Could not change this mod. Refresh the list and check for a file with the same name."),
    ("values-ru", "Не удалось переключить мод. Обновите список и проверьте, есть ли файл с таким же именем."),
):
    (Path(sys.argv[1]) / "res" / folder / "cr_mod_toggle.xml").write_text(
        f'<resources><string name="cr_mod_toggle_failed">{message}</string></resources>\n', encoding="utf-8")
