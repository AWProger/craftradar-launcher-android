# CraftRadar Launcher для Android

Мобильный лаунчер Minecraft Java с каталогом серверов CraftRadar, сборками Fabric, мастерской и гардеробом. Здесь опубликован код Android-интерфейса и изменений, которыми CraftRadar дополняет игровой движок Fold Craft Launcher.

## Текущий выпуск

На странице CraftRadar указаны версия, системные требования и контрольная сумма APK. Для изучения той же версии скачайте соответствующий архив исходников. Обе ссылки используют один манифест выпуска.

[Скачать CraftRadar для Android](https://craftradar.ru/launcher.php#android) · [Скачать исходники текущего APK](https://craftradar.ru/launcher_android_dl.php?sources=1)

В этом репозитории опубликован код [первой бета-версии](https://github.com/AWProger/craftradar-launcher-android/releases/tag/v0.1.0-beta.1). Для старых сборок доступны [исходники beta.17](https://craftradar.ru/downloads/craftradar-launcher/CraftRadar-Android-0.1.0-beta.17-sources.zip) и [архив выпусков](https://github.com/AWProger/craftradar-launcher-android/releases).

## Воспроизведение APK

Это публикация мобильного кода. Для пересборки беты нужны дополнительные входные данные. `prepare.py` ожидает полный checkout FCL, графику интерфейса, текстуры скинов и модели мастерской. Сборка движка дополнительно использует готовые Android JRE, рендереры, библиотеки LWJGL и JNA, Gradle-зависимости и Android SDK/NDK. Из этого дерева и выборочной копии исходников движка получить тот же APK нельзя. Для точной сверки происхождения отдельного APK используйте `SOURCE-MANIFEST.json` из соответствующего архивного комплекта.

По исходным версиям, рецептам сборки, лицензиям и открытым вопросам для компонентов этой беты см. [проверенный перечень сторонних компонентов](THIRD-PARTY-SOURCES.md).

## Лицензия

AWProger распространяет собственный программный код CraftRadar в этом репозитории на условиях GNU General Public License, version 3 (GPL-3.0-only). Фрагменты FCL, необходимые для применения изменений, сохраняют лицензию и авторство исходного проекта. Для сторонних компонентов действуют лицензии их авторов. [Текст GPLv3](LICENSE) · [Лицензии зависимостей FCL](https://github.com/FCL-Team/FoldCraftLauncher/blob/6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2/README_EN.md#dependencies)
