"""Present the native launch job in the CraftRadar launcher window."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def apply(src):
    helper = src / "java/com/tungsten/fcl/game/LauncherHelper.kt"
    code = helper.read_text(encoding="utf-8")
    replacements = (
        ("import com.tungsten.fcl.ui.TaskDialog", "import ru.craftradar.mobile.GameLaunchProgress"),
        ("import com.tungsten.fcl.util.TaskCancellationAction\n", ""),
        ('''TaskDialog(context, TaskCancellationAction.NORMAL).apply {
        title = context.getString(R.string.version_launch)
    }''', "GameLaunchProgress(context, selectedVersion) { launchJob?.cancel() }"),
        ('    private val launchStages = listOf(\n'
         '        "launch.state.version",\n        "launch.state.mods",\n        "launch.state.java",\n'
         '        "launch.state.dependencies",\n        "launch.state.logging_in",\n'
         '        "launch.state.waiting_launching",\n    )\n', ""),
        ("        launchingStepsPane.setStages(launchStages)\n", ""),
        ("        launchingStepsPane.setCancel(TaskCancellationAction(Runnable { launchJob?.cancel() }))\n", ""),
        ("launchingStepsPane.setExecutor(executor, false)", "launchingStepsPane.track(executor)"),
        ("        launchingStepsPane.show()",
         "        launchingStepsPane.show(ru.craftradar.mobile.EnginePlay.serverTitle(context, craftRadarServer) ?: craftRadarServer)"),
        ('        enterStage("launch.state.mods")',
         '        val usesFabric = versionRef.get().libraries.any { it.groupId == "net.fabricmc" && it.artifactId == "fabric-loader" }\n'
         '        enterStage(if (usesFabric) "launch.state.fabric_mods" else "launch.state.mods")'),
        ("        startGame(repository, version, fclBridge, javaVersion)",
         '        enterStage("launch.state.game_screen")\n        startGame(repository, version, fclBridge, javaVersion)'),
        ("            context.startActivity(intent)", "            context.startActivity(intent)\n            launchingStepsPane.recordPreparation(true)"),
        ("launchingStepsPane.appendLog(loginStageText(context, stage))",
         "launchingStepsPane.loginStep(loginStageText(context, stage))"),
        ("                        showLaunchErrorMessage(e)",
         "                        if (launchingStepsPane.canReportFailure()) {\n"
         "                            launchingStepsPane.recordPreparation(false)\n"
         "                            showLaunchErrorMessage(e)\n                        }"),
        ("        builder.setTitle(context.getString(R.string.launch_failed))\n        builder.setMessage(message)",
         "        builder.setTitle(context.getString(R.string.launch_failed))\n        builder.setMessage(message)\n"
         '        builder.setPositiveButton(context.getString(R.string.cr_launch_help)) { launchingStepsPane.openSupport() }'),
    )
    for old, new in replacements:
        if code.count(old) != 1:
            raise ValueError("Unexpected LauncherHelper launch flow: " + old[:75])
        code = code.replace(old, new, 1)
    marker = '        enterStage("launch.state.dependencies")'
    restore = '                    if (!proceed)\n                        return@let'
    if code.count(marker) != 1 or code.count(restore) != 1:
        raise ValueError("Unexpected modpack restoration decision")
    code = code.replace(marker, marker + "\n        var restoringPackFiles = false")
    code = code.replace(restore, restore + "\n                    restoringPackFiles = true")
    anchor = "        runTracked(Task.allOf(*tasks.toTypedArray()))"
    if code.count(anchor) != 1:
        raise ValueError("Unexpected launch download executor")
    code = code.replace(anchor, """        val estimate = ru.craftradar.mobile.GameDownloadEstimate.inspect(dependencyManager, version)
        val complete = estimate.complete && !restoringPackFiles
        if (ru.craftradar.mobile.PackDownloadGate.needsChoice(estimate.bytes, complete)) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { continuation ->
                    val cleanup = ru.craftradar.mobile.PackDownloadGate.request(
                        MainActivity.getInstance(),
                        ru.craftradar.mobile.PackDownloadGate.amount(estimate.bytes, complete),
                        { if (continuation.isActive) continuation.resume(Unit) },
                        { continuation.cancel() }
                    )
                    continuation.invokeOnCancellation {
                        android.os.Handler(android.os.Looper.getMainLooper()).post(cleanup)
                    }
                }
            }
        }
""" + anchor)
    helper.write_text(code, encoding="utf-8")

    messages = {
        "help": ("Contact support", "Обратиться в поддержку"),
        "issue": ("Minecraft failed to launch.", "Не удалось запустить Minecraft."),
        "stage": ("Stage: %1$s", "Этап: %1$s"),
        "describe": ("What happened before the error?", "Что произошло перед ошибкой?"),
        "include": ("Include launch stages", "Приложить журнал этапов"),
        "preview": ("Preview message", "Посмотреть сообщение"),
        "edit": ("Edit", "Изменить"),
        "ticket": ("Copy and open support", "Скопировать и открыть поддержку"),
        "paste": ("Paste the message into a new ticket.", "Вставьте сообщение в новое обращение."),
        "browser": ("Message copied. Open support on craftradar.ru.", "Сообщение скопировано. Откройте поддержку на craftradar.ru."),
        "title": ("Launching Minecraft", "Запуск Minecraft"),
        "details": ("Technical details", "Технические детали"),
        "hide": ("Hide details", "Скрыть детали"),
        "tasks": ("Completed subtasks: %1$d", "Завершённые подзадачи: %1$d"),
        "fabric_mods": ("Checking Fabric and mods", "Проверяем Fabric и моды"),
        "dependencies": ("Checking game files", "Проверяем файлы игры"),
        "java_setup": ("Preparing Java", "Готовим Java"),
        "starting": ("Preparing to launch Minecraft", "Готовимся запустить Minecraft"),
        "game_screen": ("Opening the game screen", "Открываем игровой экран"),
        "server": ("Server: %1$s", "Сервер: %1$s"),
        "file_bytes": ("Current downloads: about %1$s MB left", "В текущих загрузках осталось около %1$s МБ"),
        "known_bytes": ("Files with a known size: about %1$s MB left", "По файлам с известным размером осталось около %1$s МБ"),
        "history": ("On this device: game screen opened %1$d times, preparation failed %2$d times.",
                    "На этом устройстве: открытий игрового экрана — %1$d, ошибок подготовки — %2$d."),
        "controls": ("For a second layout, open the in-game menu, choose Edit touch controls and save a copy.",
                     "Хочешь вторую раскладку? В игре открой меню → «Настроить кнопки» и сохрани копию."),
        "files": ("The first launch can take longer while game files download.",
                  "Первый запуск может занять больше времени, пока скачиваются файлы игры."),
        "mods": ("Open the mod catalog from your build to find mods for its Minecraft version and loader.",
                 "Открой каталог модов из своей сборки, чтобы подобрать моды под её версию игры и загрузчик."),
    }
    for index, folder in enumerate(("values", "values-ru")):
        root = ET.Element("resources")
        for key, translations in messages.items():
            ET.SubElement(root, "string", name="cr_launch_" + key).text = translations[index]
        ET.ElementTree(root).write(src / "res" / folder / "cr_game_launch.xml", encoding="utf-8")


if __name__ == "__main__":
    apply(Path(sys.argv[1]))
