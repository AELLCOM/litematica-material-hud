# Changelog

## 1.0.53+26.1.2 — 28.12.2026: стройка по большой схеме без замираний

**RU**

**Игра больше не замирает на мгновение, когда строите по большой схеме.** Если казалось, что раз в пару секунд запаздывает мышь, — это было оно.

- fix — с диапазоном слоёв и включённой «Опорой с соседнего слоя» мод после поставленных блоков перебирал все видимые слои за один кадр. На пробной схеме со 118 видимыми слоями игра замирала до 71 мс примерно раз в две секунды, теперь на это уходит 1–2 мс. Голограммы те же.
- fix — список материалов пересчитывал всю схему заново после любого изменившегося блока в загруженном мире, даже далеко от стройки. Теперь пересчитываются только чанки, где что-то поменялось.
- fix — в Party с «Скрывать блоки без опоры» опора из соседнего слоя могла не попасть в список ни к кому: закреплена она была за одним участником, а нужна блоку другого. Теперь она в списке у того, за кем закреплена. Party лучше обновиться всем вместе.

На очень больших схемах после смены слоя опоры с соседнего слоя появляются не разом, а от ближних к дальним.

**EN**

**The game no longer freezes for a moment while you build from a big schematic.** If it felt like your mouse lagged every couple of seconds while building, this was it.

- fix — with a layer range and "Support from the next layer" on, the mod went through every visible layer in a single frame after you placed blocks. On a test schematic with 118 visible layers the game froze for up to 71 ms about every two seconds; now this takes 1–2 ms. The holograms are the same.
- fix — the material list counted the whole schematic from scratch after any block change in the loaded world, even far from the build. Now only the chunks where something changed are recounted.
- fix — in a Party with "Hide blocks without support" on, a support block from the next layer could be missing from everyone's list: it belonged to one member but was needed by another member's block. It is now in the list of the member it belongs to. All Party members should update together.

On very large schematics, supports from the next layer appear nearest first after you switch layers, not all at once.

## 1.0.52+26.1.2 — 27.12.2026: весь мод под 26.1–26.1.2

**RU**

Прошлая сборка под 26.1.2 была 0.0.18 от 2 сентября. Теперь здесь то же, что в 1.0.52 для 26.2 (всё, что вышло между ними, — в CHANGELOG дерева `litematica-material-hud-26.2`). Главное:

- **Окно «Схемы»** (кнопкой на экранах Litematica или своей клавишей): «Библиотека» с превью, «Размещения» с редактором, «Материалы», «Выделение», «Смотреть на мир», сохранение схемы — в том числе «Сохранить из мира голограмм».
- Easy Place и Ghost Alpha — в том же состоянии, что на 26.2.

Чем порт отличается от 26.2 внутри: глубина кадра прямая, превью рисуется своим проходом; старый путь Easy Place у Litematica 0.27 лежит в `WorldUtils`, как в 1.21.11; серного источника и его состояний в 26.1.2 нет.

**EN**

The previous 26.1.2 build was 0.0.18. This one matches 1.0.52 for 26.2: the **Schematics window** (a button on the Litematica screens, or your own key) with Library, Placements, Materials and Selection, "Look at the world", saving schematics (including "Save from the hologram world"), and the current Easy Place and Ghost Alpha.

## 0.0.18+26.1.2

**EN**

**The built-in Zone Focus module has been cut out — it exists as a standalone mod.** The zone engine lives entirely in **Litematica Zone Focus** (https://modrinth.com/mod/litematica-zone-focus) — install it if you used zones. Nothing changes in how the two mods work together: zone-scoped counting, the zone name in the panel header, verification and storage search across the zone, the shared button row on Litematica's screens — all as before; the "Zone Focus" tab in Material HUD's settings still appears when the standalone mod is installed and, as before, edits its live settings. Zones are not lost: the zones file always belonged to the standalone mod.

**Five toggles are gone — their behaviour is now always on.** "Open doors, set levers", "Fill shelves" and "Cycle by clicking" in Easy Place, "Page inside containers" and "Count with the panel hidden" in the HUD. They were safety switches while the features were new; the features have settled and turning them off served no purpose — the settings rows are removed, and "Cycle by clicking" is no longer off by default. Old config values are simply ignored.

**fix — Easy Place no longer stacks a spare fence on top of the one it just placed.** Fences, fence gates, walls, panes, bars and redstone wire get their connections from the surroundings, not from the click: until the neighbour along the line is built, the placed block differs from the schematic by a connection or two. The mod read such a cell as unfinished and lifted Litematica's two-second hold on it — the click then landed on an already occupied cell, and vanilla placement pushes such a click one cell past the clicked face, usually upwards. Litematica's own guard does not catch this, and ours ("Only from the schematic") only covered cells inside the placement box — which ends right above the top row of a fence. A cell that differs only in connections now counts as done, and any displaced Easy Place click into a cell the schematic leaves empty is cancelled, wherever that cell lies.

**RU**

**Встроенный модуль Zone Focus вырезан — у него есть отдельная (standalone) версия.** Движок зон целиком живёт в моде **Litematica Zone Focus** (https://modrinth.com/mod/litematica-zone-focus) — поставьте его, если пользовались зонами. Совместная работа двух модов не изменилась ни в чём: подсчёт по зоне, имя зоны в заголовке панели, проверка и поиск по зоне, общий ряд кнопок на экранах Litematica — как раньше; вкладка «Zone Focus» в настройках Material HUD остаётся при установленном отдельном моде и, как и раньше, правит его живые настройки. Зоны не теряются: файл зон и так принадлежал отдельному моду.

**Пять переключателей убраны — их поведение теперь включено всегда.** «Открывать двери, включать рычаги», «Заполнять полки» и «Перебирать кликами» в Easy Place, «Листать в контейнерах» и «Считать при скрытой панели» в HUD. Это были страховки на время обкатки; режимы устоялись, выключать их незачем — строки настроек убраны, а «Перебирать кликами» заодно перестал быть выключенным по умолчанию. Старые значения в конфиге просто игнорируются.

**fix — Easy Place больше не ставит лишний забор поверх только что поставленного.** У забора, ограды, стены, панели, решётки и провода соединения с соседями задаются не кликом, а окружением: пока сосед по линии не построен, стоящий блок отличается от схемы одним-двумя соединениями. Мод считал такую клетку недоделанной и снимал с неё двухсекундную блокировку Litematica — клик уходил в уже занятую клетку, а ванильная установка уводит такой клик на клетку за гранью, чаще всего вверх. Собственная защита Litematica здесь не срабатывает, а наша («Только по схеме») ловила лишь клетки внутри области размещения — над верхним рядом забора она уже кончается. Теперь клетка с расхождением только по соединениям считается готовой, а любой съехавший клик Easy Place в пустую по схеме клетку отменяется, где бы она ни лежала.

## 0.0.17+26.1.2

**EN**

**fix — Zone clipping works again when the standalone Litematica Zone Focus mod is installed.** Material HUD carries a built-in copy of Zone Focus which correctly goes dormant when the standalone mod is present — but it still claimed the render hooks, and while dormant it filtered nothing. Schematic blocks, block entities, entities, the schematic raytrace and verifier mismatch markers stopped being limited to the active zone. The dormant module now leaves those hooks to the standalone mod.

**fix — Easy Place: a skipped cell is no longer silent.** With "Skip what would go in wrong" enabled, the mod cancels the click when it cannot place the block in the orientation the schematic asks for — most often an orientable block such as a log. Litematica counts the cell as handled either way and holds it for two seconds, so from the outside it looked as if the mod had simply stopped placing there. It now says so in chat, once per cell, and the reason goes to "Easy Place debug".

**RU**

**fix — Обрезка по зоне снова работает, когда установлен отдельный мод Litematica Zone Focus.** Material HUD несёт внутри себя копию Zone Focus, и она правильно засыпает при установленном отдельном моде — но всё равно забирала себе хуки отрисовки, а спящая ничего не фильтровала. Блоки схемы, блок-энтити, сущности, трассировка луча по схеме и маркеры несовпадений верификатора перестали ограничиваться активной зоной. Теперь спящий модуль оставляет эти хуки отдельному моду.

**fix — Easy Place: пропуск клетки больше не молчит.** При включённом «Пропускать то, что встанет неверно» мод отменяет клик, если не может поставить блок в том повороте, который просит схема, — чаще всего это ориентируемый блок вроде бревна. Litematica всё равно считает клетку обработанной и держит её две секунды, поэтому снаружи это выглядело так, будто мод просто перестал ставить вот здесь. Теперь он говорит об этом в чат, один раз на клетку, а причина уходит в «Отладку Easy Place».

## 0.0.16+26.1.2

**EN**

**fix — the "mark the zone" button in the inventory no longer hides under the effects panel or
collides with the recipe book.** Its position was decided once, when the screen opened, and always
sat to the right of the window. But the vanilla inventory draws the active effects panel there —
since 26.x it is on the right, not on the left as it used to be — so the button ended up beneath
it; an open recipe book shifts the window right and pushed the button to the screen edge; and an
effect appearing mid-session, the book being closed or the GUI scale changing recalculated
nothing. The spot is now picked every frame from the free space: normally to the right, level with
the top of the window; with active effects, to the left; and when the recipe book occupies the
left, to the right below the effects panel. The panel is measured by the game's own rules (32 px
in the narrow variant, otherwise the width of the free space, 33 px per row). On a cramped screen
the button moves below the window or hugs the edge, so it stays clickable; in creative the "above
the window" option is skipped because the tab row lives there. Widgets other mods add to the
screen are taken into account too — the button will not sit on top of them.

**RU**

**fix — кнопка «разметить зону» в инвентаре больше не прячется под панелью эффектов и не
наезжает на книгу рецептов.** Место считалось один раз при открытии экрана и всегда справа от
окна. Но справа же ванильный инвентарь рисует панель активных эффектов — с 26.x она именно
справа, а не слева, как было раньше, — и кнопка оказывалась под ней; раскрытая книга рецептов
сдвигает окно вправо, и кнопка уезжала к краю экрана; появившийся по ходу дела эффект, закрытая
книга или смена масштаба интерфейса ничего не пересчитывали. Теперь место выбирается каждый кадр
по свободному пространству: обычно справа вровень с верхом окна, при активных эффектах — слева,
а если слева раскрыта книга рецептов — справа под панелью эффектов. Панель считается по правилам
самой игры (32 px в узком варианте, иначе по ширине свободного места, шаг строки 33). На тесном
экране кнопка уходит под окно или прижимается к краю, оставаясь нажимаемой; в креативе вариант
«над окном» не рассматривается — там ряд вкладок. Чужие виджеты, добавленные на экран другими
модами, тоже учитываются: на них кнопка не встаёт.

## 0.0.15+26.1.2

**EN**

**sync — the 26.1.x build has caught up with the 26.2 line.** Everything the 26.2 branch gained
since 0.0.6 is here: the built-in Ghost Alpha and Easy Place modules with their own settings tabs,
the shelf check, the Zone Focus module (zones, counting by zone, schematic clipping, mouse
marking) and its tab, the movable HUD panel, the storage-search fixes, and the Easy Place fixes up
to tick-based pacing. Two notes for this branch: the hanging-sign guard in Easy Place is not
available, because Litematica 0.27.x has no placement-protocol API to hook, and the mod now needs
Litematica 0.27.12 with malilib 0.28.11.

**fix — the mod's button on Litematica's render layers screen no longer overlaps the new "All"
tab.** In Litematica 0.27.12 the tab row on the render layers screen is built by looping over every
config tab, and a seventh one — "All" — joined it; before that six buttons were created by name.
Our slot allocator measured the row as six tabs, so the addon button landed exactly one "All"
width too far left and covered it. The screen is now asked whether it has that tab instead of the
answer being hardcoded: on 0.27.12 the row counts seven tabs, on earlier versions six, and the
layout is right either way. Litematica's config screen was already asked this way — only the
render layers screen disagreed. The fix is shared by all our Litematica addons, so the buttons
overlap neither Litematica's tabs nor each other.

**RU**

**sync — сборка для 26.1.x догнала ветку 26.2.** Здесь всё, что появилось в 26.2 после 0.0.6:
встроенные модули Ghost Alpha и Easy Place со своими вкладками настроек, проверка полок, модуль
Zone Focus (зоны, подсчёт по зоне, обрезка схемы, разметка мышью) со своей вкладкой, перетаскиваемая
панель HUD, правки поиска по хранилищам и правки Easy Place вплоть до темпа по тикам. Два замечания
по ветке: страховка висячих табличек в Easy Place недоступна — в Litematica 0.27.x нет API протокола
установки, за который она цепляется; и мод теперь требует Litematica 0.27.12 с malilib 0.28.11.

**fix — кнопка мода на экране слоёв Litematica не наезжает на новую вкладку «All».** В
Litematica 0.27.12 ряд вкладок на экране «Слои отрисовки» стал собираться циклом по всем вкладкам
настроек, и в нём появилась седьмая — «All»; прежде шесть кнопок создавались поимённо. Наш
распределитель слотов считал длину ряда по шести вкладкам, поэтому кнопка аддона вставала ровно
на ширину «All» левее и накрывала её. Теперь наличие вкладки спрашивается у самого экрана, а не
задаётся константой: с 0.27.12 ряд считается по семи вкладкам, на прежних версиях — по шести, и
раскладка верна в обоих случаях. Экран настроек Litematica спрашивал экран и раньше — расходился
только экран слоёв. Правка общая для всех наших аддонов Litematica, так что кнопки не наезжают ни
на вкладки Litematica, ни друг на друга.

## 0.0.6+26.2

**EN**

**New: block verification.** Press Ctrl + B — the mod checks the area it counts and outlines every problem in the world: red for a missing block, orange for a wrong block, yellow for a wrong state, blue for an extra block. It is live — a marker appears or disappears the moment you place or break something, and an area coming back into render distance is re-checked on its own. The check follows exactly what the panel counts: your current layer selection, or the zone when Litematica Zone Focus owns the counting area — and it runs alongside Zone Focus's own verification without conflicts. A new "Verification" settings tab holds the master switch, the four categories, see-through, box fill, draw range and the box limit.

**Fixed: chests marked for items they do not contain.** Container contents are remembered per position, and several different paths could write the wrong contents — or write them where no reopening could ever correct them:

- a container screen that was NOT the chest you clicked (your own inventory, a crafting table, a furnace, a mount's inventory, a chest minecart or boat) could be recorded as that chest's contents;
- a right-click that never opened anything (sneak-placing a block against a chest, a blocked or protected chest) still armed the recording for 15 seconds — the window is now 3 seconds and such clicks no longer arm it at all;
- two containers opened in quick succession could swap their contents;
- when a double chest was taken apart and rebuilt, the snapshot stranded on the other half stayed visible forever, because every later opening wrote to a different key;
- an item-frame label kept a chest glowing for an item that had run out;
- blocks that only look like containers to the game (crafter, chiseled bookshelf, jukebox, decorated pot, campfire, lectern) could carry a mark that nothing could ever clear.

A mark is now shown only if opening that very container would overwrite it, so anything wrong heals itself the next time you open the chest. Leftover records from the old versions are cleaned up automatically.

Known limitation: on servers where a plugin replaces a chest's screen with its own (shops, crates, protection menus), that screen is indistinguishable from a real chest for the client and its items may still be recorded. Deleting `config/layerlist_storage.json` clears such records.

**RU**

**Новое: проверка блоков.** Нажмите Ctrl + B — мод проверяет считаемую область и обводит в мире каждую проблему: красным пропущенный блок, оранжевым не тот блок, жёлтым не то состояние, голубым лишний. Проверка живая: рамка появляется и гаснет в момент установки или поломки, а область, вернувшаяся в прорисовку, перепроверяется сама. Проверяется ровно то, что считает панель: текущий выбор слоёв, а при активной зоне Litematica Zone Focus — зона; с собственной проверкой Zone Focus работает бок о бок без конфликтов. Новая вкладка настроек «Проверка»: главный выключатель, четыре категории, сквозь стены, заливка рамок, дальность и предел рамок.

**Изменено: сообщения в чате раскрашены по смыслу.** Каждая строка мода начинается с метки `»` фирменного синего, а слова внутри несут цвет того, о чём говорят: в сводке проверки *пропущено* красное, *не тот блок* оранжевое, *не то состояние* жёлтое, *лишние* голубые — категория с нулём остаётся серой; поиск по хранилищам перечисляет названия блоков ровно теми цветами, которыми они помечены в мире и в панели. Включение — зелёное, выключение — серое, всё, что требует внимания, — янтарное. Сообщения больше не сливаются друг с другом и с чатом сервера.

**Исправлено: сундуки подсвечивались предметами, которых в них нет.** Содержимое хранилищ запоминается по координате, и сразу несколько путей могли записать не то содержимое — или записать его туда, где никакое повторное открытие его уже не исправит:

- содержимым сундука мог записаться экран, который к нему не относится (свой инвентарь, верстак, печка, инвентарь ездового животного, сундук-вагонетка или лодка с сундуком);
- клик, который ничего не открыл (поставил блок крадучись у сундука, сундук перекрыт или приватный), всё равно взводил запись на 15 секунд — теперь окно 3 секунды, а такие клики его вообще не взводят;
- два контейнера, открытых подряд, могли поменяться содержимым;
- когда двойной сундук разбирали и собирали заново, снимок, застрявший на второй половине, оставался видимым навсегда — все последующие открытия писались уже по другому ключу;
- рамка-этикетка держала подсветку сундука по закончившемуся предмету;
- блоки, которые только для кода игры выглядят контейнерами (крафтер, книжная полка с резьбой, музыкальный блок, горшок с узором, костёр, кафедра), могли носить метку, которую нечем было снять.

Теперь метка показывается, только если открытие этого самого контейнера её перезапишет, — поэтому всё неверное лечится следующим открытием сундука. Остаточные записи от старых версий убираются автоматически.

Известное ограничение: на серверах, где плагин подменяет экран сундука своим (магазины, кейсы, меню привата), такой экран для клиента неотличим от настоящего сундука и его предметы всё ещё могут записаться. Такие записи убирает удаление `config/layerlist_storage.json`.

## 0.0.5+26.2

**EN**

- **Build progress is now remembered.** A chunk you have visited keeps its counted progress when it leaves render distance — and survives leaving the world or server. The HUD no longer resets to "not built" on low render distance or after a rejoin.
- New HUD line: "N chunks beyond render distance — using saved progress". The old "counted as not built" line now only covers chunks that were never visited.
- Saved progress lives in `config/layerlist/verify-cache/`, one file per world and dimension, refreshed the moment a chunk is loaded again. It is tied to the exact placement (position, rotation, mirror) and layer selection, so a moved schematic never picks up stale numbers.
- **Fixed: closing the game straight from a world no longer loses the last seconds of saved progress** — the cache is now also written on game shutdown, not only on leaving to the menu.
- **Fixed: rebinding hotkeys now takes effect immediately.** The settings screen did not refresh malilib's key-to-hotkey map after a bind changed, so a newly assigned key stayed dead until restart — only combinations that still contained one of the old keys would fire.
- **New: mouse buttons can be bound.** While capturing a bind, press any mouse button except the left one — right, middle and side buttons are recorded just like keyboard keys.
- **Fixed: the "No schematic loaded" warning no longer lies.** The settings header used to check only the placement selected in Litematica; now any enabled placement counts — matching what the mod actually counts.
- Fixed: typing in the mod switcher's dropdown filter now works on the "Move HUD" screen.
- Fixed: tooltips of button rows no longer show an empty "Default:" line.
- First release built for all three game versions: 26.2, 26.1–26.1.2 and 1.21.11.

**RU**

- **Прогресс стройки теперь запоминается.** Чанк, в котором вы побывали, сохраняет посчитанный прогресс после выхода из прорисовки — и переживает выход из мира или с сервера. Панель больше не сбрасывается в «непостроено» при низкой прорисовке и после перезахода.
- Новая строка панели: «N чанков за пределами прорисовки — по сохранённому прогрессу». Прежняя «считаются непостроенными» осталась только для чанков, где вы ни разу не были.
- Сохранённый прогресс лежит в `config/layerlist/verify-cache/` — файл на мир и измерение, обновляется в момент повторной прогрузки чанка. Привязан к точному размещению схемы (позиция, поворот, зеркало) и выбору слоёв, поэтому сдвинутая схема никогда не подхватит устаревшие цифры.
- **Исправлено: закрытие игры прямо из мира больше не теряет последние секунды сохранённого прогресса** — кеш пишется и при выключении игры, а не только при выходе в меню.
- **Исправлено: переназначение клавиш действует сразу.** Экран настроек не обновлял карту «клавиша → хоткей» в malilib после смены бинда, поэтому новая клавиша молчала до перезапуска — срабатывали только комбинации, где оставалась одна из старых клавиш.
- **Новое: в бинд можно записать кнопки мыши.** Во время захвата нажмите любую кнопку мыши, кроме левой — правая, средняя и боковые записываются так же, как клавиши клавиатуры.
- **Исправлено: предупреждение «Схема не загружена» больше не врёт.** Шапка настроек проверяла только выбранное в Litematica размещение; теперь считается любое включённое — ровно то, что мод и считает.
- Исправлено: набор в фильтре переключателя модов работает и на экране «Передвинуть панель».
- Исправлено: в подсказках строк-кнопок больше нет пустой строки «По умолчанию:».
- Первый релиз сразу для трёх версий игры: 26.2, 26.1–26.1.2 и 1.21.11.

## 0.0.3+26.2

**EN**

- **Counting no longer depends on render distance.** Blocks are read from the schematic itself, so chunks beyond render distance are counted too — as not built. The HUD line changed from "+N chunks not loaded" to "N chunks beyond render distance, counted as not built".
- **New: "Mark colors from blocks"** (off). When on, every mark takes its color from the block itself; when off, marks are painted with the mod's bright palette. Switching it recolors the current marks on the spot.

**RU**

- **Подсчёт больше не зависит от дальности прорисовки.** Блоки читаются из самой схемы, поэтому чанки за пределами прорисовки тоже посчитаны — как непостроенные. Строка панели сменилась с «+N чанков не прогружено» на «N чанков за пределами прорисовки — считаются непостроенными».
- **Новое: «Цвета меток из блоков»** (выкл). Если включить, каждая метка берёт цвет самого блока; если выключить — метки красятся яркой палитрой мода. Переключение перекрашивает текущие метки на месте.

## 0.0.2+26.2

Everything that changed since the first public build (0.0.1).

**EN**

- **A new settings screen**, shared with Litematica Zone Focus: four tabs — HUD, Search, Highlight, Hotkeys — split into sections.
- **Every value is visible at a glance**: On/Off next to the toggle, the number in its own field, the key combination written out in full.
- **Search through all the settings** with `Ctrl` + `F`.
- **Reset** a single option, a whole tab or everything, with the confirmation right where you clicked.
- **The screen warns you when a setting will get in your way**: one row per page while the search follows the page, a refresh slower than five seconds, the smallest search radius, marks with neither stripes nor labels.
- **A status line** says when the mod cannot count anything right now, or when another mod has taken over the counting area.
- **MaLiLib's mod switcher works on the mod's screens too**, so you can jump to another add-on's settings from the header.
- **The mod icon** marks the settings header and the Material HUD button in Litematica's settings.
- **The Material HUD button now sits in Litematica's own row of tabs** and no longer disappears on the Render Layers tab. Its place does not depend on which add-on loaded first.
- **New: "Only empty spots"** (on). A block is counted only where the spot is empty, so a wrong block standing in the way no longer inflates the numbers. Turn it off for the old count.
- **New: "Chat messages"** (on). One switch silences everything the mod writes to chat.
- **The panel position screen was rebuilt**: drag the panel with the mouse, it snaps to the screen edges and centre, `Alt` + `Y` opens it, and Done / Back to Litematica's spot / Cancel finish the job. Chips show where the panel stands, how big it is and its scale.
- Cancel there brings back the position you came in with; only "Back to Litematica's spot" forgets your own coordinates.
- Turning **"Custom position"** off no longer forgets where you had put the panel.
- **Key bindings are colour-coded** by what they do, and every one of them has a reset button.
- **"Show shortfall" is off by default** now, so the red `need N` is yours to turn on. Your other settings are left untouched.
- **"See through blocks" is gone** — marks are always visible through walls. The mark sits inside the block, so with the option off a chest hid its own mark.
- **"Panel position" moved** out of the settings header into the HUD tab, section Placement.
- **Add-on buttons moved to the settings header**, each in its own colour; more than three fold into a "…" menu.
- **Fixed:** marks took the wrong colour from the block — sculk came out yellow, and leaves, grass and other tinted blocks came out grey.
- **Fixed:** two blocks of a similar colour could get marks from opposite ends of the spectrum, which is how a moss block ended up pink. Close colours now differ slightly, or by brightness.
- **Fixed:** the panel header no longer touches the first row of the list, and the panel is no longer a pixel short of its own content.

**RU**

- **Новый экран настроек**, общий с Litematica Zone Focus: четыре вкладки — HUD, «Поиск», «Отметки», «Клавиши» — разбитые на секции.
- **Значение каждой настройки видно сразу**: «Вкл/Выкл» рядом с тумблером, число в своём поле, сочетание клавиш прописано целиком.
- **Поиск по всем настройкам** по `Ctrl` + `F`.
- **Сброс** одной настройки, вкладки или всего сразу, с подтверждением там же, где нажал.
- **Экран предупреждает, когда настройка начнёт мешать**: одна строка на странице при поиске за страницей, пересчёт реже пяти секунд, минимальный радиус поиска, отметки без полосок и подписей.
- **Строка состояния** говорит, когда считать нечего или когда область подсчёта задал другой мод.
- **Переключатель модов MaLiLib работает и на экранах мода** — из шапки можно уйти в настройки соседнего аддона.
- **Иконка мода** стоит в шапке настроек и на кнопке Material HUD в настройках Litematica.
- **Кнопка Material HUD встала в родной ряд вкладок Litematica** и больше не пропадает на вкладке «Отображение слоёв». Её место не зависит от того, какой аддон загрузился первым.
- **Новое: «Только пустые места»** (вкл). Блок считается нужным только там, где место свободно, и не тот блок на пути больше не раздувает числа. Выключить — вернётся прежний подсчёт.
- **Новое: «Сообщения в чат»** (вкл). Один переключатель заглушает всё, что мод пишет в чат.
- **Экран расположения панели переделан**: панель таскается мышью, прилипает к краям и центру экрана, открывается по `Alt` + `Y`, кнопки «Готово» / «Вернуть к углу Litematica» / «Отмена». Чипы показывают, где панель стоит, какого она размера и с каким масштабом.
- «Отмена» там возвращает позицию, с которой вошёл; свои координаты стирает только «Вернуть к углу Litematica».
- Выключение **«Своего расположения»** больше не забывает, куда ты поставил панель.
- **Привязки клавиш раскрашены по смыслу**, и у каждой есть кнопка сброса.
- **«Показывать нехватку» теперь выключено по умолчанию** — красное `нет N` включаешь сам. Остальные твои настройки не трогаются.
- **Настройки «Видно сквозь блоки» больше нет** — отметки всегда видно через стены. Отметка сидит внутри блока, и с выключенной опцией сундук закрывал сам себя.
- **«Расположение панели» переехало** из шапки настроек во вкладку HUD, секцию «Размещение».
- **Кнопки аддонов переехали в шапку настроек** и помечены своим цветом; больше трёх сворачиваются в меню «…».
- **Исправлено:** отметки брали с блока не тот цвет — скалк выходил жёлтым, а листья, трава и другие тонированные блоки серыми.
- **Исправлено:** два блока похожего цвета могли получить отметки с разных концов спектра — так блок мха становился розовым. Теперь близкие цвета отличаются чуть-чуть или яркостью.
- **Исправлено:** шапка панели больше не слипается с первой строкой списка, а сама панель не обрезает своё содержимое на пиксель.

---

# Архив: внутренние номера сборок до выпуска

## 1.3.3+26.2

**EN**

- The HUD position screen now looks like every other screen of the pair: the same panel with rounded corners, the crumb above it, the title with the live X/Y next to it, status chips, the footer rule and the same Done / Back to Litematica's spot / Cancel buttons with their hover and press animations. Nothing about how the panel is dragged, snapped or saved has changed.
- The chips show at a glance whether the panel sits in its own spot or in Litematica's, how large it is on screen and, when it is not 1.00×, its scale.

**RU**

- Экран расположения HUD теперь выглядит так же, как остальные экраны пары: та же панель со скруглениями, надпись-путь над ней, заголовок с живыми X/Y рядом, чипы состояния, линия над подвалом и те же кнопки «Готово» / «Вернуть к углу Litematica» / «Отмена» с их анимациями наведения и нажатия. Перетаскивание панели, прилипание к краям и сохранение не изменились.
- Чипы сразу показывают, стоит панель на своём месте или в углу Litematica, какого она размера на экране и, если масштаб не 1.00×, какой он.

## 1.3.2+26.2

**EN**

- **New: "Only empty spots" (on by default).** A block counts as needed only where the world is empty. A spot taken by the wrong block or the wrong state no longer inflates the shortfall — you cannot place anything there anyway until it is cleared, and finding those spots is what verification is for. Turn it off to get the old count back, mismatches included.
- **New: "Chat messages" (on by default).** One switch silences everything the mod writes to chat — the panel toggle and the storage search.
- Note on the numbers: the option changes the material list and the progress bar, not Zone Focus's zone percentages. A zone with a wrong block still counts as unfinished there, and Zone Focus's verification highlights exactly which spots.

**RU**

- **Новое: «Только пустые места» (по умолчанию вкл).** Блок считается нужным только там, где в мире пусто. Место, занятое не тем блоком или не тем состоянием, больше не раздувает нехватку: поставить туда всё равно нечего, пока не расчистишь, а искать такие места — работа проверки схемы. Выключить — вернётся прежний подсчёт вместе с несовпадениями.
- **Новое: «Сообщения в чат» (по умолчанию вкл).** Один переключатель заглушает всё, что мод пишет в чат: панель и поиск по хранилищам.
- Про числа: опция меняет список материалов и полосу прогресса, но не проценты зон в Zone Focus. Там зона с не тем блоком по-прежнему недостроена, а проверка Zone Focus подсвечивает, где именно.

## 1.3.1+26.2

**EN**

- **Fixed: 1.3.0 crashed the game when Litematica's config screen opened.** The helper class holding the addon slot order sat in the mixin package, and Mixin refuses to transform a class there that is not a registered mixin. The constants moved back into the mixins themselves. Found by opening the screen in the game — 1.3.0 must not be used.
- **Fixed: the addon buttons no longer cover Litematica's own tabs.** When the native tab row already fills the window, the addon group used to slide left on top of "Hotkeys" and "Render Layers"; now it drops to a second row, right-aligned. On a wide window nothing changes.
- **Fixed: text in every control sat one pixel too high.** Vertical centring assumed a 9 px line where the font paints 8, so the gap above and below was uneven — most visible in the keybind boxes.
- **Fixed: the reset icon was a broken glyph.** `⟲` is not in the game font; it is now the same 7×7 pixel mask the mod has always used, centred in its box.
- **Keybind rows are colour-coded**, the same way as in Zone Focus: the panel toggle green, paging and screens blue, storage search the colour of its marks, clearing the marks red — as a square next to the name and as the border and a faint fill of the key box itself.
- Tab labels get less padding instead of wrapping to a second row when they do not fit.

**RU**

- **Исправлено: 1.3.0 крашила игру при открытии настроек Litematica.** Класс с порядком слотов кнопок лежал в mixin-пакете, а Mixin отказывается трансформировать класс оттуда, если он не зарегистрирован как миксин. Константы вернулись в сами миксины. Поймано открытием экрана в игре — 1.3.0 ставить нельзя.
- **Исправлено: кнопки аддонов больше не наезжают на вкладки Litematica.** Когда нативный ряд уже занял всё окно, группа аддонов сдвигалась влево поверх «Hotkeys» и «Render Layers»; теперь она уходит на вторую строку, прижатая вправо. На широком окне ничего не меняется.
- **Исправлено: текст во всех контролах стоял на пиксель выше центра.** Центрирование считало строку в 9 px, а шрифт рисует 8, поэтому зазор сверху и снизу был разным — заметнее всего в полях привязок.
- **Исправлено: иконка сброса была битым глифом.** `⟲` в шрифте игры нет; теперь это та же маска 7×7, что всегда была в моде, по центру своей рамки.
- **Строки привязок раскрашены по смыслу**, как в Zone Focus: панель — зелёный, листание и экраны — синий, поиск по хранилищам — цвет его отметок, сброс отметок — красный. Цвет идёт и квадратом у названия, и обводкой с лёгкой заливкой самого поля клавиши.
- Подписи вкладок сжимают отступ вместо переноса на вторую строку, когда не влезают.

## 1.3.0+26.2

**EN**

- **Fixed: the Material HUD button no longer disappears on Litematica's "Render Layers" screen.** That tab is a separate screen class (`GuiRenderLayer`) that draws Litematica's tab row itself, and the addon button was only added to `GuiConfigs` — so it vanished the moment you switched to that tab. The button is now added to both screens, in the same slot, with the same width.
- **"Show shortfall" is off by default.** The red "need N" next to a count is opt-in now.
- **"See through blocks" is gone as a setting — marks are always drawn on top.** The dot sits inside the block, so with the option off the chest hid its own mark; nothing was gained by being able to turn it off.
- **Every keybind row has a reset icon.** It used to appear only after you changed the binding; since clicking a keybind clears it first, there was no visible way back to the default.
- **The panel position screen got the Zone Focus look**: rounded buttons with the same fill, border and hover animation, a card for the hint line, a green frame around the panel being dragged, the mod name above the hint as a tracked crumb. Both mods now share one look on every screen.
- **The description no longer starts with "A Litematica add-on by Aell_"** — the author is already in the "Author" field. All 14 languages.
- Icon replaced with the 512×512 one.
- Settings changed by previous versions are migrated: this release forces "Show shortfall" back to its new default once, then leaves your choices alone.

**RU**

- **Исправлено: кнопка Material HUD больше не пропадает на экране «Отображение слоёв» Litematica.** Эта вкладка — отдельный класс экрана (`GuiRenderLayer`), который сам рисует ряд вкладок Litematica, а кнопка аддона добавлялась только в `GuiConfigs` — поэтому исчезала, стоило переключиться на эту вкладку. Теперь кнопка добавляется на оба экрана, в тот же слот и той же ширины.
- **«Показывать нехватку» выключено по умолчанию.** Красное «нет N» рядом с количеством теперь включается вручную.
- **Настройки «Видно сквозь блоки» больше нет — отметки всегда рисуются поверх.** Точка сидит внутри блока, так что с выключенной опцией сундук закрывал собственную отметку; возможность её выключить не давала ничего.
- **У каждой строки с клавишей есть иконка сброса.** Раньше она появлялась только после изменения бинда, а клик по бинду его сначала стирает — вернуться к дефолту было нечем.
- **Экран расположения панели получил вид Zone Focus**: скруглённые кнопки с той же заливкой, обводкой и анимацией под курсором, плашка-карточка для строки подсказки, зелёная рамка вокруг перетаскиваемой панели, имя мода над подсказкой разрежённым шрифтом. Теперь у обоих модов один вид на всех экранах.
- **Описание больше не начинается с «Аддон к Litematica от Aell_»** — автор и так указан в поле «Автор». Все 14 языков.
- Иконка заменена на 512×512.
- Настройки, сохранённые прошлыми версиями, переносятся: этот выпуск один раз возвращает «Показывать нехватку» к новому значению по умолчанию и больше в твой выбор не лезет.

## 1.2.0+26.2

**EN**

- **Fixed: the panel header no longer touches the first row of the list.** The list start was a fixed offset while the header height varies with the progress line and the panel scale; now it is derived from the measured header plus a guaranteed gap. The panel height was one pixel short of its own content too.
- **Fixed: storage colours are actually taken from the item icon now.** Red and blue channels were swapped when reading the texture, which is why sculk came out yellow. Runtime tints (leaves, grass) are applied before averaging, so tinted blocks no longer read as grey.
- **Fixed: a colour is no longer thrown across the wheel to keep marks apart.** Two items with close hues used to push one of them up to 194° away — that is how a moss block became pink. Now the nudge is at most 18°, and if that is not enough the marks differ by brightness instead; the fixed palette is the last resort, not the second one.
- **"Panel position" moved out of the settings header into the HUD tab**, section "Placement", where it belongs. `Alt+Y` and the drag screen itself are unchanged; the header slot stays reserved for buttons other mods register.
- **The settings screen got the look of Zone Focus's zones screen**: rounded rows and controls, an animated toggle knob, a status plate with a coloured dot, a fading hover.
- **The Material HUD button now sits in Litematica's own tab row**, sized and styled like the native tabs, right after them.
- **The mod switcher from MaLiLib is available on our screens too** — settings and the panel position screen. Material HUD itself now appears in that list.
- The middle footer button reads "Reset tab (N)" in full.

**RU**

- **Исправлено: шапка панели больше не слипается с первой строкой списка.** Начало списка было фиксированным смещением, а высота шапки переменная — она зависит от строки прогресса и масштаба панели; теперь оно считается от измеренной шапки плюс гарантированный зазор. Заодно высота панели была на пиксель меньше её собственного содержимого.
- **Исправлено: цвет отметки действительно берётся с иконки предмета.** При чтении текстуры красный и синий каналы менялись местами — именно поэтому скалк выходил жёлтым. Рантайм-тонировка (листья, трава) теперь применяется до усреднения, так что тонируемые блоки больше не читаются как серые.
- **Исправлено: цвет больше не отбрасывает на другую сторону круга ради различимости.** Два предмета с близкими оттенками могли развести на 194° — так блок мха и становился розовым. Теперь сдвиг не больше 18°, а если этого мало, отметки разводятся по яркости; фиксированная палитра — последнее средство, а не второе.
- **«Расположение панели» переехало из шапки настроек в вкладку HUD**, секция «Размещение», где ему и место. `Alt+Y` и сам экран перетаскивания не изменились; слот в шапке остался за кнопками, которые регистрируют другие моды.
- **Экран настроек получил вид экрана зон Zone Focus**: скруглённые строки и элементы, анимированный бегунок тумблера, плашка состояния с цветной точкой, плавная подсветка под курсором.
- **Кнопка Material HUD встала в родной ряд вкладок Litematica**, того же размера и стиля, сразу за нативными вкладками.
- **Переключатель модов из MaLiLib теперь есть и на наших экранах** — в настройках и на экране расположения панели. Сам Material HUD тоже появился в этом списке.
- Средняя кнопка футера читается полностью — «Сбросить вкладку (N)».

## 1.1.0+26.2

**EN**

- **A brand new settings screen, shared with Litematica Zone Focus.** Same grid, same palette, same behaviour in both mods.
- **The value of every option is always visible**: On/Off next to the toggle, the number in its own field, the key combo spelled out in full.
- **Search across all tabs** on Ctrl+F, with the matching fragment highlighted and the tab name in front of each row.
- **Sections inside a tab** with headers.
- **Warnings instead of silence**: one block per page with the search following it, a refresh slower than five seconds, the smallest search radius, marks with neither stripes nor labels — each says what will go wrong without blocking anything.
- **A status line** under the tabs when there is something to say, including when another mod has taken over the counting area.
- **Reset on three levels**: one row, the whole tab, or the whole config, with confirmation in place instead of a popup.
- **The HUD position screen was rebuilt** to the same palette and now has Done, Cancel and "Back to the Litematica corner". Cancel restores the position you came in with; only "Back to the corner" erases the saved coordinates.
- Turning "Custom position" off no longer loses the coordinates — turn it back on and the panel returns where you put it.
- Add-on buttons moved from the footer to the header and are marked in their own colour; more than three collapse into a "⋯" menu.
- The button in Litematica's own settings now keeps a fixed slot order regardless of which mod loaded first.

**RU**

- **Совершенно новый экран настроек, общий с Litematica Zone Focus.** Одна сетка, одна палитра, одно поведение в обоих модах.
- **Значение каждой настройки видно всегда**: «Вкл/Выкл» рядом с тумблером, число в своём поле, сочетание клавиш прописано целиком.
- **Поиск сразу по всем вкладкам** по Ctrl+F, совпавший кусок подсвечен, перед строкой — имя вкладки.
- **Секции внутри вкладки** с заголовками.
- **Предупреждения вместо молчания**: один блок на странице при поиске за страницей, пересчёт реже пяти секунд, минимальный радиус поиска, отметки без полосок и подписей — каждое говорит, что пойдёт не так, и ничего не блокирует.
- **Строка состояния** под вкладками, когда есть что сказать, — в том числе когда область подсчёта задал другой мод.
- **Сброс на трёх уровнях**: строка, вкладка, весь конфиг, с подтверждением на месте вместо всплывающего окна.
- **Экран расположения панели переделан** в ту же палитру: «Готово», «Отмена» и «Вернуть к углу Litematica». «Отмена» возвращает позицию, с которой вошёл; координаты стираются только кнопкой возврата к углу.
- Выключение «Своего расположения» больше не теряет координаты — включил обратно, панель вернулась туда же.
- Кнопки аддонов переехали из футера в шапку и помечены своим цветом; больше трёх сворачиваются в меню «⋯».
- Кнопка в настройках самой Litematica теперь занимает постоянный слот независимо от того, какой мод загрузился первым.

## 1.0.6+26.2

**EN**

- **Storage search colours now come from the item's own icon.** Coal is no longer marked pink: the icon texture is averaged with a bias towards its saturated pixels, then pulled up in saturation and brightness so the marker reads against a dark world. Items whose colours would be indistinguishable get their hue nudged apart; greys (coal, iron, quartz) fall back to the old palette instead, since shifting the hue of a grey changes nothing.
- **A reset button on every settings row.** It appears next to the control only while the value differs from the default, and one click puts that single option back.
- **The settings screen got noticeably tighter**: a narrow column pinned to the left edge, shorter tabs and rows, smaller footer buttons.
- **Colour marks in the settings** where colour means something: shortfall red, progress bar green, storage markers and in-chest highlight cyan, world boxes and labels blue.
- **A Material HUD button in Litematica's own settings screen**, in the tab row on the right. Zone Focus takes the slot next to it when both mods are installed.
- The HUD position screen now says "Back" instead of "Done" — it does exactly that.

**RU**

- **Цвета поиска по сундукам берутся из иконки самого предмета.** Уголь больше не помечается розовым: текстура иконки усредняется с перевесом в сторону насыщенных пикселей, затем цвет дотягивается по насыщенности и яркости, чтобы отметка читалась в тёмном мире. Предметам, чьи цвета глазом не различить, оттенок разводится; серым (уголь, железо, кварц) вместо этого достаётся цвет старой палитры — сдвигать оттенок у серого бессмысленно.
- **Кнопка сброса у каждой строки настроек.** Появляется рядом с элементом управления, только когда значение отличается от стандартного, и одним щелчком возвращает именно эту настройку.
- **Экран настроек стал заметно плотнее**: узкая колонка у левого края, ниже вкладки и строки, меньше кнопки в футере.
- **Цветные метки в настройках** там, где цвет что-то значит: нехватка — красная, полоса прогресса — зелёная, отметки на сундуках и подсветка в контейнере — голубые, рамки и подписи в мире — синие.
- **Кнопка Material HUD в настройках самой Litematica**, в строке вкладок справа. Zone Focus занимает соседний слот, если стоят оба мода.
- На экране расположения HUD вместо «Готово» теперь «Назад» — кнопка ровно это и делает.

## 1.0.5+26.2

**EN**

- **The settings screen works like the old one again.** The panel sits at the left edge instead of being centred, tabs and footer buttons line up from the left at the width of their own labels, and option rows show just the name — the description is a tooltip that appears when the pointer is over the row. The tooltip is drawn in the mod's own style, not in the vanilla frame with its purple border.
- **A hotkey for the HUD position screen**: `Alt+Y` by default. Settings stay on `Ctrl+Y` — mod screens are on Alt, settings on Ctrl.
- **Storage markers are elongated diamonds** instead of square dots — the same shape as the green marker on the mod's icon. The diamond faces the player and keeps its on-screen size with distance, and in a stack of several items they no longer touch.

**RU**

- **Экран настроек снова работает как старый.** Панель стоит у левого края, а не по центру, вкладки и кнопки футера идут слева по ширине своих подписей, в строке настройки — только название, а пояснение всплывает подсказкой при наведении на строку. Подсказка рисуется в оформлении мода, а не ванильной плашкой с фиолетовой рамкой.
- **Бинд на экран расположения HUD**: по умолчанию `Alt+Y`. Настройки остались на `Ctrl+Y` — экраны мода на Alt, настройки на Ctrl.
- **Отметки на сундуках стали вытянутыми ромбами** вместо квадратных точек — та же фигура, что зелёный маркер на значке мода. Ромб развёрнут к игроку и держит экранный размер с расстоянием, а в столбике из нескольких предметов ромбы больше не слипаются.

## 1.0.4+26.2

**EN**

- **New mod icon** in the same neutral tone: dark plate, the three cubes and the green marker unchanged.
- **The purple look is gone.** Screens no longer paint their own background: a flat dark dim over the game and neutral dark-grey panels, the same neutral tone Litematica's own screens use — the in-game HUD panel included. The settings screen keeps its tabs, and colour still marks meaning: green for a toggle that is on, blue for the selected tab and progress, red/yellow for shortfall, and the per-item search colours.

**RU**

- **Новая иконка мода** в том же нейтральном тоне: тёмная плашка, три куба и зелёный маркер на месте.
- **Фиолетового оформления больше нет.** Экраны не красят фон в свой цвет: ровное затемнение поверх игры и нейтральные тёмно-серые панели в тон экранам самой Litematica — панель HUD в игре тоже. Разбивка настроек по вкладкам осталась, цвет по-прежнему обозначает смысл: зелёный — включённый тумблер, синий — выбранная вкладка и прогресс, красный/жёлтый — нехватка, плюс цвета предметов в поиске по сундукам.

## 1.0.3+26.2

**EN**

- **Fixed: with the list hidden, storage markers froze.** Counting stopped whenever the HUD was toggled off, so the set of searched items stayed as it was at that moment — you could take exactly what you needed (or nothing at all) and the chest kept its dot until you turned the list back on. Counting now keeps running while a storage search is active, so the markers update with the list hidden too.

**RU**

- **Фикс: при выключенном списке подсветка сундуков замирала.** Пересчёт останавливался вместе со скрытием HUD, поэтому набор искомых предметов оставался таким, каким был на момент выключения: возьми ровно сколько нужно (или не бери вовсе) — точка на сундуке горела до включения списка обратно. Теперь пересчёт продолжается, пока активен поиск по хранилищам, и отметки обновляются даже со скрытым списком.

## 1.0.2+26.2

**EN**

- **The list now reacts to a block the moment it is placed or broken.** Counts used to wait for the next refresh tick (`refreshIntervalTicks`), and the old right-click hook fired *before* the block existed, so a block you had just placed could stay in the list. A mixin on `ClientLevel.setServerVerifiedBlockState` — the same point Litematica uses for its schematic verifier — marks the list dirty on every confirmed block change, yours or anyone's (pistons and water included).

**RU**

- **Список реагирует на блок сразу, как его поставил или сломал.** Раньше цифры ждали очередного тика обновления (`refreshIntervalTicks`), а старый хук правого клика срабатывал *до* появления блока — поэтому только что поставленный блок мог остаться в списке. Миксин на `ClientLevel.setServerVerifiedBlockState` (та же точка, из которой Litematica обновляет свою проверку схемы) помечает список к пересчёту на любое подтверждённое изменение блока: своё, чужое, поршнем, водой.

## 1.0.1+26.2

**EN**

- **Fixed: storage markers went out as soon as you picked up a single block.** "Skip blocks you already carry" dropped an item from the search on any amount in the inventory, so one stone out of the 700 you need turned the chests off. It now compares what you carry against what is still left to place (`available >= missing`), so the markers stay on until you actually have enough. Option renamed to "Skip blocks you have enough of".

**RU**

- **Фикс: отметки на сундуках гасли от одного подобранного блока.** Опция «не искать то, что есть с собой» выкидывала блок из поиска при любом количестве в инвентаре — один камень из нужных 700 выключал подсветку. Теперь сравнивается то, что в инвентаре, с тем, что осталось поставить (`available >= missing`): отметки держатся, пока нужного количества нет. Опция переименована в «не искать то, чего хватает».

## 1.0+26.2

**EN**

- Release version reset to **1.0**.
- Added a mod icon.
- Author is now listed as **Aell_**.
- One universal jar instead of three language builds: the interface follows the game language, and the Mod Menu card (name row + description) is translated into 14 languages — en, ru, uk, be, de, fr, es, pt-BR, it, pl, tr, zh-CN, ja, ko.

**RU**

- Версия релиза сброшена на **1.0**.
- Добавлена иконка мода.
- Автор указан как **Aell_**.
- Вместо трёх языковых сборок — один универсальный jar: интерфейс следует за языком игры, карточка мода в Mod Menu (строка-описание) переведена на 14 языков — en, ru, uk, be, de, fr, es, pt-BR, it, pl, tr, zh-CN, ja, ko.

## 1.3.0+26.2

**EN**

- Added an addon API (`com.aell.layerlist.api`): a `CountScope` can replace "count the current layer" with any set of world boxes, and addons can add their own button to the settings screen. Nothing changes without an addon installed.
- Used by **Litematica Region HUD**, which counts materials for one zone of a placed schematic at a time.

**RU**

- Появился API для аддонов (`com.aell.layerlist.api`): `CountScope` подменяет «считать текущий слой» на любой набор боксов в мире, а аддон может добавить свою кнопку в экран настроек. Без аддонов ничего не меняется.
- Используется аддоном **Litematica Region HUD**, который считает материалы по одной зоне поставленной схемы.

## 1.2.0+26.2

Everything that changed since 1.0.0 (1.1.0 was an internal build and was never published).

**EN**

*New*

- **Move the HUD wherever you want.** Settings now have a **“Move HUD...”** button at the top. It opens a screen with the panel drawn as it looks in game — grab it with the mouse and drop it anywhere. It snaps to the screen edges and to the center so it sits straight. Dragging it also turns the custom position on, and the **“Back to Litematica's spot”** button hands the placement back to Litematica's Info HUD alignment. The position survives resolution and GUI-scale changes: the panel is kept inside the screen.
- **Flip pages with a container open.** New option **“Scroll pages in containers”** (on by default): your scroll keys also work while a chest, barrel or shulker GUI is open, and the panel is shown in those screens so you can see what you are flipping through. No extra keybind — the same keys. Outside containers (chat, anvil name field, other screens) the keys are left alone.

*Fixed*

- **The HUD scale slider.** It had no range, so it stretched over the entire range of a double and printed a screen full of zeros; nudging it blew the scale up to an absurd number. It is now **0.25 … 3.0 with a 0.25 step**, and a broken value saved by the old slider is repaired on load.
- **The page hint shows your real keys.** The footer used to say “PgUp/PgDn” no matter what you had bound. It now reads the actual keybinds (`Ctrl + Up`, `Num5`, `Mouse4`, …), and shows nothing extra if you cleared both.
- **The settings screen title** showed the raw `layerlist` key instead of the mod name.

*Storage markers*

- **Dots sit in the middle of the container and stand still.** In 1.0.0 they floated above the lid and pulsed. Now the dot is inside the chest, static, at the size you set. Several found block types in one container = a tight column around its center. The column moves above the lid only when you stand higher than the container, where the lid itself would hide it. (The dot is inside the block, so it relies on **“See through blocks”**, which is on by default.)
- **Item names can no longer overlap.** Instead of one merged line (“Stone, Dirt”, “Stone +2”), every found block gets **its own line in its own color** — the same color as its dot and as its stripe in the HUD — stacked above the container. More than five blocks in one chest end with a “+N” line. Labels of neighbouring containers (a chest wall) push each other up instead of printing on top of each other, and a lifted stack gets a thin leader line down to its dots so you can tell which chest it belongs to. The layout is derived from block positions, so it is identical every frame. Label range is now 32 blocks (was 48).

Your existing `config/layerlist.json` is picked up as is. New options default to: scrolling in containers **on**, custom HUD position **off**.

**RU**

Всё, что изменилось с 1.0.0 (1.1.0 был промежуточной сборкой и не публиковался).

*Новое*

- **Панель можно поставить куда угодно.** В настройках сверху появилась кнопка **«Расположение HUD...»**. Она открывает экран, где панель нарисована ровно так, как выглядит в игре: берёшь её мышью и кладёшь в любое место. Панель прилипает к краям экрана и к центру, чтобы села ровно. Перетаскивание само включает своё расположение, а кнопка **«Вернуть к углу Litematica»** отдаёт расстановку обратно настройкам Info HUD Litematica. Позиция не теряется при смене разрешения и масштаба интерфейса — панель удерживается в пределах экрана.
- **Листание страниц с открытым сундуком.** Новая опция **«Листать в контейнерах»** (включена): клавиши листания работают и когда открыт сундук, бочка или шалкер, и панель в этих экранах показывается — видно, что листаешь. Отдельный бинд не нужен, те же клавиши. Вне контейнеров (чат, ввод названия в наковальне, прочие экраны) клавиши не перехватываются.

*Починено*

- **Ползунок масштаба HUD.** У настройки не было границ, поэтому ползунок растягивался на весь диапазон double и показывал экран нулей, а любое движение задирало масштаб в астрономическое число. Теперь **0.25 … 3.0 с шагом 0.25**, а испорченное старым ползунком значение в конфиге лечится при загрузке.
- **Подсказка страниц показывает настоящие клавиши.** В футере всегда было написано «PgUp/PgDn», что бы ты ни забиндил. Теперь подсказка читает текущие привязки (`Ctrl + Up`, `Num5`, `Mouse4`, …), а если снять обе — лишнего текста нет.
- **Заголовок экрана настроек** показывал сырой ключ `layerlist` вместо названия мода.

*Отметки на хранилищах*

- **Точки — в центре контейнера и не шевелятся.** В 1.0.0 они висели над крышкой и пульсировали. Теперь точка внутри сундука, статичная, того размера, что выставлен в настройках. Несколько найденных видов блоков в одном контейнере = плотный столбик у его центра. Наверх, над крышкой, столбик уходит только когда стоишь выше контейнера — оттуда центр закрывала бы сама крышка. (Точка внутри блока, поэтому она опирается на опцию **«Видно через блоки»**, включённую по умолчанию.)
- **Названия предметов больше не наслаиваются.** Вместо одной склеенной строки («Stone, Dirt», «Stone +2») у каждого найденного блока **своя строка своим цветом** — тем же, что у его точки и у полоски в HUD, — столбиком над контейнером. Если блоков больше пяти, последняя строка — «+N». Подписи соседних контейнеров (стенка сундуков) расталкиваются по высоте вместо того, чтобы печататься друг на друге, а к поднятой стопке идёт тонкая линия-поводок вниз к её точкам — видно, чей это ярлык. Раскладка считается от координат блоков, поэтому в каждом кадре одинаковая. Радиус подписей — 32 блока (было 48).

Существующий `config/layerlist.json` подхватывается как есть. Новые опции по умолчанию: листание в контейнерах **вкл**, своё расположение HUD **выкл**.

## 1.0.0+26.2

**EN**

Initial release for Minecraft 26.2 (Fabric).

Requires Litematica and MaLiLib (built against 0.28.4 and 0.29.3) plus Fabric API. Client-side only.

Three files — install only one: `-auto` follows your game language, `-en` is always English, `-ru` is always Russian.

**RU**

Первый релиз для Minecraft 26.2 (Fabric).

Нужны Litematica и MaLiLib (собрано под 0.28.4 и 0.29.3) и Fabric API. Только клиентская часть.

Три файла — ставить нужно один: `-auto` следует за языком игры, `-en` всегда английский, `-ru` всегда русский.
