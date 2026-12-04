"""Preview current-format layouts in the live editor without registering imported styles."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

src = Path(sys.argv[1])
java = src / "java/com/tungsten/fcl"


def patch(file, anchor, replacement):
    source = file.read_text(encoding="utf-8")
    if source.count(anchor) != 1:
        raise ValueError(f"Unexpected layout import hook in {file.name}: {anchor[:60]}")
    file.write_text(source.replace(anchor, replacement), encoding="utf-8")


controller = java / "setting/Controller.java"
anchor = "    public Controller createLayoutDraft() {"
patch(controller, anchor, """    public static class LayoutStyleMismatch extends IllegalArgumentException {}

    public static Controller previewLayoutJson(JsonObject doc) {
        int format = doc.get("controllerVersion").getAsInt();
        if (format != Constants.CONTROLLER_VERSION) throw new IllegalArgumentException();
        String title = doc.get("name").getAsString();
        if (title.trim().isEmpty() || title.length() > 256) throw new IllegalArgumentException();
        Controller draft = new Controller(generateRandomId(), title, doc.get("version").getAsString(),
                doc.get("versionCode").getAsInt(), doc.get("author").getAsString(), doc.get("description").getAsString(), format);
        draft.layoutDraft = true;
        java.util.Set<String> buttons = matchingLayoutStyles(doc.getAsJsonArray("buttonStyles"), true);
        java.util.Set<String> directions = matchingLayoutStyles(doc.getAsJsonArray("directionStyles"), false);
        java.util.Set<String> groupIds = new java.util.HashSet<>();
        JsonArray groups = doc.getAsJsonArray("viewGroups");
        if (groups.size() == 0 || groups.size() > 128) throw new IllegalArgumentException();
        int controls = 0;
        ControlViewGroup.Serializer codec = new ControlViewGroup.Serializer();
        for (JsonElement element : groups) {
            JsonObject group = element.getAsJsonObject();
            if (!groupIds.add(group.get("id").getAsString())) throw new IllegalArgumentException();
            JsonObject data = group.getAsJsonObject("viewData");
            controls += validateLayoutControls(data.getAsJsonArray("buttonList"), buttons);
            controls += validateLayoutControls(data.getAsJsonArray("directionList"), directions);
            if (controls > 1024) throw new IllegalArgumentException();
            ControlViewGroup parsed = codec.deserialize(element, null, null);
            if (!codec.serialize(parsed, null, null).equals(element)) throw new IllegalArgumentException();
            parsed.setDataLoaded(true);
            draft.viewGroups().add(parsed);
        }
        return draft;
    }

    private static java.util.Set<String> matchingLayoutStyles(JsonArray styles, boolean button) {
        if (styles.size() > 256) throw new IllegalArgumentException();
        java.util.Set<String> names = new java.util.HashSet<>();
        for (JsonElement entry : styles) {
            String name = entry.getAsJsonObject().get("name").getAsString();
            JsonElement local = button
                    ? new ControlButtonStyle.Serializer().serialize(ButtonStyles.findStyleByName(name), null, null)
                    : new ControlDirectionStyle.Serializer().serialize(DirectionStyles.findStyleByName(name), null, null);
            if (!local.equals(entry) || !names.add(name)) throw new LayoutStyleMismatch();
        }
        return names;
    }

    private static int validateLayoutControls(JsonArray list, java.util.Set<String> styles) {
        if (list.size() > 1024) throw new IllegalArgumentException();
        for (JsonElement element : list) {
            JsonElement style = element.getAsJsonObject().get("style");
            if (style == null || !style.isJsonPrimitive() || !style.getAsJsonPrimitive().isString()
                    || "name".equals(style.getAsString()) || !styles.contains(style.getAsString())) throw new LayoutStyleMismatch();
        }
        return list.size();
    }

""" + anchor)

activity = java / "activity/JVMActivity.java"
anchor = "    public static void setFCLBridge("
patch(activity, anchor, """    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == GameMenu.CR_PICK_LAYOUT && menu instanceof GameMenu) {
            ((GameMenu) menu).receiveCraftRadarLayout(resultCode == RESULT_OK && data != null ? data.getData() : null);
        }
    }

""" + anchor)

menu = java / "control/GameMenu.java"
anchor = "    private void initCraftRadarTouchEditor() {"
patch(menu, anchor, """    public static final int CR_PICK_LAYOUT = 24173;
    private Controller pickingLayout;
    private boolean previewingLayout;
    private Controller localPreviewSource;
    private Controller draftBeforeLocalPreview;
    private boolean draftWasImport;
    private String localPreviewSnapshot;
    private final java.util.Set<String> previewMovementGroups = new java.util.HashSet<>();

    private int movementKeys(ControlViewGroup group) {
        int flags = group.getViewData().directionList().isEmpty() ? 0 : 1;
        for (com.tungsten.fcl.control.data.ControlButtonData button : group.getViewData().buttonList()) {
            com.tungsten.fcl.control.data.ButtonEventData events = button.getEvent();
            for (com.tungsten.fcl.control.data.ButtonEventData.Event event :
                    new com.tungsten.fcl.control.data.ButtonEventData.Event[]{events.getPressEvent(), events.getClickEvent(),
                        events.getLongPressEvent(), events.getDoubleClickEvent()}) {
                if (event == null) continue;
                for (Integer key : event.outputKeycodesList()) {
                    if (key == null) continue;
                    if (key == 57) flags |= 2;
                    if (key == 17 || key == 30 || key == 31 || key == 32) flags |= 1;
                }
            }
        }
        return flags;
    }

    private void updatePreviewAction() {
        android.widget.Button save = findViewById(R.id.cr_finish_touch_controls);
        save.setText(localPreviewSource == null ? R.string.cr_finish_touch_controls : R.string.cr_use_layout);
    }

    private void leaveLocalPreview() {
        if (draftBeforeLocalPreview == null) return;
        Controller previous = draftBeforeLocalPreview;
        localPreviewSource = null;
        draftBeforeLocalPreview = null;
        localPreviewSnapshot = null;
        previewingLayout = draftWasImport;
        setController(previous);
        selectDefaultViewGroup();
        updatePreviewAction();
    }

    private void chooseLocalLayout() {
        if (layoutBeforeEdit == null || !isEditMode()) return;
        final java.util.List<Controller> items = new java.util.ArrayList<>(Controllers.getControllers());
        CharSequence[] names = new CharSequence[items.size()];
        int checked = -1;
        for (int i = 0; i < items.size(); i++) {
            names[i] = items.get(i).getName();
            if (items.get(i) == (localPreviewSource == null ? layoutBeforeEdit : localPreviewSource)) checked = i;
        }
        ru.craftradar.mobile.CrDialogs.builder(getActivity()).setTitle(R.string.cr_choose_layout)
                .setSingleChoiceItems(names, checked, (dialog, index) -> {
                    if (!isEditMode() || layoutBeforeEdit == null) return;
                    Controller source = items.get(index);
                    try {
                        Controller draft = source.createLayoutDraft();
                        if (draft == null) throw new IllegalStateException();
                        String snapshot = draft.serializeLayoutForSharing();
                        if (draftBeforeLocalPreview == null) {
                            draftBeforeLocalPreview = getController();
                            draftWasImport = previewingLayout;
                        }
                        localPreviewSource = source;
                        localPreviewSnapshot = snapshot;
                        previewingLayout = false;
                        previewMovementGroups.clear();
                        ControlViewGroup best = null;
                        int bestFlags = 0;
                        for (ControlViewGroup group : draft.viewGroups()) {
                            int flags = movementKeys(group);
                            if (flags != 0) previewMovementGroups.add(group.getId());
                            if (flags > bestFlags) {
                                best = group;
                                bestFlags = flags;
                            }
                        }
                        setController(draft);
                        selectDefaultViewGroup();
                        if (best != null) setViewGroup(best);
                        updatePreviewAction();
                        dialog.dismiss();
                    } catch (RuntimeException error) {
                        ru.craftradar.mobile.CrNotice.show(getActivity(), R.string.cr_layout_read_error, Toast.LENGTH_LONG);
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void applyLocalLayout() {
        Controller source = localPreviewSource;
        String root = getActivity().getIntent().getStringExtra("crLayoutVersionRoot");
        if (source == null || root == null) return;
        if (!getController().serializeLayoutForSharing().equals(localPreviewSnapshot)) {
            promptLayoutCopy(root);
            return;
        }
        ru.craftradar.mobile.CrDialogs.builder(getActivity()).setTitle(R.string.cr_use_layout)
                .setMessage(getActivity().getString(R.string.cr_apply_layout_detail, source.getName()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.cr_use_layout, (dialog, which) -> {
                    if (!isEditMode() || source != localPreviewSource) return;
                    try {
                        Controller.bindLayoutToVersion(new java.io.File(root), source.getId());
                        layoutBeforeEdit = source;
                        finishCraftRadarTouchEditor(false);
                    } catch (java.io.IOException | RuntimeException error) {
                        ru.craftradar.mobile.CrNotice.show(getActivity(), R.string.cr_layout_save_error, Toast.LENGTH_LONG);
                    }
                }).show();
    }

    public void openCraftRadarLayout() {
        if (layoutBeforeEdit == null || !isEditMode() || pickingLayout != null) return;
        android.content.Intent pick = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(android.content.Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/json", "text/plain", "application/octet-stream"});
        pickingLayout = getController();
        try {
            getActivity().startActivityForResult(pick, CR_PICK_LAYOUT);
        } catch (android.content.ActivityNotFoundException e) {
            pickingLayout = null;
            ru.craftradar.mobile.CrNotice.show(getActivity(), R.string.cr_open_layout_failed, Toast.LENGTH_LONG);
        }
    }

    public void receiveCraftRadarLayout(android.net.Uri uri) {
        Controller original = pickingLayout;
        if (uri == null || original == null) { pickingLayout = null; return; }
        android.app.Activity activity = getActivity();
        new Thread(() -> {
            com.google.gson.JsonObject document = null;
            try {
                if (!"content".equals(uri.getScheme())) throw new java.io.IOException();
                try (java.io.InputStream stream = activity.getContentResolver().openInputStream(uri)) {
                    if (stream == null) throw new java.io.IOException();
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    for (int n; (n = stream.read(buffer)) != -1;) {
                        if (out.size() + n > 2 * 1024 * 1024) throw new java.io.IOException();
                        out.write(buffer, 0, n);
                    }
                    String json = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                            .decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString();
                    checkLayoutJsonDepth(json);
                    document = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
                }
            } catch (java.io.IOException | RuntimeException invalid) { /* Report on the editor thread. */ }
            final com.google.gson.JsonObject result = document;
            activity.runOnUiThread(() -> {
                if (pickingLayout != original) return;
                pickingLayout = null;
                if (activity.isFinishing() || activity.isDestroyed() || !isEditMode() || getController() != original) return;
                try {
                    if (result == null) throw new IllegalArgumentException();
                    Controller preview = Controller.previewLayoutJson(result);
                    ru.craftradar.mobile.CrDialogs.builder(activity).setTitle(R.string.cr_open_layout)
                            .setMessage(activity.getString(R.string.cr_layout_preview, preview.getName()))
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.cr_show_layout, (d, w) -> {
                                if (getController() != original || !isEditMode()) return;
                                localPreviewSource = null;
                                draftBeforeLocalPreview = null;
                                localPreviewSnapshot = null;
                                updatePreviewAction();
                                previewingLayout = true;
                                setController(preview);
                                selectDefaultViewGroup();
                            }).show();
                } catch (Controller.LayoutStyleMismatch e) {
                    ru.craftradar.mobile.CrNotice.show(activity, R.string.cr_layout_styles_missing, Toast.LENGTH_LONG);
                } catch (RuntimeException e) {
                    ru.craftradar.mobile.CrNotice.show(activity, R.string.cr_open_layout_failed, Toast.LENGTH_LONG);
                }
            });
        }, "CraftRadar-layout-import").start();
    }

    private static void checkLayoutJsonDepth(String json) throws java.io.IOException {
        try (android.util.JsonReader reader = new android.util.JsonReader(new java.io.StringReader(json))) {
            int depth = 0;
            while (true) {
                switch (reader.peek()) {
                    case BEGIN_ARRAY: reader.beginArray(); depth++; break;
                    case BEGIN_OBJECT: reader.beginObject(); depth++; break;
                    case END_ARRAY: reader.endArray(); depth--; break;
                    case END_OBJECT: reader.endObject(); depth--; break;
                    case NAME: reader.nextName(); break;
                    case STRING: case NUMBER: reader.nextString(); break;
                    case BOOLEAN: reader.nextBoolean(); break;
                    case NULL: reader.nextNull(); break;
                    case END_DOCUMENT: return;
                    default: throw new java.io.IOException();
                }
                if (depth > 48) throw new java.io.IOException();
            }
        }
    }

""" + anchor)
anchor = "        return group != getViewGroup() && !editorVisibleGroups.contains(group.getId());"
patch(menu, anchor, """        if (localPreviewSource != null && previewMovementGroups.contains(group.getId())) return false;
""" + anchor)
anchor = "        if (save) {\n            try {\n                layoutBeforeEdit.commitLayoutDraft"
patch(menu, anchor, """        if (save && localPreviewSource != null) {
            applyLocalLayout();
            return true;
        }
        if (save && previewingLayout) {
            promptLayoutCopy(getActivity().getIntent().getStringExtra("crLayoutVersionRoot"));
            return true;
        }
""" + anchor)
patch(menu, "        layoutBeforeEdit = null;\n", """        layoutBeforeEdit = null;
        previewingLayout = false;
        pickingLayout = null;
        localPreviewSource = null;
        draftBeforeLocalPreview = null;
        localPreviewSnapshot = null;
        updatePreviewAction();
""")
anchor = "            choices.getMenu().add(R.string.cr_layout_copy)"
patch(menu, anchor, """            choices.getMenu().add(R.string.cr_choose_layout).setOnMenuItemClickListener(item -> {
                chooseLocalLayout();
                return true;
            });
            if (draftBeforeLocalPreview != null) {
                choices.getMenu().add(R.string.cr_previous_layout).setOnMenuItemClickListener(item -> {
                    leaveLocalPreview();
                    return true;
                });
            }
""" + anchor)

for folder, labels in (
    ("values", ("Open layout JSON", "Cannot open this file. Select a current layout JSON, up to 2 MB.",
                "This layout uses a missing or different control style.", "Preview “%1$s” in the editor? This replaces your open edits. Save will create a new copy.", "Preview")),
    ("values-ru", ("Открыть раскладку из JSON", "Не удалось открыть файл. Выберите JSON раскладки текущей версии размером до 2 МБ.",
                   "В файле есть стиль кнопок, который отсутствует на устройстве или отличается от установленного.", "Посмотреть «%1$s» в редакторе? Открытые правки заменятся. «Сохранить» создаст новую копию.", "Посмотреть")),
):
    resources = ET.Element("resources")
    preview_labels = ("Choose a layout", "Back to my layout", "Apply", "Use “%1$s” for this build?")
    if folder == "values-ru":
        preview_labels = ("Выбрать раскладку", "Вернуться к своей раскладке", "Применить", "Использовать «%1$s» для этой сборки?")
    for key, text in zip(("cr_choose_layout", "cr_previous_layout", "cr_use_layout", "cr_apply_layout_detail"), preview_labels):
        ET.SubElement(resources, "string", name=key).text = text
    for key, text in zip(("cr_open_layout", "cr_open_layout_failed", "cr_layout_styles_missing", "cr_layout_preview", "cr_show_layout"), labels):
        ET.SubElement(resources, "string", name=key).text = text
    ET.ElementTree(resources).write(src / "res" / folder / "cr_layout_import.xml", encoding="utf-8", xml_declaration=True)
