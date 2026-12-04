"""Keep global style management outside the in-game layout transaction."""
from pathlib import Path
import sys


def replace(file, before, after):
    source = file.read_text(encoding="utf-8")
    if source.count(before) != 1:
        raise ValueError(f"Unexpected style picker hook in {file.name}: {before}")
    file.write_text(source.replace(before, after), encoding="utf-8")


control = Path(sys.argv[1]) / "java/com/tungsten/fcl/control"
replace(control / "LeftMenuAdapter.kt",
        "            rows = rows.filterNot { it is Row.SpinnerRow }",
        """            rows = rows.filterNot { row ->
                row is Row.SpinnerRow || (row is Row.ButtonRow && row.buttons.any { (_, action) ->
                    action == LeftMenuTag.MANAGE_BUTTON_STYLE || action == LeftMenuTag.MANAGE_DIRECTION_STYLE
                })
            }""")

for kind in ("Button", "Direction"):
    dialog = control / f"{kind}StyleDialog.java"
    replace(dialog, "    public void refreshList() {",
            """    public void showSelectionOnly() {
        addStyle.setVisibility(View.GONE);
        editStyle.setVisibility(View.GONE);
""" + ("        adapter.hideDelete = true;\n" if kind == "Button" else "") + """        show();
    }

    public void refreshList() {""")
    details = control / f"Edit{kind}Details.kt"
    replace(details, f"            {kind}StyleDialog(context, true, target)",
            f"            val picker = {kind}StyleDialog(context, true, target)")
    replace(details, "                infoBinding.styleText.text = style.name\n            }.show()",
            """                infoBinding.styleText.text = style.name
            }
            if (menu?.isSimulated == false && menu.isEditMode) picker.showSelectionOnly() else picker.show()""")

# DirectionStyleAdapter already hides deletion when used to select a style.
adapter = control / "ButtonStyleAdapter.java"
replace(adapter, "    public ButtonStyleAdapter(", "    boolean hideDelete;\n\n    public ButtonStyleAdapter(")
replace(adapter, "        viewHolder.name.setSelected(true);",
        """        viewHolder.name.setSelected(true);
        if (hideDelete) viewHolder.delete.setVisibility(View.GONE);""")
