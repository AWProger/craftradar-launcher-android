"""Share an in-game layout draft without writing to the player's controller directory."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

src = Path(sys.argv[1])
java = src / "java/com/tungsten/fcl"


def insert(file, anchor, code):
    source = file.read_text(encoding="utf-8")
    if source.count(anchor) != 1:
        raise ValueError(f"Unexpected layout export hook in {file.name}")
    file.write_text(source.replace(anchor, code + anchor), encoding="utf-8")


insert(java / "setting/Controller.java", "    private String serialize() {", """    public String serializeLayoutForSharing() {
        if (!layoutDraft) throw new IllegalStateException("Expected an open layout draft");
        return serialize();
    }

""")

insert(java / "control/GameMenu.java", "    private void initCraftRadarTouchEditor() {", """    public void shareCraftRadarLayout() {
        if (layoutBeforeEdit == null || !isEditMode()) return;
        java.io.File snapshot = null;
        try {
            Controller draft = getController();
            java.io.File directory = new java.io.File(getActivity().getCacheDir(), "shared-layouts");
            if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException();
            java.io.File[] expired = directory.listFiles(f -> f.lastModified() < System.currentTimeMillis() - 86400000L);
            if (expired != null) for (java.io.File previous : expired) previous.delete();
            snapshot = java.io.File.createTempFile("layout-", ".json", directory);
            java.nio.file.Files.write(snapshot.toPath(),
                    draft.serializeLayoutForSharing().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String name = draft.getName() == null ? "" : draft.getName().replaceAll("[^\\\\p{L}\\\\p{N} _.-]", "_").trim();
            if (name.length() > 80) name = name.substring(0, 80);
            String filename = (name.isEmpty() ? "CraftRadar" : name) + ".json";
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(getActivity(),
                    getActivity().getPackageName() + ".provider", snapshot, filename);
            android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("application/json")
                    .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(android.content.ClipData.newRawUri(filename, uri));
            getActivity().startActivity(android.content.Intent.createChooser(send, getActivity().getString(R.string.cr_share_layout)));
        } catch (java.io.IOException | RuntimeException e) {
            if (snapshot != null) snapshot.delete();
            ru.craftradar.mobile.CrNotice.show(getActivity(), R.string.cr_share_layout_failed, Toast.LENGTH_LONG);
        }
    }

""")

for folder, label, error in (
    ("values", "Share layout", "Could not share the layout. Your edits are still open."),
    ("values-ru", "Поделиться раскладкой", "Не удалось поделиться раскладкой. Ваши изменения остались в редакторе."),
):
    resources = ET.Element("resources")
    for key, text in (("cr_share_layout", label), ("cr_share_layout_failed", error)):
        ET.SubElement(resources, "string", name=key).text = text
    ET.ElementTree(resources).write(src / "res" / folder / "cr_layout_share.xml", encoding="utf-8", xml_declaration=True)
