# Участие в разработке

[English](CONTRIBUTING.md) | **Русский**

Спасибо, что помогаете с Exact Selection for Xaero's map. Сообщения об ошибках, идеи и пул-реквесты одинаково приветствуются.

## Как сообщить о проблеме

Откройте [issue](https://github.com/RigalHD/xaero-exact-selection/issues/new/choose) и укажите:

- версии мода, Minecraft, Fabric Loader, Fabric API, Xaero's World Map и, если установлена, Xaero's Minimap;
- что вы сделали, чего ожидали и что произошло на самом деле;
- журнал игры (`logs/latest.log`), если игра упала или инструмент перестал отвечать;
- скриншот, если что-то неправильно выглядит на карте или в окне.

Сохранённые области лежат в `config/xaero-exact-selection/`. Файл областей называет мир или сервер, к которому относится, поэтому прикладывайте его, только если готовы этим поделиться.

## Сборка и проверки

Gradle работает на Java 25, а Minecraft 1.21.11 собирается на Java 21. Если какой-то из них нет, Gradle скачает её сам, как и всё остальное, включая моды Xaero.

```sh
./gradlew build
```

Команда собирает мод под каждую версию Minecraft, запускает проверки JUnit на каждой и падает на неотформатированном коде и на любом предупреждении компилятора. JAR-файлы собираются в `build/libs/`. `./gradlew :26.2:build` собирает одну версию.

Перед пул-реквестом запустите ещё:

```sh
./gradlew spotlessApply
python3 tools/check_localization.py
```

`spotlessApply` форматирует код (palantir-java-format, 120 символов в строке). Проверка переводов следит, чтобы в обоих языковых файлах были одни и те же ключи и подстановки, чтобы каждый ключ использовался и чтобы у обоих README были одинаковые разделы.

Изменения на карте и в окнах лучше проверить и в настоящем клиенте. Игровые сценарии из [`gametest/`](gametest/README.md) открывают мир и управляют инструментом настоящими кликами и клавишами:

```sh
./gradlew -PgameTest :26.3:runClientGameTest
```

## Версии Minecraft

Один исходный код собирается под каждую поддерживаемую версию Minecraft с помощью [Stonecutter](https://stonecutter.kikugie.dev/). Каждая версия — это Gradle-проект в `versions/<версия>/`; его `gradle.properties` называет версии Minecraft, Fabric и Xaero, с которыми он собирается, и диапазоны, которые попадают в `fabric.mod.json`.

- Код в `src/` и `gametest/` написан под самую новую версию, 26.3.
- Переименования, которые проходят через много файлов (`GuiGraphicsExtractor` и его методы рисования, пакеты), переписываются для старых версий заменами из `stonecutter.gradle`.
- Всё остальное, что различается, отмечено в коде между `// spotless:off` и `// spotless:on`, чтобы форматтер не трогал разметку Stonecutter:

  ```java
  // spotless:off
  //? if >=26.2 {
  minecraft.gui.setScreen(screen);
  //?} else {
  /*minecraft.setScreen(screen);
  *///?}
  // spotless:on
  ```

  Тип, который есть только в одной версии, внутри её блока пишется полным именем: импорты переключать нельзя. `Platform` собирает различающиеся вызовы платформы (папки, выбор папки, экраны).
- Чтобы работать над старой версией в IDE, запустите `./gradlew "Set active project to 1.21.11"`: код в `src/` станет кодом этой версии. Перед коммитом запустите `./gradlew "Reset active project"`, чтобы код снова был для 26.3.
- Новая версия Minecraft — это новая строка в `settings.gradle` и новый `versions/<версия>/gradle.properties`.

## Правила

- Любой текст, который видит игрок, добавляется и в `en_us.json`, и в `ru_ru.json`. Сохранённая фигура по-русски называется «область».
- Всё, что заметит игрок, отмечается строкой в разделе `## Unreleased` файла [CHANGELOG.md](CHANGELOG.md).
- Если меняется работа с модом, обновите оба файла: [README.md](README.md) и [README.ru.md](README.ru.md).
- Один пул-реквест — одно изменение; в описании расскажите, как вы его проверили.
- Обращения к Xaero идут через `MapBridge` (World Map) и `WaypointAccess` (Minimap). Сторона миникарты обёрнута в `SafeWaypointAccess`, поэтому неподдерживаемая Minimap выключает функции вейпоинтов, а не роняет игру; новые обращения держите за этими двумя.

## Где что лежит

- `ExactSelectionController` хранит состояние; каждая часть интерфейса — это `UiPart`: `Hotbar` (панель, строка подсказок), `SelectionTip` (подсказка у выделения), `ActionWheel` (колесо действий), `ExactNumbers` (точные числа на карте), `SearchWindow`, `AreasWindow`, `GroupsWindow`, `NewAreaWindow`, `WaypointsWindow`, `TransferWindow`, `MapExport`, `SettingsWindow`, `RulerTool`, `PolygonTool` и другие.
- `InputRouter` разбирает мышь и клавиатуру, `MapOverlays` рисует на карте.
- Вид интерфейса — в `Skin` (рамки, цвета), `SkinButton`, `SkinField`, `SkinSlider`, `Item` (значки-предметы) и `PixelIcons`.
- Каждое окно описывает себя объектом `Window`; `Windows.window()` — единственное место, где они перечислены.
- `SavedAreaStore` читает и пишет файлы областей, `AreaExportService` записывает экспорт в PNG.
- В `src/test` — проверки JUnit, в `gametest/` — игровые сценарии, в `tools/` — проверка переводов и проверка API Xaero; `tools/sprites` рисует иконки и окно интерфейса.
- В `versions/` — настройки каждой версии Minecraft; `stonecutter.gradle` перечисляет, чем они различаются.

Отправляя изменения, вы соглашаетесь распространять их по [лицензии MIT](LICENSE).
