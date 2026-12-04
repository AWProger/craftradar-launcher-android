"""Use the existing CraftRadar preparation screen for native modpack imports."""
from pathlib import Path
import sys

source = Path(sys.argv[1]) / "java"
modpacks = source / "com/tungsten/fcl/ui/download/modpack"


def once(code, old, new):
    if code.count(old) != 1:
        raise ValueError(f"Unexpected modpack progress anchor: {old[:80]}")
    return code.replace(old, new, 1)


installer = modpacks / "ModpackInstaller.java"
code = installer.read_text(encoding="utf-8")
start = code.index("    public static void installModpack(")
end = code.index("    public static Task<?> getModpackInstallTask(", start)
code = code[:start] + """    public static void installModpack(Context context, Task<?> task, boolean update,
            File sourceArchive,
            java.util.concurrent.Callable<ru.craftradar.mobile.PackDownloadEstimate> estimate) {
        ru.craftradar.mobile.EnginePackProgress.start(context, task, update, sourceArchive, estimate);
    }

""" + code[end:]
for unused in (
    "androidx.appcompat.app.AppCompatDialog",
    "com.tungsten.fcl.ui.TaskDialog",
    "com.tungsten.fcl.ui.UIManager",
    "com.tungsten.fcl.ui.download.version.VersionInstallInfoPage",
    "com.tungsten.fcl.util.TaskCancellationAction",
    "com.tungsten.fclcore.mod.ModpackCompletionException",
    "com.tungsten.fclcore.task.TaskExecutor",
    "com.tungsten.fclcore.task.TaskListener",
    "java.io.FileNotFoundException",
):
    code = once(code, f"import {unused};\n", "")
installer.write_text(code, encoding="utf-8")

for filename in ("LocalModpackPage.java", "RemoteModpackPage.java"):
    path = modpacks / filename
    code = once(path.read_text(encoding="utf-8"), "        Task<?> task;\n",
                """        if (!ru.craftradar.mobile.EnginePackProgress.available(getContext())) return;
        Task<?> task;
""")
    pack = "manifest" if filename == "LocalModpackPage.java" else "modpack"
    archive = "modpackFile" if filename == "LocalModpackPage.java" else "null"
    code = once(code, "ModpackInstaller.installModpack(getContext(), task, updateVersion != null);",
                f"ModpackInstaller.installModpack(getContext(), task, updateVersion != null, {archive}, "
                f"() -> ru.craftradar.mobile.PackDownloadEstimate.from(profile, name, {pack}));")
    path.write_text(code, encoding="utf-8")

completion = source / "com/tungsten/fclcore/mod/modrinth/ModrinthCompletionTask.java"
code = once(completion.read_text(encoding="utf-8"),
            "new FileDownloadTask(file.getDownloads(), filePath.toFile())",
            "new FileDownloadTask(file.getDownloads(), filePath.toFile(), "
            "ru.craftradar.mobile.PackDownloadEstimate.integrity(file))")
completion.write_text(code, encoding="utf-8")

# Both catalog packs and typed archive URLs can transfer a large ZIP before the
# installation page has its manifest. Ask about this independent transfer first.
versions = source / "com/tungsten/fcl/ui/version/Versions.java"
method = "    public static void downloadModpackImpl(Context context, Profile profile, RemoteMod.Version file) {"
code = once(versions.read_text(encoding="utf-8"), method, method + """
        ru.craftradar.mobile.PackArchiveGate.catalog(context, file,
                () -> downloadConfirmedModpack(context, profile, file));
    }

    private static void downloadConfirmedModpack(Context context, Profile profile, RemoteMod.Version file) {""")
for text, duration in (("context.getString(R.string.message_cancelled)", "SHORT"),
                       ("context.getString(R.string.download_ready_to_install)", "LONG"),
                       ("R.string.create_account_first", "SHORT")):
    args = f"context, {text}, Toast.LENGTH_{duration}"
    code = once(code, f"Toast.makeText({args}).show();", f"ru.craftradar.mobile.CrNotice.show({args});")
versions.write_text(code, encoding="utf-8")

selection = modpacks / "ModpackSelectionPage.java"
code = selection.read_text(encoding="utf-8")
index = code.index('Path modpack = Files.createTempFile("modpack", ".zip");')
code = code[:index] + once(code[index:], "                    taskDialog.show();\n                    executor.start();",
                          """                    ru.craftradar.mobile.PackArchiveGate.url(getContext(), url, () -> {
                        taskDialog.show();
                        executor.start();
                    }, () -> modpack.toFile().delete());""")
selection.write_text(code, encoding="utf-8")

main = source / "ru/craftradar/mobile/MainActivity.java"
code = main.read_text(encoding="utf-8")
code = once(
    code,
    '            button("В библиотеку", v -> { workExpanded = false; library(); });',
    '''            button("В библиотеку", v -> { workExpanded = false; library(); });
            if (EnginePackProgress.isActive()) {
                button("На главную", v -> openCraftRadarSection("HOME"));
                if (EnginePackProgress.isUpdating()) {
                    label("Minecraft можно запустить после завершения обновления.", 15);
                } else {
                    Button cancel = button("Отменить установку", v -> {
                        EnginePackProgress.confirmCancellation(this, v);
                    });
                    cancel.setEnabled(EnginePackProgress.canCancel());
                }
            }''',
)
code = once(
    code,
    "    boolean beginWork(String title, String detail) {",
    "    boolean canStartPackWork() { return !busy(); }\n\n"
    "    boolean beginWork(String title, String detail) {",
)
# Share the existing result and repaint logic even if the manager is stopped.
start = code.index("    void finishWork(String message) {\n")
end = code.index("    static MainActivity current()", start)
old = code[start:end]
header = """    void finishWork(String message) {
        runOnUiThread(() -> {
"""
footer = """        });
    }

"""
if not old.startswith(header) or not old.endswith(footer):
    raise ValueError("Unexpected shared completion method")
body = old[len(header):-len(footer)]
dedented = "\n".join(line[4:] for line in body.splitlines()) + "\n"
code = once(code, old, """    void finishWork(String message) {
        runOnUiThread(() -> finishWorkOnUi(message));
    }

    static void finishWorkOnUi(String message) {
""" + dedented + "    }\n\n")
main.write_text(code, encoding="utf-8")

manager = source / "com/tungsten/fcl/activity/MainActivity.kt"
code = manager.read_text(encoding="utf-8")
for signature, context, indent in (
    ("    fun receiveCraftRadarPlay(route: Intent) {", "this", 8),
    ("    private fun playFromCraftRadar(request: Intent) {", "this", 8),
    ("            if (view === start) {", "this@MainActivity", 16),
):
    code = once(code, signature, signature + "\n" + " " * indent
                + f"if (!ru.craftradar.mobile.EnginePackProgress.allowMinecraftLaunch({context})) return")
manager.write_text(code, encoding="utf-8")

# All native and CraftRadar Minecraft requests eventually pass through this entry point.
versions = source / "com/tungsten/fcl/ui/version/Versions.java"
signature = "    public static void launch(Context context, Profile profile, String id, Consumer<LauncherHelper> injector) {"
code = once(versions.read_text(encoding="utf-8"), signature, signature + """
        if (!ru.craftradar.mobile.EnginePackProgress.allowMinecraftLaunch(context)) return;""")
versions.write_text(code, encoding="utf-8")
