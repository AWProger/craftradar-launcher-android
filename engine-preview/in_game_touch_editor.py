"""Expose the existing FCL layout editor from the live Minecraft menu."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def insert_before(code, anchor, addition):
    if code.count(anchor) != 1:
        raise ValueError(f"Unexpected game touch editor anchor: {anchor[:100]}")
    return code.replace(anchor, addition + anchor, 1)


src = Path(sys.argv[1])
res = src / "res"
left_menu = res / "layout/menu_left.xml"
code = left_menu.read_text(encoding="utf-8")
left_menu.write_text(insert_before(code, "    <androidx.recyclerview.widget.RecyclerView", """    <Button
        android:id="@+id/cr_edit_touch_controls"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="8dp"
        android:minHeight="48dp"
        android:background="@drawable/cr_touch_editor_action"
        android:backgroundTint="@null"
        android:paddingStart="10dp"
        android:paddingEnd="10dp"
        android:text="@string/cr_edit_touch_controls"
        android:textAllCaps="false"
        android:textColor="#F4F8FF"
        android:textSize="14sp"
        android:visibility="gone" />

"""), encoding="utf-8")

game_layout = res / "layout/view_game_menu.xml"
code = game_layout.read_text(encoding="utf-8")
game_layout.write_text(insert_before(code, "        <com.tungsten.fcl.control.view.TouchPad", """        <LinearLayout
            android:id="@+id/cr_touch_actions"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:layout_alignParentTop="true"
            android:layout_centerHorizontal="true"
            android:visibility="gone">
        <android.widget.Button
            android:id="@+id/cr_cancel_touch_controls"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:layout_marginEnd="4dp"
            android:minHeight="48dp"
            android:background="@drawable/cr_touch_editor_action"
            android:backgroundTint="@null"
            android:paddingStart="14dp"
            android:paddingEnd="14dp"
            android:stateListAnimator="@null"
            android:text="@android:string/cancel"
            android:textAllCaps="false"
            android:textColor="#F4F8FF"
            android:textSize="14sp" />
        <android.widget.Button
            android:id="@+id/cr_copy_touch_controls"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:layout_marginEnd="4dp"
            android:minHeight="48dp"
            android:background="@drawable/cr_touch_editor_action"
            android:backgroundTint="@null"
            android:text="@string/cr_layout_actions"
            android:textAllCaps="false"
            android:textColor="#F4F8FF" />
        <android.widget.Button
            android:id="@+id/cr_finish_touch_controls"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:minHeight="48dp"
            android:background="@drawable/cr_touch_editor_action"
            android:backgroundTint="@null"
            android:paddingStart="18dp"
            android:paddingEnd="18dp"
            android:stateListAnimator="@null"
            android:text="@string/cr_finish_touch_controls"
            android:textAllCaps="false"
            android:textColor="#F4F8FF"
            android:textSize="14sp"
            />
        </LinearLayout>

"""), encoding="utf-8")

(res / "drawable/cr_touch_editor_action.xml").write_text("""<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android" android:color="#5577BAFF">
    <item>
        <shape>
            <solid android:color="#203955" />
            <stroke android:width="1dp" android:color="#7CA9D9" />
            <corners android:radius="10dp" />
        </shape>
    </item>
</ripple>
""", encoding="utf-8")
for folder, labels in (
    ("values", ("Edit touch controls", "Save", "Could not read the complete layout.", "Could not save. Your changes are still open.")),
    ("values-ru", ("Настроить кнопки", "Сохранить", "Не удалось прочитать всю раскладку.", "Не удалось сохранить. Ваши изменения остались в редакторе.")),
):
    resources = ET.Element("resources")
    copy_labels = ("Save as copy", "Layout name", "Enter a unique name") if folder == "values" else (
        "Сохранить как копию", "Название раскладки", "Введите уникальное название")
    for key, label in zip(("cr_layout_copy", "cr_layout_name", "cr_layout_name_error"), copy_labels):
        ET.SubElement(resources, "string", name=key).text = label
    ET.SubElement(resources, "string", name="cr_layout_actions").text = (
        "Layout actions" if folder == "values" else "Раскладка")
    for key, label in zip(("cr_edit_touch_controls", "cr_finish_touch_controls", "cr_layout_read_error", "cr_layout_save_error"), labels):
        ET.SubElement(resources, "string", name=key).text = label
    ET.ElementTree(resources).write(res / folder / "cr_touch_editor.xml", encoding="utf-8", xml_declaration=True)

game = src / "java/com/tungsten/fcl"
menu = game / "control/GameMenu.java"
code = menu.read_text(encoding="utf-8")
code = insert_before(code, "    private void initLeftMenu() {", """    private Controller layoutBeforeEdit;

    private void initCraftRadarTouchEditor() {
        if (isSimulated()) return;

        android.widget.Button action = findViewById(R.id.cr_edit_touch_controls);
        View done = findViewById(R.id.cr_finish_touch_controls);
        DrawerLayout drawers = (DrawerLayout) getLayout();
        // Cover positioned controls without painting a shadow at this drawing layer.
        View actions = findViewById(R.id.cr_touch_actions);
        actions.setOutlineProvider(null);
        actions.setElevation(1700f);
        action.setVisibility(View.VISIBLE);
        action.setOnClickListener(v -> {
            if (finishCraftRadarTouchEditor(true)) return;
            handleLeftSwitchToggle(LeftMenuTag.EDIT_MODE, true);
            drawers.closeDrawers();
        });
        done.setOnClickListener(v -> finishCraftRadarTouchEditor(true));
        View copy = findViewById(R.id.cr_copy_touch_controls);
        String versionRoot = getActivity().getIntent().getStringExtra("crLayoutVersionRoot");
        copy.setVisibility(versionRoot == null ? View.GONE : View.VISIBLE);
        copy.setOnClickListener(v -> {
            android.widget.PopupMenu choices = new android.widget.PopupMenu(getActivity(), v);
            choices.getMenu().add(R.string.cr_layout_copy).setOnMenuItemClickListener(item -> {
                promptLayoutCopy(versionRoot);
                return true;
            });
            choices.getMenu().add(R.string.cr_share_layout).setOnMenuItemClickListener(item -> {
                shareCraftRadarLayout();
                return true;
            });
            choices.getMenu().add(R.string.cr_open_layout).setOnMenuItemClickListener(item -> {
                openCraftRadarLayout();
                return true;
            });
            choices.show();
        });
        findViewById(R.id.cr_cancel_touch_controls).setOnClickListener(v -> finishCraftRadarTouchEditor(false));

        Runnable sync = () -> {
            action.setText(isEditMode() ? R.string.cr_finish_touch_controls : R.string.cr_edit_touch_controls);
            actions.setVisibility(isEditMode() ? View.VISIBLE : View.GONE);
        };
        editModeProperty.addListener(ignored -> sync.run());
        sync.run();
    }

    private void promptLayoutCopy(String versionRoot) {
        if (layoutBeforeEdit == null || versionRoot == null) return;
        android.widget.EditText name = new android.widget.EditText(getActivity());
        name.setSingleLine();
        name.setHint(R.string.cr_layout_name);
        name.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(64) });
        android.app.AlertDialog dialog = ru.craftradar.mobile.CrDialogs.builder(getActivity())
                .setTitle(R.string.cr_layout_copy).setView(name)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.cr_finish_touch_controls, null).create();
        dialog.show();
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(confirm -> {
                if (layoutBeforeEdit == null) return;
                String label = name.getText().toString().trim();
                if (label.isEmpty() || Controllers.getControllers().stream()
                        .anyMatch(existing -> label.equalsIgnoreCase(existing.getName()))) {
                    name.setError(getActivity().getString(R.string.cr_layout_name_error));
                    return;
                }
                try {
                    Controller copy = getController().saveDraftCopy(new java.io.File(versionRoot), label);
                    layoutBeforeEdit = copy;
                    Controllers.addController(copy);
                    dialog.dismiss();
                    finishCraftRadarTouchEditor(false);
                } catch (java.io.IOException | RuntimeException error) {
                    name.setError(getActivity().getString(R.string.cr_layout_save_error));
                }
            });
    }

    public boolean finishCraftRadarTouchEditor(boolean save) {
        if (layoutBeforeEdit == null) return false;
        if (save) {
            try {
                layoutBeforeEdit.commitLayoutDraft(getController());
            } catch (java.io.IOException | RuntimeException e) {
                ru.craftradar.mobile.CrNotice.show(getActivity(), R.string.cr_layout_save_error, Toast.LENGTH_LONG);
                return true;
            }
        }
        setEditMode(false);
        setController(layoutBeforeEdit);
        layoutBeforeEdit = null;
        selectDefaultViewGroup();
        ((DrawerLayout) getLayout()).closeDrawers();
        return true;
    }

""")
code = insert_before(code, "                setEditMode(checked);", """                if (!isSimulated()) {
                    if (!checked) {
                        finishCraftRadarTouchEditor(true);
                        return;
                    }
                    if (layoutBeforeEdit != null) return;
                    Controller source = getController();
                    Controller draft;
                    try {
                        draft = source.createLayoutDraft();
                    } catch (RuntimeException e) {
                        draft = null;
                    }
                    if (draft == null) {
                        ru.craftradar.mobile.CrNotice.show(getActivity(), R.string.cr_layout_read_error, Toast.LENGTH_LONG);
                        return;
                    }
                    layoutBeforeEdit = source;
                    setController(draft);
                }
""")
adapter = game / "control/LeftMenuAdapter.kt"
adapter_code = adapter.read_text(encoding="utf-8")
adapter.write_text(insert_before(adapter_code, "        return rows", """        if (!gameMenu.isSimulated && gameMenu.isEditMode) {
            rows = rows.filterNot { it is Row.SpinnerRow }
        }
"""), encoding="utf-8")
code = insert_before(code, "        initRightMenu();\n", "        initCraftRadarTouchEditor();\n")
listener = "getController().addListener(i -> leftMenuAdapter.rebuild());"
if code.count(listener) != 2:
    raise ValueError("Unexpected controller menu listeners")
code = code.replace(listener, """com.tungsten.fclcore.fakefx.beans.InvalidationListener refreshLayout = i -> leftMenuAdapter.rebuild();
        getController().addListener(refreshLayout);""", 1)
code = code.replace("controllerProperty.addListener(invalidate -> {", """controllerProperty.addListener((observable, previous, current) -> {
            if (previous != null) previous.removeListener(refreshLayout);""", 1)
code = code.replace(listener, "getController().addListener(refreshLayout);", 1)
menu.write_text(code, encoding="utf-8")

# Use the editor's visible base alpha without changing gameplay settings.
manager = game / "control/view/ViewManager.java"
code = manager.read_text(encoding="utf-8")
original_alpha = """    public float resolveAlpha(CustomView view) {
        if (gameMenu.isHideAllViews()) {
            return 0f;
        }
        float base = view.isGhost() ? CustomView.GHOST_ALPHA : 1f;
        return base * gameMenu.getMenuSetting().getControlsOpacity() / 100f;
    }"""
editor_alpha = """    public float resolveAlpha(CustomView view) {
        float base = view.isGhost() ? CustomView.GHOST_ALPHA : 1f;
        if (gameMenu.isEditMode()) {
            return base;
        }
        if (gameMenu.isHideAllViews()) {
            return 0f;
        }
        return base * gameMenu.getMenuSetting().getControlsOpacity() / 100f;
    }"""
if code.count(original_alpha) != 1:
    raise ValueError("Unexpected game control visibility hook")
manager.write_text(code.replace(original_alpha, editor_alpha, 1), encoding="utf-8")

activity = game / "activity/JVMActivity.java"
code = activity.read_text(encoding="utf-8")
activity.write_text(insert_before(code, "            if (!(handleEvent = menu.getInput().handleKeyEvent(event))) {", """            GameMenu gameMenu = (GameMenu) menu;
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && gameMenu.isEditMode()
                    && !gameMenu.isKeyBindListening() && !gameMenu.getTouchCharInput().isEnabled()
                    && !event.isFromSource(android.view.InputDevice.SOURCE_MOUSE)) {
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                    gameMenu.finishCraftRadarTouchEditor(false);
                }
                return true;
            }
"""), encoding="utf-8")

controller = game / "setting/Controller.java"
code = controller.read_text(encoding="utf-8")
code = insert_before(code, "    public synchronized void saveToDisk() {", """    private transient boolean layoutDraft;

    public Controller createLayoutDraft() {
        ensureAllLoaded();
        Controller draft = new Controller(getId(), getName(), getVersion(), getVersionCode(),
                getAuthor(), getDescription(), getControllerVersion());
        draft.layoutDraft = true;
        ControlViewGroup.Serializer codec = new ControlViewGroup.Serializer();
        for (ControlViewGroup group : viewGroups()) {
            if (file != null && !group.isDataLoaded()) return null;
            ControlViewGroup copy = codec.deserialize(codec.serialize(group, null, null), null, null);
            copy.setDataLoaded(true);
            draft.viewGroups().add(copy);
        }
        return draft;
    }

    public Controller saveDraftCopy(File root, String name) throws IOException {
        if (!layoutDraft || !root.isDirectory()) throw new IOException("Missing edited version");
        Controller copy = createLayoutDraft();
        copy.setId(java.util.UUID.randomUUID().toString());
        copy.setName(name);
        java.nio.file.Path target = new File(FCLPath.CONTROLLER_DIR, copy.getFileName()).toPath();
        java.nio.file.Files.createFile(target);
        try {
            writeLayoutJson(target, copy.serialize());
            bindLayoutToVersion(root, copy.getId());
        } catch (IOException | RuntimeException failure) {
            java.nio.file.Files.deleteIfExists(target);
            throw failure;
        }
        copy.layoutDraft = false;
        return copy;
    }

    public static void bindLayoutToVersion(File root, String id) throws IOException {
        writeLayoutJson(new File(root, ".craftradar-controller").toPath(), id);
    }

    public static String controllerForVersion(File root, String fallback) {
        if (root == null) return fallback;
        try {
            String id = new String(java.nio.file.Files.readAllBytes(
                    new File(root, ".craftradar-controller").toPath()), java.nio.charset.StandardCharsets.UTF_8);
            if (Controllers.getControllers().stream().anyMatch(c -> c.getId().equals(id))) return id;
        } catch (IOException ignored) { }
        return fallback;
    }

    public synchronized void commitLayoutDraft(Controller draft) throws IOException {
        if (!draft.layoutDraft || !getId().equals(draft.getId())) throw new IOException("Layout changed");
        java.nio.file.Path target = new File(FCLPath.CONTROLLER_DIR, getFileName()).toPath();
        writeLayoutJson(target, draft.serialize());
        draft.viewGroups().forEach(group -> group.setDataLoaded(true));
        viewGroups().setAll(draft.viewGroups());
    }

    private static void writeLayoutJson(java.nio.file.Path target, String value) throws IOException {
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile(target.getParent(), ".craft-layout-", ".tmp");
        try {
            java.nio.file.Files.write(tmp, value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            java.nio.file.Files.move(tmp, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
        }
    }

""")
code = insert_before(code, "        saveDirty.set(true);", "        if (layoutDraft) return;\n")
code = insert_before(code, "        ensureAllLoaded();\n        writeToFile();", "        if (layoutDraft) return;\n")
controller.write_text(code, encoding="utf-8")

def replace_once(path, anchor, replacement):
    source = path.read_text(encoding="utf-8")
    if source.count(anchor) != 1:
        raise ValueError(f"Unexpected version layout hook in {path.name}: {anchor}")
    path.write_text(source.replace(anchor, replacement, 1), encoding="utf-8")


launch = game / "game/LauncherHelper.kt"
controller_type = "com.tungsten.fcl.setting.Controller"
replace_once(launch, "fclBridge.controller = setting.controller",
             f"val layoutRoot = repository.getVersionRoot(selectedVersion)\n"
             f"            val activeController = {controller_type}.controllerForVersion(layoutRoot, setting.controller)\n"
             "            fclBridge.controller = activeController")
replace_once(launch, 'bundle.putString("controller", setting.controller)',
             'bundle.putString("crLayoutVersionRoot", layoutRoot.absolutePath)\n'
             '            bundle.putString("controller", activeController)')
page = game / "ui/manage/VersionSettingPage.kt"
adapter = game / "ui/manage/VersionSettingAdapter.kt"
controller_row = """            result += Row.ValueRow(
                R.string.settings_fcl_controller,
                { controllerName() },
                VersionSettingTag.EDIT_CONTROLLER,
                VersionSettingTag.INSTALL_CONTROLLER,
                descriptionRes = R.string.settings_fcl_controller_desc,
                group = SettingGroup.Common
            )"""
replace_once(adapter, controller_row, "            result += controllerRow()")
replace_once(adapter, "        if (globalSetting || enableSpecific) {",
             "        if (!globalSetting && !enableSpecific) result += controllerRow()\n"
             "        if (globalSetting || enableSpecific) {")
replace_once(adapter, "    private fun controllerName(): String =",
             "    private fun controllerRow() = " + controller_row.split("result += ", 1)[1]
             + "\n\n    private fun controllerName(): String =")
replace_once(page, "this.versionId = versionId", "this.versionId = versionId\n"
             "        adapter.layoutVersionRoot = versionId?.let { profile.repository.getVersionRoot(it) }")
replace_once(adapter, "    private fun controllerName(): String =", "    var layoutVersionRoot: java.io.File? = null\n\n"
             "    private fun controllerName(): String =")
replace_once(adapter, "Controllers.findControllerById(versionSetting.controller).name",
             f"Controllers.findControllerById({controller_type}.controllerForVersion(layoutVersionRoot, versionSetting.controller)).name")
replace_once(page, "                        lastVersionSetting.controller\n",
             f"                        {controller_type}.controllerForVersion(adapter.layoutVersionRoot, lastVersionSetting.controller)\n")
replace_once(page, "                        lastVersionSetting.controller = it.id",
             """                        val layoutRoot = adapter.layoutVersionRoot
                        try {
                            if (layoutRoot != null && lastVersionSetting.isUsesGlobal) {
                                com.tungsten.fcl.setting.Controller.bindLayoutToVersion(layoutRoot, it.id)
                            } else {
                                layoutRoot?.let { root -> java.nio.file.Files.deleteIfExists(java.io.File(root, ".craftradar-controller").toPath()) }
                                lastVersionSetting.controller = it.id
                            }
                        } catch (error: java.io.IOException) {
                            ru.craftradar.mobile.CrNotice.show(context, R.string.cr_layout_save_error, Toast.LENGTH_LONG)
                        }""")
