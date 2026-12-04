"""Explain desktop pack transfer and read .mrpack summaries as plain text in FCL."""
from pathlib import Path
import sys


def replace_once(path, original, replacement):
    source = path.read_text(encoding="utf-8")
    if source.count(original) != 1:
        raise ValueError(f"Unexpected portability hook in {path.name}: {original}")
    path.write_text(source.replace(original, replacement, 1), encoding="utf-8")


java = Path(sys.argv[1]) / "java"
replace_once(
    java / "ru/craftradar/mobile/MainActivity.java",
    '        idleButton("Импортировать сборку", v -> EngineNavigation.openPack(this, null));',
    '''        idleButton("Импортировать сборку", v -> EngineNavigation.openPack(this, null));
        idleButton("Как перенести сборку с ПК", v -> CrDialogs.builder(this)
            .setTitle("Перенос сборки с ПК")
            .setMessage("В CraftRadar на ПК открой настройки нужной сборки и экспортируй её в формате Modrinth (.mrpack)."
                + "\\n\\nПередай файл на телефон и выбери его здесь. Перед установкой можно проверить описание и имя сборки."
                + "\\n\\nАрхив содержит только файлы, выбранные при экспорте. Для переноса миров включи их при экспорте и сохрани отдельную копию.")
            .setPositiveButton("Выбрать файл", (dialog, which) -> EngineNavigation.openPack(this, null))
            .setNegativeButton("Отмена", null).show());''',
)
replace_once(
    java / "com/tungsten/fcl/ui/download/modpack/LocalModpackPage.java",
    "            builder.setMessage(formatDescription(manifest.getDescription()));",
    """            String description = manifest.getDescription();
            if (manifest.getManifest() instanceof com.tungsten.fclcore.mod.modrinth.ModrinthManifest pack) {
                StringBuilder details = new StringBuilder();
                if (description != null && !description.trim().isEmpty())
                    details.append(description.trim()).append("\\n\\n");
                String minecraft = pack.getGameVersion();
                if (minecraft != null && !minecraft.isEmpty())
                    details.append("Minecraft ").append(minecraft);
                for (String[] loader : new String[][]{{"fabric-loader", "Fabric"}, {"quilt-loader", "Quilt"},
                        {"forge", "Forge"}, {"neoforge", "NeoForge"}}) {
                    String required = pack.getDependencies().get(loader[0]);
                    if (required != null) {
                        if (details.length() > 0) details.append("\\n");
                        details.append(loader[1]).append(" ").append(required);
                    }
                }
                builder.setMessage(details.toString());
            } else {
                builder.setMessage(formatDescription(description));
            }""",
)
