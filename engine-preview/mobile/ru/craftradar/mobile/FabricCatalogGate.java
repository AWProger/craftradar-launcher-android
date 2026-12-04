package ru.craftradar.mobile;

import java.util.Collection;

/** The catalog must declare the selected Minecraft version and the Fabric loader. */
public final class FabricCatalogGate {
    private FabricCatalogGate() {}

    public static String problem(String minecraft, Collection<String> supported, boolean fabric) {
        if (minecraft == null || minecraft.trim().isEmpty()) return "Не удалось определить версию выбранной сборки.";
        if (!fabric) return "Этот выпуск мода не помечен в каталоге как совместимый с Fabric.";
        if (supported == null || !supported.contains(minecraft)) {
            return "Для Minecraft " + minecraft + " выбери совместимый выпуск мода.";
        }
        return null;
    }
}
