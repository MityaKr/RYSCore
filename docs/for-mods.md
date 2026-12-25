# RYSCore для авторов сборок и модов

Документ описывает ядро **1.17.1** (Minecraft 1.21.1, NeoForge). Всё ниже взято из кода этой версии.

RYSCore это общее ядро семьи модов RYS: темы, окна, уведомления, панель кнопок, колесо действий и контракты, через которые моды семьи находят друг друга. Само по себе ядро ничего не добавляет в игру. Оно вложено в jar каждого мода семьи, отдельно ставить его не нужно.

- [Авторам сборок](#авторам-сборок): своя тема, файлы настроек, переезд с FTB.
- [Авторам модов](#авторам-модов): как подключить ядро, политика совместимости.
- [Контракты](#контракты): что ядро даёт модам и что бывает без реализации.

---

## Авторам сборок

### Своя тема

Тема это один файл JSON в ресурспаке или в ресурсах мода:

```
assets/<namespace>/ryscore_themes/<имя>.json
```

- id темы складывается из пути: `<namespace>:<имя>`. Поле `id` внутри файла ядро не читает.
- Все найденные темы попадают в общий список, одна тема действует на все моды семьи сразу. Встроенные идут первыми (`ryscore:slate`, `ryscore:vanilla`, `ryscore:glass`), остальные по id.
- Темы перечитываются вместе с ресурсами: включение ресурспака или F3+T. Перезапуск не нужен.
- Файл с тем же путём в ресурспаке выше по списку заменяет прежний. Так можно поправить и встроенную тему, например `assets/ryscore/ryscore_themes/slate.json`.
- Битый файл пропускается, в лог пишется `Не удалось прочитать тему …`.

Тема меняет только цвета, размеры и эффекты. Раскладку окон тема не меняет: дерево виджетов у всех тем одно.

#### Поля файла

| Поле | Что значит |
|---|---|
| `name` | Имя темы для игрока. Без него показывается id. |
| `font` | `"ryscore:inter"`: текст окон рисуется шрифтом Inter из ядра. Любое другое значение (во встроенной Vanilla Refined `"minecraft:default"`) или отсутствие поля: шрифт игры. Других шрифтов ядро 1.17 не знает. |
| `colors` | Цвета токенов (ниже). |
| `metrics` | Радиусы, фаска, вид вкладок. |
| `effects` | Тень и анимации. |

#### Цвета

- Значение `"#rrggbb"` (непрозрачный) или `"#aarrggbb"` (с прозрачностью).
- Число в ключе `<токен>.alpha` (от 0 до 1) умножает прозрачность цвета `<токен>`. Если такого токена в файле нет, берётся `<токен>.bg`: `"panel.alpha": 0.9` относится к `panel.bg`. Сам цвет должен быть задан в этом же файле.
- Незаданный токен берётся по цепочке запасных из кода ядра (`Theme.FALLBACK`). Например `card.bg` → `panel.bg`, `text.dim` → `text.muted` → `text.body` → `text.primary`, `state.warn` → `accent`. Поэтому короткая тема из десятка цветов уже рабочая.
- Цепочки сходятся к корневым токенам. Их стоит задать всегда: `panel.bg`, `panel.border`, `slot.bg`, `text.primary`, `accent`, `state.order` (цвет ссылок), `overlay`. Без значения у корня токен рисуется ярко-розовым `#ff00ff`, так пропуск сразу виден. Исключения со встроенным значением: `overlay` (затемнение), рамки (`panel.border` и родственные становятся прозрачными), `plate.bg` и `plate.border` (светло-серая подложка под чужие рецепты).
- У полотна карты, колеса действий и плашек уведомлений запасные заданы готовыми тёмными цветами: эти места тёмные в любой теме. Переопределять их не обязательно.

Основные группы токенов (полный набор с значениями смотрите во встроенной `slate.json` в jar ядра):

| Группа | Токены |
|---|---|
| Окна | `panel.bg`, `panel.border`, `sidebar.bg`, `column.bg`, `card.bg`, `card.border`, `row.alt`, `row.selected.bg`, `overlay` |
| Текст | `text.primary`, `text.body`, `text.secondary`, `text.muted`, `text.dim`, `link` |
| Акцент и состояния | `accent`, `accent.text`, `state.ok`, `state.warn`, `state.bad`, `state.order`, `callout.bg`, `callout.border` |
| Слоты и ячейки | `slot.bg`, `slot.border`, `slot.hover`, `slot.have.border`, `slot.miss.border`, `cell.bg`, `cell.border`, `plate.bg`, `plate.border` |
| Кнопки, поля, вкладки | `button.bg`, `button.border`, `button.fg`, `input.bg`, `input.border`, `search.bg`, `tab.active.bg`, `tab.active.fg`, `tab.inactive.bg`, `tab.inactive.fg`, `filter.active.bg`, `scroll.thumb` |
| Чипы и подсказки | `chip.mod.*`, `chip.fn.*`, `chip.tag.*` (`.bg`, `.fg`), `tooltip.bg`, `tooltip.border`, `tooltip.fg` (подсказки семьи в цвет темы: в vanilla светлые с тёмным текстом) |
| Поверх мира | `hud.bg`, `hud.border`, `hud.fg`, `hud.muted`, `wheel.*` (колесо действий) |
| Карта и награды | `map.bg`, `map.grid`, `map.draft`, `map.label.bg`, `map.label.fg`, `map.node.done`, `map.node.open`, `map.node.locked`, `medal.bronze`, `medal.silver`, `medal.gold`, `coin`, `cat.1` … `cat.12` |
| Фаска (тема с `bevel`) | `panel.bevel.light`, `panel.bevel.dark`, `slot.bevel.light`, `slot.bevel.dark` |

#### Размеры (`metrics`)

Радиусы задаются в пикселях макета (окно 1280×800, две единицы на пиксель интерфейса), не больше 40.

| Ключ | Что значит |
|---|---|
| `panel.radius`, `card.radius`, `slot.radius`, `button.radius`, `chip.radius`, `cell.radius`, `hud.radius` | Скругления окон, карточек, слотов, кнопок, чипов, ячеек списка, плашек поверх мира. |
| `tab.style` | `"pill"`: активная вкладка на пилюле, как в Glass. Любое другое значение (`"underline"`): линия акцента под активной, как в Slate. |
| `sidebar.flush` | `1`: боковая панель прижата к краю экрана на всю высоту. |
| `bevel` | Больше нуля: тема с фаской, как Vanilla Refined (без скруглений, выпуклые панели, закладки вместо вкладок). |
| `panel.bevel` | Толщина фаски окна в пикселях макета (по умолчанию 4). |
| `missing.alpha` | Прозрачность недостающего ингредиента. Читает RYSIndex. |

Ключи `slot.size` и `slot.gap` во встроенных темах ядро 1.17 не читает.

#### Эффекты (`effects`)

| Ключ | Что значит |
|---|---|
| `shadow` | `true`: тень под окнами и подсказками. |
| `animations` | `"normal"`: обычные движения. Любое другое значение (`"reduced"`): анимация внутри карточки уведомления сразу показана в конечном виде. |

Поле `blur` есть во встроенных темах, ядро 1.17 его не читает.

#### Пример: тёмная тема на основе Slate

Файл `assets/mypack/ryscore_themes/ember.json`, id темы `mypack:ember`. Цвета, которых здесь нет, возьмутся по цепочке запасных.

<!-- doc-example:theme (проверяет ThemeDocExampleTest) -->
```json
{
  "name": "Ember",
  "font": "ryscore:inter",
  "colors": {
    "panel.bg": "#1f1b18",
    "panel.border": "#3a312a",
    "sidebar.bg": "#181512",
    "card.bg": "#26211d",
    "card.border": "#40362e",
    "slot.bg": "#141110",
    "slot.border": "#2e2722",
    "slot.hover": "#352d27",
    "button.bg": "#2c2520",
    "button.border": "#40362e",
    "text.primary": "#faf6f2",
    "text.body": "#ebe4dc",
    "text.secondary": "#c2b8ad",
    "text.muted": "#968b80",
    "text.dim": "#6b6158",
    "accent": "#ff8a3d",
    "accent.text": "#1a1410",
    "state.ok": "#6fcf8f",
    "state.warn": "#e8894a",
    "state.bad": "#e36b6b",
    "state.order": "#6aa8ff",
    "tab.active.bg": "#3a312a",
    "tab.active.fg": "#faf6f2",
    "tooltip.bg": "#181512",
    "tooltip.border": "#40362e",
    "overlay": "#0e0c0a",
    "overlay.alpha": 0.55
  },
  "metrics": {
    "panel.radius": 12,
    "card.radius": 14,
    "slot.radius": 6,
    "button.radius": 9,
    "chip.radius": 6,
    "cell.radius": 7,
    "tab.style": "underline",
    "sidebar.flush": 1,
    "bevel": 0
  },
  "effects": {
    "shadow": true,
    "animations": "normal"
  }
}
```

Чтобы тема стояла у игроков с первого запуска, положите в сборку `config/ryscore/theme.json` (ниже).

### Файлы настроек

Ядро хранит настройки игрока в `config/ryscore/` папки игры. Они общие для всех миров и серверов. Сборка может положить свои файлы как начальные значения: в файле можно указать только нужные поля, остальные возьмутся по умолчанию. Игра перезаписывает файл, когда игрок меняет настройку, поэтому при обновлении сборки такие файлы лучше не заменять, иначе выбор игроков сбросится.

**`theme.json`**: выбранная тема.

```json
{ "theme": "mypack:ember" }
```

Тема с неизвестным id не ломает игру: берётся `ryscore:slate`.

**`ui.json`**: вид интерфейса.

<!-- doc-example:ui (проверяет UiDocExampleTest) -->
```json
{
  "scale": 0,
  "mapCorner": "TOP_RIGHT",
  "mapPercent": 25,
  "corners": { "PINNED_QUESTS": "TOP_LEFT", "INVITES": "BOTTOM_RIGHT" },
  "widgets": { "mymod:flow_board": "BOTTOM_LEFT" },
  "noticeSound": true,
  "noticeVolume": 100,
  "noticePlace": "RIGHT",
  "pointer": "EDGE"
}
```

| Поле | Значения |
|---|---|
| `scale` | Размер окон семьи: `0` (авто), `75`, `100`, `125`, `150`. Не зависит от GUI Scale игры. |
| `mapCorner` | Угол, который занимает миникарта: `TOP_LEFT`, `TOP_RIGHT` (по умолчанию), `BOTTOM_LEFT`, `BOTTOM_RIGHT`. Постоянные элементы семьи этот угол обходят. Если стоит RYSMap, угол задаёт он по выбору игрока. |
| `mapPercent` | Высота зоны карты в процентах высоты экрана, по умолчанию 25. |
| `corners` | Углы постоянных элементов: `STICKERS`, `PINNED_QUESTS` (по умолчанию `TOP_LEFT`), `INVITES`, `TEAM_CARD` (по умолчанию `BOTTOM_RIGHT`). |
| `widgets` | Углы виджетов HUD других модов по их id (с 1.23), например `"mymod:flow_board": "BOTTOM_LEFT"`. Без записи виджет стоит в углу, который выбрал его мод. |
| `pointer` | Указатель на место в мире (с 1.30): `EDGE` у края экрана (по умолчанию), `BOTTOM` внизу над полосой предметов, `OFF` выключен. |
| `noticeSound`, `noticeVolume` | Звук уведомлений семьи и его громкость от 0 до 100. |
| `noticePlace` | Где появляются уведомления: `RIGHT` (под зоной карты, по умолчанию), `CENTER` (под боссбарами), `LEFT`. |
| `seen` | Разовые подсказки, которые игрок уже видел. Значение `["keys"]` выключает карточку «Клавиши семьи» при первом входе. |

**`keys.json`**: свои клавиши игрока и колесо быстрых действий (клавиша колеса по умолчанию Ё, она же `` ` ``).

<!-- doc-example:keys (проверяет KeysDocExampleTest) -->
```json
{
  "version": 1,
  "bindings": { "rysmap:home": "key.keyboard.h+alt" },
  "rings": { "ryscore:mine": ["rysmap:home", "", "", "", "", "", "", ""] },
  "wheelMode": "hold"
}
```

| Поле | Значения |
|---|---|
| `bindings` | id действия → сочетание: имя клавиши игры (`key.keyboard.h`, `key.mouse.4`) и модификаторы `+ctrl`, `+shift`, `+alt` в этом порядке. Свои клавиши работают в мире без открытого окна. |
| `rings` | id кольца → восемь id действий, пустая строка это пустой сектор. Кольца ядра: `ryscore:mine`, `ryscore:moderation`, `ryscore:operator`, моды добавляют свои. Кольцо без записи берёт умолчания модов. |
| `wheelMode` | `"hold"`: держать клавишу, вести, отпустить над сектором. `"click"`: колесо открывается нажатием и ждёт клика. |

id действий объявляют моды (например `rysmap:home`). Кнопки панели семьи сами становятся действиями `ryscore:dock/<id кнопки>`. Полный список виден игроку в окне «Клавиши».

Рядом лежит служебный `retired-keys.txt`: ядро помнит в нём клавиши по умолчанию, которые мод снял (см. `KeyDefaults` ниже). Править его не нужно.

**`migrate.json`**: флаг переезда с FTB (следующий раздел).

### Переезд с FTB

Моды семьи умеют забрать данные FTB Teams, FTB Quests и FTB Chunks. Порядок, копию, отметки и отчёт ведёт ядро, перенос делает каждый мод своим шагом: `teams` (10), `quests` (20), `claims` (30), `map` (40).

Сами при запуске сервера шаги идут, только если сборка положила флаг `config/ryscore/migrate.json`:

<!-- doc-example:migrate (проверяет ThemeDocExampleTest) -->
```json
{ "v": 1, "from": "ftb", "steps": ["teams", "quests", "claims", "map"] }
```

- Шаг идёт, если он назван во флаге, ещё не сделан и сам считает себя нужным (данные FTB есть, мод FTB не загружен).
- Перед первым шагом ядро копирует `world/ftbteams`, `world/ftbchunks`, `world/ftbquests` и данные модов семьи в `world/rys/backup/ftb-<время>/`. Не удалось скопировать: шаги не идут.
- Файлы FTB не меняются и не удаляются. Шаг переносит только то, чего у мода ещё нет.
- Отметки лежат в `world/rys/migrate.json`, отчёт идёт в лог блоком `[rys-migrate]` и дописывается в `world/rys/migrate-report.txt`.
- Шаг, прошедший не целиком, отметку не получает и повторяется при следующем запуске.
- Другие поля флага читают сами шаги, их описывает мод шага.

Команды сервера (уровень оператора 4):

```
/rys migrate status        что сделано, что ждёт
/rys migrate run <шаг>     запустить шаг вручную, в том числе без флага
/rys migrate undo <шаг>    откатить шаг из копии, если мод это умеет
```

Шаг `map` клиентский: его запускает RYSMap у игрока, в командах сервера он не виден.

### Перенос игрока на новый UUID

У человека сменился UUID: ник без лицензии, переключение `online-mode`, мир из одиночной игры на сервере. Команда оператора (уровень 4, с 1.34) возвращает ему команду, землю, прогресс, дома и вещи:

```
/rys player move <старый> <новый>            показать, что переедет; ничего не меняет
/rys player move <старый> <новый> replace    то же с заменой того, что уже есть у нового
/rys player confirm                          перенести показанное, ответ ждём 60 секунд
```

- Старый и новый: ник или UUID. Ник ищется в `usercache.json` и данных мира, в сеть ядро не ходит. Если у ника два UUID, команда предложит выбрать.
- Оба игрока не должны быть на сервере.
- Перед переносом ядро сохраняет данные мира и копирует затрагиваемые файлы в `<мир>/rys/backup/player-<время>/`. Копия не получилась: ничего не меняется.
- Вещи и место, статистика, достижения переезжают по отдельности, если у нового их ещё нет или выбрана замена. Файлы старого после переноса лежат только в копии, поэтому вещи не удваиваются.
- Сбой одного мода не мешает остальным. Повтор команды безопасен: переехавшее второй раз не переедет.
- Мод, который переносить не умеет, назван в итоге строкой «Не переносит».
- Бан из списка игры переходит первым (1.34.2): новому тот же срок и причина, под старым он остаётся. Бан не перенёсся: остальное не трогается.
- Хозяина одиночного мира переносить не нужно, команда это скажет: игра сама держит его под прежним UUID.
- Питомцы, блоки других модов, права оператора и белый список остаются за старым UUID.
- В `<мир>/rys/player-move.txt` две записи на перенос: «начат» с путём к копии и «кончен» с итогом. Есть только первая: сервер остановился посреди переноса, повтори команду. Итог есть и в логе с меткой `[rys-player]`.

Вернуть как было проще обратным переносом: `/rys player move <новый> <старый>`, остальных игроков он не трогает. Из копии: остановить сервер, убрать файлы нового (`<новый>.*`) из `playerdata`, `stats`, `advancements`, иначе вещи окажутся у обоих, положить копию в папку мира, а содержимое её папки `server` рядом с `server.properties`. Земля, команды и квесты всех игроков вернутся к моменту переноса. Обе строки есть в конце записи в отчёте (1.34.3).

### Права

Права модов семьи объявлены узлами NeoForge PermissionAPI с именами вида `<мод>.<право>`, например `rysmap.place.manage`. Если на сервере стоит LuckPerms или другой обработчик прав, решает он. Иначе действует умолчание узла: оператор, модератор или любой игрок.

---

## Авторам модов

### Подключение

Ядро это отдельный мод с modid `ryscore` и своим jar. С 1.19.0 мод семьи его не вкладывает: ядро нужно для компиляции, а в `neoforge.mods.toml` объявлена обязательная зависимость. Игрок или сборка ставит jar ядра в `mods` рядом с модом; без него NeoForge не запускает игру и пишет, что не хватает RYSCore.

> **Состояние на 1.19.0.** Публичного maven-адреса у ядра пока нет. `gradlew publish` в репозитории ядра кладёт его в локальный maven-каталог `repo/`, оттуда его берут моды семьи. Пока адреса нет, подключиться можно только сборкой ядра из исходников.

**`gradle.properties`**

```properties
ryscore_version=1.19.0
```

**`build.gradle`**: репозиторий и зависимость (так подключён RYSTeams).

```groovy
repositories {
    maven {
        name = 'RYS family'
        url = rootProject.file('../RYSCore/repo')
        content { includeGroup 'works.repka.ryscore' }
    }
}

dependencies {
    // в jar мода не вкладывается: ядро стоит отдельным модом
    implementation "works.repka.ryscore:ryscore-neoforge:${ryscore_version}"
}

processResources {
    // к остальным свойствам mods.toml
    def props = [ryscore_version: ryscore_version]
    inputs.properties props
    filesMatching('META-INF/neoforge.mods.toml') { expand props }
}
```

**`neoforge.mods.toml`**

```toml
[[dependencies.${mod_id}]]
modId = "ryscore"
type = "required"
versionRange = "[${ryscore_version},2.0.0)"
ordering = "AFTER"
side = "BOTH"
```

Правила:

- **Ядро нельзя копировать к себе.** Ни классы, ни пакет `works.repka.ryscore`, ни затенение (shadow). Два мода с одним Java-пакетом не запускаются вместе: NeoForge падает с `ResolutionException`.
- **Несколько модов в сборке.** Ядро стоит одно на всех, его версия должна подходить диапазонам всех модов. Поэтому нижняя граница диапазона это версия, на которой мод собран, а верхняя `2.0.0`.
- **Не вкладывать ядро в свой jar** (jarJar). До 1.19.0 моды семьи так делали; теперь ядро это отдельный проект, и копия в каждом jar только мешает.
- **Потоки и стороны.** Клиентские контракты зовутся из главного потока клиента, серверные из потока сервера. Регистрация в реестрах ядра (действия, кнопки, слои, права) делается при запуске, порядок загрузки модов не важен.

Простейшее использование темы:

```java
Theme theme = ThemeManager.get();
theme.panel(g, x, y, w, h);
Draw.label(g, "Заголовок", x, centerY, 20, Type.Weight.SEMIBOLD, theme.c("text.primary"));
```

Цвета берутся только токенами темы (`theme.c(...)`), скругления только примитивами `Theme` и `Draw`: тогда окно мода меняется вместе с темой игрока.

### Совместимость 1.x

- В 1.x ядро только добавляет: публичные классы, методы, токены тем и форматы файлов не убираются и не меняют смысл. Несовместимая правка возможна только в 2.0.
- Новый токен темы всегда получает запасной в цепочке: старые темы не ломаются.
- Данные контрактов это классы со строителями (`Marker.builder(...)`) или фабриками (`Status.of(...)`), а не записи: новое поле не меняет конструктор и не роняет старые моды.
- **Исключение: контракты с `@Preview`** (`ClaimsApi`, `MapApi`, `TravelApi`, `Labels`, `Pointers`, `Places`). До выпуска 1.0 мода, который их реализует (RYSClaims, RYSMap), они могут меняться с записью в `CHANGELOG.md` ядра. Правило «только добавляем» включается для такого контракта, когда у него три потребителя.

---

## Контракты

Контракт ядра это интерфейс или реестр, через который моды семьи говорят друг с другом, не зная друг о друге. Один мод реализует контракт (`provide`), остальные пользуются (`get`). Без реализации у каждого контракта есть безопасное поведение по умолчанию, поэтому код мода не ветвится на «стоит ли сосед». Пакеты ниже от `works.repka.ryscore`.

### `team.TeamsApi`: команды

Сервер. Реализует RYSTeams. Без него каждый игрок играет соло: его команда имеет тот же UUID, что и он сам, `can` всегда разрешает, ленты нет.

- `TeamsApi.get().teamOf(player)`, `members(team)`, `leader(team)`, `allies(team)`, `name(team)`, `color(team)`: состав и вид команды.
- `can(player, permission)`: проверка права. Своё право мод объявляет `registerPermission("mymod:claim", label, Set.of(TeamsApi.LEADER, TeamsApi.OFFICER))`, строку в таблице прав рисует RYSTeams. Роли команды: `LEADER`, `OFFICER`, `MEMBER`, `GUEST`.
- `TeamsApi.listen(listener)`: создание команды (`onCreated`, с 1.23), вступление, уход, роспуск, слияние и его отмена, смена роли, союза, имени. Здесь мод переносит свои данные.
- `onlineMembers(team)`, `anyOnline(team)` (с 1.23): кто из команды сейчас на сервере, например чтобы заморозить командное состояние, пока все вышли. Соло: сам игрок, если он в сети.

```java
TeamsApi.listen(new TeamsApi.Listener() {
    @Override public void onCreated(UUID team, @Nullable UUID founder) { Nodes.bindFreeNode(team); }
    @Override public void onDisbanded(UUID team) { Nodes.release(team); }
});
boolean frozen = !TeamsApi.get().anyOnline(team);
```

`onCreated` приходит, когда команда появилась: игрок создал её, сервер завёл общую команду, команды перенесены из FTB, лидер восстановил распущенную (id прежний). К вызову участники уже в команде. Без RYSTeams команд нет и события не приходят.

### `claims.ClaimsApi`: земля и прогрузка (`@Preview`)

Сервер. Реализует RYSClaims. Без него земли нет: `ownerAt` отвечает `null`, `can` и `canMachine` разрешают всё, лимиты 0, `present()` ложь.

- `ownerAt(dimension, chunkX, chunkZ)`: чья земля (UUID команды).
- `can(player, dimension, pos, Action)` и `canMachine(dimension, from, profile, target, Action)`: можно ли игроку или машине строить, открывать, нажимать, трогать сущности.
- `addBonus(team, claims, forceLoaded)`, `addPlayerBonus(player, …)`: добавки к лимиту, например награда квеста. Подписка на занятие и освобождение чанков: `ClaimsApi.listen`.
- С 1.24 мод сам защищает свою постройку, без команд консоли: `claim(owner, dimension, chunks)` занимает без проверки прав, лимита и соседства (чужие чанки и закрытые измерения пропускаются), `release(owner, dimension, chunks)` освобождает сразу, без отсчёта, `forceLoad(owner, dimension, chunks, on)` включает прогрузку без её лимита. Чанки это упакованные `ChunkPos.asLong`, ответ это число чанков в нужном состоянии.
- `ClaimsApi.SERVER_LAND`: владелец «земля сервера» без команды. Строит на ней только оператор в режиме оператора, лимита и простоя нет. Сюда ставят ничейные постройки.

```java
LongSet node = LongSet.of(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
UUID owner = team != null ? team : ClaimsApi.SERVER_LAND;
ClaimsApi.get().claim(owner, level.dimension(), node);
ClaimsApi.get().forceLoad(owner, level.dimension(), node, true);   // билет по режиму прогрузки владельца
// постройка разрушена
ClaimsApi.get().release(owner, level.dimension(), node);
```

### `map.MapApi`: карта (`@Preview`)

Клиент. Реализует RYSMap. Без него `present()` ложь, `open` и `track` ничего не делают, `drawTiles` ничего не рисует и отвечает ложью. Реестры ядро хранит само: мод может регистрировать слои и пункты меню до загрузки RYSMap.

- `MapApi.get().layer(layer)`: свой слой меток и областей (`Marker.builder(id)…build()`).
- `menu(item)`, `menuGroup(group)`, `status(id, order, line)`, `mode(...)`, `tab(...)`: пункты меню по правой кнопке, строки под миникартой, режимы полотна, вкладки окна карты.
- `open(target)`, `track(target)`: открыть карту на месте, вести игрока к цели. `drawTiles(...)`: фон тайлов карты в чужом окне.

### `map.ServerMarkers`: метки с сервера (`@Preview`, 1.24)

Сервер. Мод ставит метку на сервере, RYSMap сама доставляет её игрокам, которым она видна, и рисует на слое карты. Своей сети у мода нет, клиентского кода тоже. Метки живут, пока работает сервер, ядро снимает их при остановке: при запуске сервера мод ставит их заново. Без RYSMap метки только хранятся, `served()` ложь.

```java
static final ResourceLocation NODES = ResourceLocation.fromNamespaceAndPath("prolom", "nodes");

// один раз, например в конструкторе мода
ServerMarkers.layer(ServerMarkers.Layer.builder(NODES)
    .name(Component.translatable("prolom.map.nodes")).icon("TARGET").order(40).build());

// узел построен или изменился: тот же слой и id заменяют прежнюю метку
ServerMarkers.put(ServerMarkers.Marker.builder(NODES, node.id())
    .pos(level.dimension(), x + 0.5, y, z + 0.5)
    .label(Component.literal("Узел Коры")).note(Component.literal("Поток 120/с"))
    .color(0xFFE4B23C).radius(16).alert(underAttack)
    .audience(ServerMarkers.Audience.team(team)).build());

// узел разрушен
ServerMarkers.remove(NODES, node.id());
```

- Кто видит: `Audience.everyone()`, `team(uuid)` (команда по `TeamsApi.teamOf`), `player(uuid)`.
- Значок задаётся именем из `ui.Icons.Shape` (`"TARGET"`, `"FLAG"`), у метки можно предмет (`item`). `alert(true)` рисует метку тревогой карты, `radius` добавляет круг области, `minimap(false)` прячет её с миникарты.
- Вызывать из потока сервера. Карта пересылает метки раз в секунду, когда что-то изменилось.

### `travel.TravelApi`: перемещения (`@Preview`)

Сервер. Реализует RYSMap: пауза по причине, разогрев, безопасная посадка, история «назад», проверка привата. Без него ядро переносит игрока простым телепортом без пауз и истории, `present()` ложь.

- `TravelApi.get().teleport(player, spot, reason)`: короткая форма. Полная: `teleport(player, Trip.to(spot).reason(...).skipCooldown().build())`. Итог `Result`: `DONE`, `WARMUP`, `PAUSE` или `DENIED` с причиной.
- `cooldown(player, reason)`: сколько секунд паузы осталось.
- `rememberBack(player, from, reason)`: записать место в историю «назад» без перемещения.

Причины `Reason.HOME`, `PLACE`, `BACK`, `STAFF` и другие, свою мод заводит `Reason.of("…")`. Всё, что телепортирует игрока в семье, идёт через этот контракт.

### `links.ItemLinks`: сведения о предмете

Клиент. Поставщик: мод, который знает что-то о предметах (RYSQuests: награды, сделки магазина, задачи). Потребитель: просмотрщик рецептов (RYSIndex). Без поставщиков просмотрщик ведёт себя так, будто сведений нет.

- `ItemLinks.register(provider)`: регистрация при запуске клиента.
- `Provider.cards(stack, Role.GIVES | Role.TAKES)`: карточки «как получить» и «где тратится», строитель `ItemLinks.Card.builder(group, id, title)`.
- `Provider.mentions(stack)`: упоминания для чипа в шапке карточки предмета. `version()` растёт, когда ответы могли измениться.

Поставщик сам решает, что игроку видно, и отдаёт готовые тексты без цветов. Ответы идут сразу, из готового индекса.

### `links.HelpPages`: страницы-понятия (1.24)

Клиент. Страница справки без предмета («Поток», «Сдвиг») лежит файлом просмотрщика с полем `concept` (формат в `docs/09-data-formats.md` RYSIndex). Любой мод открывает её по id, не завися от RYSIndex:

```java
ResourceLocation flow = ResourceLocation.fromNamespaceAndPath("prolom", "flow");
if (HelpPages.exists(flow)) HelpPages.open(flow);   // кнопка «Что это» в окне мода
Component name = HelpPages.title(flow);              // подпись ссылки, null без страницы
```

Без просмотрщика `present()` и `exists` ложь, `open` ничего не делает.

### `rate.RateSource`: темп машины (`@Preview`, 1.25)

Клиент. Калькулятор темпа RYSIndex считает линию в минуту. Время рецепта он берёт из раскладок категорий, а машина, у которой темп зависит от ступени, модулей и присадок, отвечает сама: объект её рецепта JEI реализует `RateSource` или мод регистрирует переходник.

```java
RateSources.register(r -> r instanceof MyProcessView v ? new MyRate(v) : null);

final class MyRate implements RateSource {
    public ResourceLocation rateId() { return view.id(); }
    public List<Stage> rateStages() { return List.of(Stage.builder(1).build(), Stage.builder(2).rate(3).build()); }
    public Result rateAt(Setup s) {
        double k = passport.mult(s.stage(), s.modules(), s.boosts());
        return Result.builder().rate(k).in(Flow.fluid(Fluids.WATER, 1000 * k)).out(Flow.item(output, 2 * k)).energy(600).build();
    }
}
```

Количества в минуту на одну машину, расход присадки помечается `Flow.asBoost()`, главный выход `Result.main`. Правила гнёзд и потолков считает мод машины, калькулятор их не повторяет.

С 1.26 рецепт может отдать готовые темпы своих входов (`rateGoals()`, по умолчанию пусто): у цели с нормой это «Удержание» и «Рывок». Калькулятор показывает их кнопками целей, когда игрок считает линию под этот предмет или жидкость.

```java
public List<Goal> rateGoals() {
    return List.of(Goal.builder(Component.literal("Удержание")).fluid(Fluids.WATER, 3000).build(),
        Goal.builder(Component.literal("Рывок")).fluid(Fluids.WATER, 7500).build());
}
```

### `flow.Meters`: счётчики на экране (`@Preview`, 1.26)

Игрок закрепляет машину, цель или слой и видит строку с темпом и состоянием, не открывая окно. Мод только отвечает, что показать; хранение закреплённого, доставку раз в секунду и виджет делает ядро.

Сервер. Источник регистрируется один раз (можно в конструкторе мода) и отвечает строкой или null:

```java
static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath("mymod", "drill");

Meters.register(SOURCE, (player, key) -> {
    Drill d = Drills.find(player.server, key);
    if (d == null) return null;                       // нет или не его: строки не будет
    return Meter.builder(SOURCE, key).title(d.name()).icon(new ItemStack(DRILL))
        .value(d.flowPerMinute()).norm(d.normPerMinute()).unit(Component.literal("мБ"))
        .state(d.sagging() ? Meter.State.LOW : Meter.State.OK, Component.literal(d.sagging() ? "проседает" : "держит норму"))
        .note(Component.literal("веха 2 из 4"))
        .place(GlobalPos.of(d.dimension(), d.pos())).action(Meters.SHOW_PLACE, null)
        .build();
});
```

Клиент. Кнопка мода закрепляет и открепляет строку:

```java
if (Meters.isPinned(SOURCE, key)) Meters.unpin(SOURCE, key);
else if (!Meters.pin(SOURCE, key)) { /* уже шесть строк */ }
```

- Ядро раз в секунду спрашивает источники обо всём закреплённом и шлёт игроку один пакет на все строки. Ключ строки придумывает мод (до 256 символов), он же его разбирает.
- Источник, бросивший исключение, пропускается, в лог идёт одна запись. Источника нет на сервере (мод не стоит): строка не отвечает и на экране её нет.
- `value` и `norm` в мере `unit`, обычно в минуту. Без нормы (0) строка показывает только число. Полоса это доля нормы.
- Состояние красит строку цветом темы: `OK` и `DONE` (`hud.ok`), `LOW` (`state.warn`), `STOPPED` (число серым, полоса `state.bad`). Вторая строка это слова состояния и `note` через точку.
- Закреплённое хранится по миру или серверу в `config/ryscore/meters.json`, не больше шести строк (`Meters.LIMIT`): `pin` отвечает ложью, когда места нет.
- Виджет `ryscore:meters` стоит в реестре HUD (`ui.Anchors.Widget`), угол игрок меняет в окне «Расположение на экране». Щелчок по строке при открытом чате или в этом окне выполняет действие строки, правая кнопка снимает строку с экрана.
- Действия живут на клиенте: `Meters.action(id, (meter, args) -> ...)`. В ядре есть `Meters.SHOW_PLACE`: если стоит карта (`map.MapApi`), открывает её на `place`; без карты ничего не делает.
- Машина в невыгруженном чанке: источник сам отдаёт последнее известное со `STOPPED` («чанк не загружен»), ядро таких записей не держит.

### `perm.Perms` и `perm.Roles`: права сервера

Сервер. Без RYSHelm умолчание узла даёт его роль по умолчанию, оператор это игрок с уровнем 2 и выше, модераторов нет. RYSHelm ставит таблицу ролей (`Perms.policy`) и решает, кто модератор (`Roles.provide`).

- `Perms.node("mymod", "place.manage", Roles.MODERATOR, label)`: объявить узел в конструкторе мода, до запуска сервера. Он становится узлом PermissionAPI `mymod.place.manage`, поэтому LuckPerms видит его.
- `node.test(player)`: проверка. Уровень оператора напрямую моды не спрашивают.
- `Roles.of(player)`, `Roles.atLeast(player, Roles.MODERATOR)`: роль сервера (`OPERATOR`, `MODERATOR`, `PLAYER`). Это роли сервера, не роли команды.

### `world.Labels`: подписи в мире (`@Preview`)

Клиент. Рисует RYSMap: значок, имя, расстояние, сквозь стены, общий лимит и отсечка по расстоянию. Пока реализации нет (`Labels.present()` ложь), мод рисует свои метки сам.

- `Labels.source(source)`: свой источник меток (`id()`, `labels(dimension)`).
- `Labels.ping(label)`: пинг, ядро хранит его до срока жизни. Своего слоя пингов мод не заводит.
- `Labels.visible(dimension, x, y, z)`: готовый отбор для реализации (лимит 24, отсечка 512 блоков по умолчанию). Подпись в точке, где стоит указатель `world.Pointers`, отбор пропускает: два имени на одном месте не нужны.

### `world.Pointers`: указатель на место (`@Preview`, 1.30)

Клиент, главный поток, реализация и рисование в ядре. Одна маленькая метка отвечает на вопрос «куда идти»: место вне кадра показывает стрелка у края экрана, в кадре метка висит над местом. Дальность не ограничена, RYSMap не нужен.

```java
Pointers.show(Pointers.Pointer.builder(ResourceLocation.parse("mymod:rock"))
    .pos(Level.OVERWORLD, 120.5, 70, -40.5)      // или .at(place), место из Places
    .name(Component.translatable("mymod.place.rock"))   // два-три слова
    .radius(8)                                   // ближе этого игрок дошёл, по умолчанию 6 блоков
    .lifetime(600)                               // секунд; без срока стоит до прихода или снятия
    .priority(10)                                // по умолчанию 0
    .onArrive(() -> Sounds.arrived())
    .build());
Pointers.remove(ResourceLocation.parse("mymod:rock"));
```

- **Не больше двух сразу** (`Pointers.LIMIT`): выше `priority`, из равных тот, что поставлен позже. Остальные ждут, `Pointers.has(id)` отвечает и про них.
- **Приход.** Игрок ближе `radius`: указатель снят, `onArrive` вызван один раз. С `returnsAt(64)` он не снят, а спрятан, и возвращается, когда игрок снова дальше этого (унесла смерть).
- **Повторный `show` с тем же id** заменяет прежний. Если место то же, приход помнится: ставить указатель можно хоть каждую секунду.
- **Другое измерение:** указатель молчит и чужого места не занимает.
- **Выход из мира** снимает все указатели. Мод ставит их заново, когда узнал от сервера, что ещё нужно.
- **Игрок главный:** в «Расположении на экране» он ставит метку к краю или вниз либо выключает (`Anchors.pointerPlace()`). Мод об этом не спрашивает, выключенный указатель просто не рисуется.
- `Pointers.removeAll("mymod")` снимает все указатели мода.

### `world.Places`: именованные места (`@Preview`, 1.30)

Клиент. Мод, который знает, где что-то стоит, даёт месту имя, а другой мод находит его, не зная координат. Так книга RYSQuests ведёт к скале, которую мод сборки ставит в каждом мире в своём месте (поле `pointer` задания).

```java
// клиент, один раз при запуске
Places.provide(ResourceLocation.parse("mymod:rock"), () -> ClientState.rock == null ? null
    : Places.Place.builder(Level.OVERWORLD, ClientState.rock.getCenter()).name(Component.translatable("mymod.place.rock")).radius(8).build());
```

- Источник спрашивают несколько раз в секунду: отвечать из памяти, без поиска по миру. `null`: места сейчас нет (не построено, ещё не пришло с сервера). Ошибка источника считается «места нет», в лог идёт одна запись.
- Координаты клиент получает от своего мода: контракт сам ничего по сети не шлёт.
- `Places.find(id)`, `known(id)`, `ids()`: для того, кто ведёт.

### `quest.QuestsApi`: книга квестов (`@Preview`, 1.21)

Реализует RYSQuests, без него «книги нет». Счётчики и прогресс задач (сервер) описаны в `docs/03-api.md` RYSQuests. Вызовы клиента, с 1.30:

- `QuestsApi.get().openQuest(id)`: открыть книгу на задании. `false`, и ничего не открылось, если книги нет, такого задания нет или игроку рано о нём знать.
- `QuestsApi.get().openBook()`: открыть книгу, как её клавиша.
- `QuestsApi.get().storyStep()`: id текущего шага сюжета или `null`.
- `QuestsApi.get().questFor(build)`: задание, которое ждёт эту постройку (`QuestRef`: id и название), или `null` (1.32). Для чипа «Задание» в окне машины.

### `builds.Builds` и `builds.ClientBuilds`: постройки (`@Preview`, 1.32)

Многоблочная постройка под одним id: сколько блоков уже стоит у команды, чего не хватает, строила ли она её раньше, как она выглядит. Отвечает мод, который такие постройки описывает (RYSMachines: id постройки это id машины), спрашивают книга, просмотрщик рецептов, ваш мод. Нет мода или id: `null`, 0, пустой список.

Сервер, `Builds`:

```java
BuildProgress p = Builds.progress(team, ResourceLocation.parse("mypack:kiln"), 1); // null: такой постройки нет
if (p != null && !p.done()) show(p.have(), p.need(), p.missing());                 // «113 из 144» и строки «не хватает»
Builds.show(player, build, 1);                                                      // NOTHING, PLACE или GHOST

Builds.listen(new Builds.Listener() {
    public void onBuilt(UUID team, ResourceLocation build, int stage) { }           // впервые собрана или новая ступень
    public void onProgress(UUID team, ResourceLocation build) { }                   // ход изменился, не чаще раза в секунду
});
```

- Владелец это UUID игрока или команды, `null`: все игроки сервера. `best(owners, …)` берёт лучший ответ нескольких владельцев.
- Засчитанная постройка остаётся засчитанной: разобрали, а `done` по-прежнему `true`.
- Главного блока ещё нет: `have` 0, `at` равно `null`, он первый в `missing`. В счёт блоков он не входит.
- `have == need`, а `done` ложно: на местах постройки стоят чужие блоки, их `wrong`.
- `BuildProgress.STREAM_CODEC` готов для вашего пакета: на клиент ход сам не ходит.

Клиент, `ClientBuilds`: `name`, `icon`, `stages`, `preview(build, stage)` для `scene.SceneView`, `builtStage(build)` для команды игрока, `of(предмет)` узнаёт постройку по контроллеру. Ответы можно запоминать до смены `version()`.

Свой мод с постройками: `Builds.register(BuildSource)` в конструкторе мода, `ClientBuilds.register(BuildView)` в клиентском. О переменах зовите `Builds.built`, `Builds.changed` и `ClientBuilds.changed`.

### `action.*`: действия, колесо, клавиши, ответы

Клиент, реализация в ядре. Колесо быстрых действий (клавиша Ё), окно «Клавиши» со своими сочетаниями игрока и конфликтами, ответы на запросы клавишами Y и N.

- `Actions.register(Action.builder(id).label(...).icon(...).group(Action.Group.PLACES).state(() -> Action.State.ready()).run(...).build())`: действие мода. Состояние (готово, пауза, недоступно с причиной) считает мод, колесо только показывает. Меняющийся список (каждое место, каждый дом): `Actions.provider(id, supplier)`. Короткое имя для тесного сектора: `Builder.shortLabel` или перевод `<ключ>.short`.
- `Actions.ring(Ring.builder(id)…)`, `Actions.suggest(ring, action)`: своё кольцо или подсказка в чужое. Перемещения собраны в набор `Actions.TRAVEL` («Телепорт…»).
- Ответы: запрос строится `Notice.buttons(source, id).accept(label, run).decline(label, run)`, клавиши Y и N ядро отдаёт самому новому такому уведомлению (`action.Answers`). Своих клавиш ответа моды не заводят.
- `KeyDefaults.retire(id, key, "key.keyboard.g")`: снять клавишу по умолчанию у тех, кто уже играл. Без этого у них останется старая: игра хранит все клавиши в `options.txt`.

### `migrate.Migrations`: переезд с FTB

Сервер (и клиент для шага карты). Реализация в ядре, шаги дают моды. Как это видит сборка, описано [выше](#переезд-с-ftb).

- `Migrations.register(step)`: шаг мода с `id()`, `order()`, `side()`, `needed(context)`, `run(context)` и, если умеет, `undo(context)`.
- `run` читает и считает в памяти, пишет базу мода одним сохранением, возвращает `Report` (`skipped`, `partial`). Повтор шага обязан быть безопасным.
- Файлы FTB читаются только `migrate.Snbt`. Клиентский шаг мод запускает сам: `Migrations.runClient(gameDir, stateDir, values)`.
- С 1.17.1 ответы `/rys migrate` идут в чат ключами `ryscore.migrate.*` с английским запасом (`Migrations.describeText`, `Outcome.text()`); лог и файл отчёта по-английски. Строки `Report.line`, `skipped`, `partial` ядро передаёт как есть: язык строк своего шага выбирает мод.

### `player.PlayerMoves`: перенос игрока на новый UUID (`@Preview`, 1.34)

Сервер. Реализация в ядре, переносят моды. Как это видит оператор, описано [выше](#перенос-игрока-на-новый-uuid). Если мод хранит на сервере что-то под UUID игрока, зарегистрируйте перенос в конструкторе мода: `PlayerMoves.register(new HomesMove())`. Если не хранит, скажите `PlayerMoves.nothingToMove("mymod")`, иначе команда назовёт мод среди тех, кто не переносит.

```java
/** Дома игрока: у каждого своя таблица «название, место». */
static final class HomesMove implements PlayerMoves.Provider {
    @Override public String modId() { return "mymod"; }
    @Override public Component name() { return Component.translatable("mymod.move.name"); }   // «Дома»
    @Override public int order() { return 40; }

    @Override
    public PlayerMoves.Findings preview(PlayerMoves.Context c) {
        HomeStore store = HomeStore.get(c.server());
        Map<String, BlockPos> old = store.homes.get(c.from()), own = store.homes.get(c.to());
        if (old == null || old.isEmpty()) return PlayerMoves.Findings.nothing();
        PlayerMoves.Findings out = PlayerMoves.Findings.found(Component.translatable("mymod.move.homes", old.size()));
        if (own != null && !own.isEmpty()) out.kept(Component.translatable("mymod.move.homes", own.size()));
        return out;
    }

    @Override
    public PlayerMoves.Report move(PlayerMoves.Context c) {
        HomeStore store = HomeStore.get(c.server());
        // сначала считаем в стороне: исключение здесь ничего не испортит
        Map<String, BlockPos> all = new HashMap<>(store.homes.getOrDefault(c.to(), Map.of()));
        store.homes.get(c.from()).forEach((name, pos) -> {
            String free = name;
            for (int i = 2; all.containsKey(free); i++) free = name + " " + i;
            all.put(free, pos);
        });
        // потом меняем: новому всё, у старого пусто, поэтому повтор ничего не удвоит
        store.homes.put(c.to(), all);
        store.homes.remove(c.from());
        store.setDirty();
        return PlayerMoves.Report.create().line(Component.translatable("mymod.move.homes", all.size()));
    }
}
```

Обязательны три метода, у остальных есть ответ по умолчанию:

- `modId()`: по нему ядро знает, что мод переносить умеет. Частей несколько: у каждой свой `id()` вида `mymod:homes`.
- `preview(context)`: что есть у старого и у нового. Ничего не меняет.
- `move(context)`: переносит. Зовётся, только если `preview` что-то нашёл и нет конфликта или выбрана замена. `null` значит «готово».
- `name()`: имя части в чате, по умолчанию имя мода. `order()`: команды 10, квесты 20, земля 30, карта 40, остальные 100.
- `files(context)`: какие файлы скопировать, путями от папки мира. `data/rys*.dat` ядро копирует само, остальное назовите: `List.of("rysclaims/log")`.
- `flush(context)`: записать на диск то, что лежит в памяти мимо `SavedData`. `SavedData` всех измерений ядро сохраняет само, до копии и после переноса.
- С 1.34.1 в `context` виден подтвердивший: `operator()` (UUID, у консоли `null`) и `operatorName()`. При показе имя пустое.
- `names(server)`: ники, которые мод помнит, если они у него есть. По ним оператор назовёт того, кого уже нет в `usercache.json`.

Конец переноса (1.34.1): `PlayerMoves.listen(done -> …)` в конструкторе мода. Зовётся один раз на подтверждённый перенос, после всех модов, даже если у самого мода переносить было нечего или кто-то не справился. Не зовётся, если не получилась копия: тогда ничего не менялось. Исключение слушателя перенос не ломает.

- `done.context()`: от кого, кому, кто подтвердил, где копия.
- `done.moved()`, `partial()`, `skipped()`, `failed()`: части по итогу, у каждой `modId()`, `id()`, `name()`, `lines()`. Строки говорят, что переехало, что осталось, почему не тронуто или какая ошибка. Файлы самой игры идут под `minecraft`, бан из её списка под `minecraft:bans`: мод наказаний сам его не переносит.

Проверка мода в JUnit без игры (1.34.1) идёт отдельным артефактом, в боевой jar он не попадает:

```groovy
testImplementation "works.repka.ryscore:ryscore-testkit:${ryscore_version}"
```

`PlayerMovesKit.run(PlayerMovesKit.context(папка, старый, "Old", новый, "New", false), null, "Server")` показывает и сразу переносит. `context.server()` в ней `null`.

Что ответить в `preview`:

| У старого | У нового | Ответ |
|---|---|---|
| ничего | что угодно | `Findings.nothing()` |
| есть | ничего | `Findings.found(что)`, ещё строки `andFound(что)` |
| есть | есть, складывается (дома, метки) | `found(…).kept(что у нового)` |
| есть | есть, сложить нельзя (своя команда) | `found(…).conflict(что у нового)`; переедет только с `context.replace()` |
| есть, но переносить нельзя | | `found(…).refuse(почему)` |

Правила переноса:

- Сначала посчитать, потом менять. Исключение из `move` оператор читает как «этот мод не тронут».
- После `move` у старого пусто: на этом держится безопасный повтор. Осталась часть: `Report.create().left(что и почему)`, итог будет «Частично».
- Замена (`context.replace()`): данные нового можно убрать, они уже в копии (`context.backupDir()`).
- Личное хранится под UUID игрока (команда из одного тоже), оно переходит от `from()` к `to()`. Id команды из нескольких человек не меняется: состав, роль и лидера правит только мод команд, а земля и прогресс такой команды остаются на месте. Лидером вместо старого становится новый.
- События `TeamsApi.Listener` при переносе не посылать: `onLeft` и `onDisbanded` заставят другие моды убрать то, что как раз переезжает.
- UUID старого бывает и внутри чужих записей: кто поставил метку, кого пустили на землю, кому запрещено. Замените и там.
- Оба игрока не в сети, но остальные играют: разошлите им обновлённое, если мод показывает его на клиенте.
- Метод `preview` зовётся и перед показом, и ещё раз перед переносом. Если ответ другой, ядро покажет план заново.
- Строки короткие, без имени мода: «команда VENIK, лидер», «чанков: 133». Ядро ставит их в скобки через запятую. Чат переводит их у игрока, лог и файл итога пишутся на языке сервера, поэтому берите `Component.translatableWithFallback` с английским запасом.

### `dock.Dock`: панель кнопок

Клиент, реализация в ядре. Цветные плитки модов семьи рядом с инвентарём. Без FTB Library панель стоит слева от инвентаря: её ставит мод-хозяин (`Dock.setHost`, сейчас RYSIndex) или само ядро. С FTB Library и без хозяина своей панели нет: мод кладёт кнопку в панель FTB своим файлом `sidebar_buttons`. Хозяин может заменить панель FTB своей, тогда кнопки FTB встают в неё после кнопок семьи.

```java
DockButton.builder("mymod_book").label(Component.translatable("mymod.dock"))
    .tile(0xFFE9A83A).icon(Icons.Shape.BOOK).key(MyKeys.OPEN).order(0)
    .action(BookScreen::open).register();
```

- `DockButton.builder(id)…register()`: кнопка с плиткой, значком (`icon` или белая текстура 42×42), клавишей в подсказке и действием.
- `replacesFtb("ftbquests_quests")`: спрятать кнопку FTB, которую заменяет мод.
- Каждая кнопка панели сама становится действием колеса `ryscore:dock/<id>`.

### `ui.Notices`: уведомления

Клиент, реализация в ядре. Каждое уведомление это настоящий тост игры, поверх мира и окон, в теме игрока, с паузой при наведении, кликом и звуком. Место выбирает игрок: справа под зоной карты, по центру или слева.

- `Notice.card(source, id)`, `Notice.big(...)`, `Notice.row(...)`, `Notice.buttons(...)`: вид уведомления; дальше `.title(...)`, `.lines(...)`, `.item(...)`, `.action(...)`, `.sound(...)`, `.summary(...)` и `.show()`.
- Источник и id вместе это ключ: новое уведомление с тем же ключом заменяет видимое. `Notices.dismiss(source, id)` убирает его.
- Подсказка кнопки (1.33): `.button(подпись, главная, действие, hint)`, `.accept(подпись, действие, hint)`, `.decline(подпись, действие, hint)`. Видна при наведении.
- Пока открыто окно семьи во весь экран, уведомления других модов ждут его закрытия (1.33). Сразу видны карточки с кнопками, со сроком (`timer`, `alive`), с ходом (`progress`) и ошибки (`bad`). Своё решение: `.important(true)` или `.important(false)`.
- Окно на `ui.ScaledScreen` (1.33): `noticeArea()` возвращает `{x, y, w, h}` свободного места внутри окна, `ownsNotice(source)` говорит, какие уведомления для него свои. Оба необязательны: без них ядро ставит карточку мимо рамки окна, а своими считает уведомления мода, которому окно принадлежит.
- Своих тостов и строк-уведомлений в других местах экрана моды семьи не рисуют.

### `ui.Anchors`: углы экрана

Клиент, реализация в ядре. Где стоят постоянные элементы семьи на игровом экране и какой угол занят картой.

- `Anchors.place(element, w, h, marginX, marginY)`: место элемента (`STICKERS`, `PINNED_QUESTS`, `INVITES`, `TEAM_CARD`) в его углу с учётом зоны карты.
- Свой виджет HUD (с 1.23): мод регистрирует его при запуске клиента, ядро рисует его поверх HUD игры в стопке с элементами семьи. Угол игрок меняет в окне «Расположение на экране» (действие колеса и окна «Клавиши», `Anchors.openLayout(parent)` для кнопки в своих настройках), выбор хранится в `ui.json` (`widgets`).

```java
// клиент, конструктор мода или FMLClientSetupEvent
Anchors.Widget.builder("mymod:flow_board")
    .label(() -> Component.translatable("mymod.hud.flow_board"))   // имя в окне «Расположение на экране»
    .corner(Anchors.Corner.BOTTOM_LEFT)                          // угол по умолчанию
    .body(new Anchors.Widget.Body() {
        @Override public int[] size(Theme t) {
            return FlowBoard.visible() ? new int[] {120, 36} : null;  // null: сейчас не виден и места не занимает
        }
        @Override public void draw(GuiGraphics g, Theme t, int x, int y, int w, int h, Anchors.Corner corner, float partialTick) {
            Draw.roundBox(g, x, y, w, h, 6f, Draw.alpha(t.c("hud.bg"), 0.92f), t.c("hud.border"));
            Draw.label(g, FlowBoard.title(), x + 6, y + 9, 12, Type.Weight.MEDIUM, t.c("text.primary"));
        }
    })
    .register();
```

- Размер и рисование в единицах интерфейса (`UiScale`), цвета только из темы. Ядро зовёт `size` и `draw` каждый кадр в главном потоке клиента; виджет, бросивший исключение, пропускается (одна запись в лог).
- Свой HUD-слой для такого виджета не нужен. Если мод всё же рисует сам, место даёт `Anchors.place(id, w, h, marginX, marginY)`, угол `Anchors.corner(id)`; своя кнопка «переставить» зовёт `Anchors.setCorner(id, Anchors.next(Anchors.corner(id)))`.
- `Anchors.mapCorner()`, `Anchors.topInset(corner)`: угол карты и нижний край её зоны. Карта сообщает свой угол `Anchors.setMapCorner`.
- `Anchors.occupied(corner)` (с 1.30): `{ширина, высота}` занятого элементами семьи в углу за последний кадр. Для того, что ходит по краю экрана и не должно ложиться на карточки.
- Размер чужой миникарты не учитывается: зона карты это доля высоты экрана (`mapPercent` в `ui.json`).

---

Лицензия ядра: код под MPL-2.0, графика и имя RYS принадлежат автору (`NOTICE.md`). Историю версий смотрите в `CHANGELOG.md`.
