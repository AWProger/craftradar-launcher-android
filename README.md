# CraftRadar Launcher для Android

Мобильный лаунчер Minecraft Java с каталогом серверов CraftRadar, сборками Fabric, мастерской и гардеробом. Здесь опубликован код Android-интерфейса и изменений, которыми CraftRadar дополняет игровой движок Fold Craft Launcher.

## Текущий выпуск

На странице CraftRadar указаны версия, системные требования и контрольная сумма APK. Для изучения той же версии скачайте соответствующий архив исходников. Обе ссылки используют один манифест выпуска.

[Скачать CraftRadar для Android](https://craftradar.ru/launcher.php#android) · [Скачать исходники текущего APK](https://craftradar.ru/launcher_android_dl.php?sources=1)

Для Android `0.1.0-beta.15` (versionCode `15`) сохранён отдельный [архив исходников именно этого выпуска](https://craftradar.ru/downloads/craftradar-launcher/CraftRadar-Android-0.1.0-beta.15-sources.zip). Размер ZIP — 463 576 411 байт. SHA-256 — `fdc549eee4393efdb56a9afbe39e8d2b31baf8405c98e9290e151d9d0919cbcd`.

## Код в этом репозитории · 0.1.0-beta.1

Версия для прямой установки работает на ARM64 с Android 8 и новее и системной страницей памяти **4 КБ**. На устройствах с другим размером страницы приложение сообщает об ограничении до открытия игровой среды. Размер страницы подключённого устройства можно проверить командой `adb shell getconf PAGE_SIZE`. Для этой беты ожидается `4096`.

| Что проверить | Значение |
| --- | --- |
| Пакет Android | `ru.craftradar.launcher` |
| Версия | `0.1.0-beta.1`, versionCode `1` |
| SHA-256 подписанного APK | `9fc14b475d6306da9c677dea66667c3e4ccc412d3be5c11f16d5d8e245ee523f` |
| SHA-256 сертификата издателя | `ff1f6d4031c472266a1255e6ef093d366fa24418c191f8fc00cefb81fbbe368e` |

Сертификат скачанного файла можно проверить командой `apksigner verify --verbose --print-certs CraftRadar-Android-0.1.0-beta.1.apk` из Android SDK Build Tools. Сверьте строку `certificate SHA-256 digest` со значением в таблице.

## Как изучать код

- `android/app/src/main/java/ru/craftradar/mobile/` содержит интерфейс, работу с аккаунтом и серверными API, сборками, настройками и внешним видом игрока.
- `engine-preview/mobile/ru/craftradar/mobile/` содержит мобильные компоненты, подключаемые к FCL, включая запуск игры и обработку ссылок на серверы.
- `engine-preview/prepare.py` и соседние модули применяют изменения CraftRadar к закреплённой версии FCL. `verify.py` проверяет архитектуру игровых библиотек и Java VM в APK. `page_size_report.py` проверяет выравнивание нативных компонентов.

Для просмотра исходного движка выполните из корня репозитория (Python 3.11+ и Git с поддержкой sparse checkout):

```sh
python3 scripts/fetch_engine_sources.py ../fcl-engine-sources
```

Скрипт получает исходники и уведомления о лицензиях из официального репозитория FCL и проверяет коммит `6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2`. [Закреплённая версия FCL](https://github.com/FCL-Team/FoldCraftLauncher/tree/6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2)

Параметр `--component` выбирает исходники Cacio17, исходную базу OpenJDK 8/17/21/25 или соответствующий рецепт Android-сборки. Например, `python3 scripts/fetch_engine_sources.py ../android-jdk21-recipe --component android-jdk21-recipe`. Полный список доступен через `--help`.

## Воспроизведение APK

Это публикация мобильного кода. Для пересборки беты нужны дополнительные входные данные. `prepare.py` ожидает полный checkout FCL, графику интерфейса, текстуры скинов и модели мастерской. Сборка движка дополнительно использует готовые Android JRE, рендереры, библиотеки LWJGL и JNA, Gradle-зависимости и Android SDK/NDK. Из этого дерева и выборочной копии исходников движка получить тот же APK нельзя. Для точной сверки происхождения отдельного APK используйте `SOURCE-MANIFEST.json` из соответствующего архивного комплекта.

По исходным версиям, рецептам сборки, лицензиям и открытым вопросам для компонентов этой беты см. [проверенный перечень сторонних компонентов](THIRD-PARTY-SOURCES.md).

## Лицензия

AWProger распространяет собственный программный код CraftRadar в этом репозитории на условиях GNU General Public License, version 3 (GPL-3.0-only). Фрагменты FCL, необходимые для применения изменений, сохраняют лицензию и авторство исходного проекта. Для сторонних компонентов действуют лицензии их авторов. [Текст GPLv3](LICENSE) · [Лицензии зависимостей FCL](https://github.com/FCL-Team/FoldCraftLauncher/blob/6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2/README_EN.md#dependencies)
