# Litematica Material HUD & Chest Finder — changelog

English release notes as published on [Modrinth](https://modrinth.com/mod/material-hud/changelog), newest first.
The original Russian notes are in [CHANGELOG.ru.md](CHANGELOG.ru.md).

## 1.0.54 — 2026-12-30

Minecraft 26.4.1, 26.4

**Holograms are back with Litematica 0.30.3.** If your schematic was loaded and your material list was there, but nothing showed up in your world, this update fixes it.

#### Fixed

- fix — with Litematica 0.30.3 schematic holograms did not render at all, and your log kept filling with `Mixin apply for mod layerlist failed`. Material HUD now works with Litematica 0.30.0 through 0.30.3.

**Good to know.** Only Minecraft 26.4 and 26.4.1 were affected, so other game versions stay on 1.0.53.

#### 📦 You need

Minecraft 26.4 / 26.4.1 · Fabric Loader 0.20.1+ · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.53 — 2026-12-28

Minecraft 26.4.1, 26.4, 26.3, 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

**The game no longer freezes for a moment while you build from a big schematic.** If it felt like your mouse lagged every couple of seconds while building, this was it.

#### Fixed

- fix — with a layer range and "Support from the next layer" on, the mod went through every visible layer in a single frame after you placed blocks. On a test schematic with 118 visible layers the game froze for up to 71 ms about every two seconds; now this takes 1–2 ms. The holograms are the same.
- fix — the material list counted the whole schematic from scratch after any block change in the loaded world, even far from the build. Now only the chunks where something changed are recounted.
- fix — in a Party with "Hide blocks without support" on, a support block from the next layer could be missing from everyone's list: it belonged to one member but was needed by another member's block. It is now in the list of the member it belongs to. All Party members should update together.

**Good to know.** On very large schematics, supports from the next layer appear nearest first after you switch layers, not all at once.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.52 — 2026-12-25

Minecraft 26.4.1, 26.4, 26.3, 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

The whole mod went through a full code review.

#### New
- **"Ice instead of water"** ("Easy Place" tab, "State by interaction" section, under "Waterlog", the row has a dashed frame; off by default). Where the schematic wants water or a waterlogged block, the mod places regular ice from your inventory, breaks it so that it turns into water, and then puts the block into that water. No buckets needed. It works in survival; plain water, bubble columns and kelp are filled too, but only once the walls and the floor around them are built, so the water does not spread. The ice is broken with a hotbar tool without Silk Touch (Silk Touch would just drop the ice). There must be a block or water under the cell: otherwise ice leaves no water, and the mod waits or, if you carry a water bucket, does it the old way. The option does nothing in the Nether and in creative mode.
- **"Build holograms in the background" for big schematics** ("Ghost Alpha" tab, "Big schematics" section; off by default for now). Litematica builds ghost blocks on the same thread that draws the frame: load a big schematic, change the layer or place a block, and the game freezes until every cell has been walked through. With the option on, building runs on free CPU cores and the frame does not wait. The picture is the same: nothing is cut, and the old ghost blocks stay visible until the new ones are ready.
- **"Faster frames with big schematics"** (same place; on by default). Every frame Litematica also draws the schematic columns that are not on screen, with their chests and signs, and draws the overlay in a separate pass for each column. The mod skips the extra work and draws the overlay in one pass. The picture is the same.
- **What the two hologram options give.** One PC (1920×1080, Minecraft 26.3), a big schematic, no shaders: 47–94 FPS with 1.0.51, 236–384 FPS with both options on. The longest freeze while the whole hologram is rebuilt: 1.1–1.4 s before, 10 ms now. With Complementary shaders the FPS gain is small (30–47 → 36–49), but the freezes are gone there too.
- **"No air placement"** ("Easy Place" tab, "Server and anticheat" section; off by default). A block is placed only when another block already stands next to the cell: the mod clicks that block's face, the way you build by hand. A cell with no neighbours waits.
- **Highlight for shulkers holding needed items.** A shulker box or bundle that holds something still missing for the schematic or the layer gets a gold frame, and the tooltip says what is needed inside. The setting is "Highlight" → "Inside a container" (on by default).
- **"Show only what to remove"** — an option of "Do not dig the wrong thing" ("Easy Place" tab): the hologram is not drawn, only what has to be removed is highlighted.

#### Fixed

- fix — thousands of chests, signs and banners in a schematic no longer slow down every frame: recent Litematica builds copied the whole list again for each block added to it.
- fix — a wall of hundreds of item frames or armor stands in a schematic is no longer searched through in full for every chunk in every frame.

- fix — in the "Materials" tab the list no longer scrolls back to the selected row by itself.
- fix — on a server, minecarts, armor stands and item frames of a new build show up in the HUD and the table again. Right after the update the ones you placed earlier count as missing until you come near them once.
- fix — in Creative the built-in Easy Place no longer places the wrong item.
- fix — with an old Easy Place Fix+ (before 1.0.23) the mod says once that it needs an update.

**Easy Place** (same as in Easy Place Fix+)

- fix — with Easy Place mode on, a plain right click far from the schematic did not place blocks, open doors or let you eat a carrot: the mod took such clicks for its own and cancelled them. It leaves them alone now.
- fix — for a second after building, clicking a door, lever or repeater with a block in hand placed the block instead of using them.
- fix — tripwire hooks, vines hanging below a wall, big dripleaf on a stem and attached pumpkin and melon stems were never placed.
- fix — kelp, vines and glow berries several blocks long: looking at the top of the kelp from above or at the tip of a vine from below, Easy Place placed nothing. Now it starts from the end that has something to hold on to.
- fix — stairs, a furnace, a chest or a repeater placed right after a piston, observer or dispenser came out turned the way that piston was, and the other way round. Same with "Aim one tick ahead".
- fix — with the Easy Place protocol set to "None", a top slab above a floor was placed as a bottom one, and a bottom slab under a ceiling as a top one.
- fix — with "No air placement" scaffolding could not go above the first block or sideways as a bridge.
- fix — with "Never turn the player" vines, glow lichen and sculk veins went on the wrong face, and a fence gate opened backwards. The mod skips those now.
- fix — "Give up on cells the server refuses" did not work for plain blocks (stone, planks, concrete) and for finishing: the mod said "skipping" and kept clicking.
- fix — finishing (light, open, strip, waterlog) never worked under water.
- fix — with a shield in the other hand logs were not stripped, copper not scraped, soil not tilled and paths not made.
- fix — creative mode: an item the mod took from the backpack was only seen by you, while the server placed whatever had been in that slot. And the other way round: a tool "from nothing" and shelf items overwrote things in your hotbar. The mod now uses an empty slot or moves the item to the backpack first.
- fix — Easy Place could put your filled shulker box into the build instead of an empty one.
- fix — "Replace soil" together with "Dirt instead of grass" kept digging up and placing the same dirt; and with no soil block to place it left a hole.
- fix — "Pick the tool for digging" ignored Efficiency and swapped an enchanted pickaxe for a plain one; right after placing it could leave you with an empty slot; the server took the first hit for a hit with the old tool, and leaves came back.
- fix — when lighting a fire from the schematic the mod could use flint and steel on TNT.
- fix — any map, potion or enchanted book went into an item frame, not the one from the schematic. With a high ping the item in the frame kept rotating.
- fix — draining a block under water scooped the water next to it and used up all buckets; waterlogging a double slab or a block in the Nether wasted them.
- fix — the empty side of a sign standing where the schematic has a sign could not be written by hand.
- fix — an armor stand that hangs in the air in the schematic made the mod drop stands on the floor one after another. It now says that an item cannot place such a stand.
- fix — when one item was missing for a powered shelf, the mod still took your hotbar apart.
- fix — "Block placing off the schematic" let through snow placed by hand from the side.
- fix — "Hide blocks without support" did not hide mushrooms and crops without farmland and hanging signs without a wall; "Support from the next layer" offered sand that fell at once.
- fix — with "Treat the server as vanilla" clicks on petals, leaf litter and vines still went out with a point outside the block, which is how anticheats recognise Easy Place.
- fix — the mod kept a world in memory after you left it.
- "Aim one tick ahead" is in the settings now ("Server and anticheat"): before, it could only be switched on in the file.

**Counting, verification and HUD**

- fix — the pinned list no longer disappears when you change dimension during a recount.
- fix — two armor stands or minecarts right next to each other in the schematic no longer both count after placing one.
- fix — spread water and lava that match the schematic no longer count as missing, so a fountain reaches 100%.
- fix — a block whose cell holds grass or a fern counts as missing again.
- fix — a damaged verification cache file no longer stops the cache from being saved forever.
- fix — block verification no longer goes blind after a few big layers while you page through layers, and it reaches the far layers of huge schematics.
- fix — with more errors than the marker limit, the nearest cells get the markers, not random ones.
- fix — the verification summary says so when part of the area is not loaded and was not checked.
- fix — the letter U in the recipe book and creative search no longer starts a chest search.
- fix — on the HUD position screen the panel no longer leaves the screen after the window shrinks or the GUI scale grows.
- fix — after leaving a server the mod no longer keeps the whole old world in memory.
- fix — "Reset all" also resets the settings shared with Easy Place Fix+ and the hologram transparency; hotkeys set before the second mod was installed are no longer lost.

**Schematics screen**

- fix — double-click works at last: on a file it places the schematic, on a placement it opens "Move", on a group header it folds the group, in a text field it selects everything.
- fix — with the "Materials" tab open on a placed schematic, the world recount runs once per tick, not every frame: the screen no longer lags on big schematics.
- fix — when the whole build is above "Count up to Y", the "Materials" table is empty and says why, instead of showing the whole schematic as missing.
- fix — while a new schematic is loading, the "Party" button no longer opens the Party of the previous one.
- fix — with a schematic placed twice at different heights, "Disable on the current layer" uses the selected copy, not the first one found.
- fix — the "Changed" filter no longer hides while it is on in a narrow window: it can always be switched off.
- fix — in the "Split into zones" fields, digits, Enter and Delete no longer go to the file list (Enter placed the schematic, Delete asked to remove the file).
- fix — with a drop-down open in the settings window, Enter no longer places the schematic under it and the wheel no longer scrolls the list below.
- fix — the row selected in the server list (Syncmatica) is kept after "Download", "Load" and "Unload".
- fix — an emoji in a name field is erased as a whole; before, half of it crashed the game on Linux and macOS when renaming a file.
- fix — tooltips of rows hidden under the table header no longer pop up, and the scroll thumb keeps up with the cursor.

**Chests and item transfer**

- fix — broken or moved chests and shulker boxes leave the stock as soon as you are near their place.
- fix — after looking up a recipe on top of a chest, items taken and put back are recorded again.
- fix — two singleplayer worlds with the same name no longer share one stock.
- fix — "Find in chests" no longer reports finds that are not there while all chests are highlighted, and "Clear search" switches that highlight off too.
- fix — a shelf is no longer marked as a chest, and a selected chest that became a double one stays in the count.
- fix — the transfer button on a furnace no longer leaves stone on the cursor or puts extra items back to smelt: the finished stack is taken as a whole.
- fix — the transfer button on a loom no longer crafts the whole stack of banners, and an invisible banner card in a narrow window no longer catches clicks.

**Party and holograms**

- fix — in Party, waterlogged blocks, potted flowers and cauldrons are split the same way for everyone and no cell is left without an owner (all members should update).
- fix — in Party you no longer see the upper halves of other members' doors and plants or the heads of their beds, and verification no longer calls them missing.
- fix — after rejoining, Party remembers the far chunks it has already checked; after "Reload" on a schematic the split by cells keeps working.
- fix — a new Party name can be accepted from a repeated invitation; a Party without members can no longer be sent as a broken invitation.
- fix — with two schematics in different Parties, the HUD no longer says "shared list" while it shows shares only.
- fix — "Only blocks from the inventory" with verification on no longer leaves ghosts of blocks you do not have.
- fix — "Inner sides" switched on by that mode goes off together with it, even after a restart.
- fix — support frames no longer hang in the world when Litematica holograms are off and no longer appear on a teammate's cell; "Support from the neighbouring layer" is lighter.
- fix — the ghost of enchanted trimmed armor and of a patterned shield is no longer flooded with purple glint.
- fix — with overlay outlines off, redstone, rails and string no longer lose their error highlight.
- fix — the sub-region button in the Litematica editor opens the sub-region editor again, not the tab of this mod.

**"Move" and the 3D preview**

- fix — after moving a schematic with the Litematica tool, rotating and mirroring no longer bring it back to the old place, and the move itself can be undone.
- fix — in "Look at the world", moving with the wheel or "+/−" is no longer rolled back when a coordinate field was selected; the height no longer jumps back after "Done" or Enter.
- fix — "Undo" after deleting a schematic with its placements brings their groups back too, and pasting a position with Ctrl+V is undone with one press.
- fix — the preview no longer shows what is built beyond the render distance as missing and no longer lowers the progress.
- fix — progress is right when a region of the placement is moved, rotated or switched off; chests, shulker boxes, banners and heads that are not placed no longer look built.
- fix — with "Cut" on, a click in the preview picks the visible block, not the hidden one above the cut.
- fix — other glass, water, chests, shulker boxes and banners are visible behind glass in the preview again, from any angle.
- fix — on wide screens the Voxy view in the "Selection" tab is no longer stretched, and the note about the simplified view matches the chosen quality.

**Selection and schematic files**

- fix — after saving a schematic under the same name, "Place", "Materials" and the export use the new build, not the old one.
- fix — "Area analysis" warns when part of the selection is not loaded and its blocks are not counted; the 3D model of a zone fills in as chunks load.
- fix — schematic search finds files when the schematics folder is a link to another folder.
- fix — when paging through big schematics, the preview of the selected one no longer waits for all the ones you passed.
- fix — the 2D selection map takes new colors after a resource pack change, and the thumbnail of a .schematic file appears right after opening it.
- fix — the rename window warns that placements in other dimensions, worlds and servers keep the old name and will not load; a renamed placement shows its new name at once.
- fix — when saving with a replacement, the name inside the schematic stays exactly as you typed it.

**Materials, replacements and export**

- fix — "Count up to Y" counts materials of a schematic that is not placed correctly even if the area was selected from top to bottom.
- fix — disabling a replaced block no longer erases the replacement: "Enable" brings back the block you chose.
- fix — after replacing torches, signs, banners or heads the row shows one name and one "Restore" item, which restores both the standing and the wall ones.
- fix — the menu and the replacement window say honestly that replacing or disabling affects all variants of the item, and disabling water warns that water cauldrons go with it.
- fix — "Reset" after disabling only armor stands or frames no longer says "blocks restored: 0".
- fix — after sorting the gathering table in Excel or Google Sheets the number of shulker boxes is right.
- fix — Chinese, Japanese and Korean names in exported pictures no longer turn into empty boxes.
- fix — mushroom stems no longer add to logs in "Bulk materials".
- fix — "Bulk materials" treats sulfur and magma blocks as mined instead of asking for sulfur spikes and magma cream.

**Settings window**

- fix — "Reset all" no longer fires on a double click: the confirmation is accepted 0.4 seconds later at the earliest.
- fix — clicking another row while assigning a key no longer erases the previous key.
- fix — a click on a field with a fractional number no longer sets the maximum; a minus can be typed again where negative numbers are allowed.
- fix — "Back" returns to Mod Menu if the settings were opened from there; the tab reset button no longer works blindly during a search.
- fix — with Zone Focus installed, Easy Place's own aiming did not know about zones: it could place a block, an item frame, an armor stand or ice from a hidden zone you cannot see. A hidden zone is now hidden from it as well.
- fix — item frames, paintings and armor stands from a hidden Zone Focus zone kept their blue outline although the hologram itself was hidden.

**Good to know.** If you use Easy Place Fix+, update it to 1.0.24 as well: it drives placement then. In a Party all members should update.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.51-beta.1 — 2026-12-20

Minecraft 26.3

**Beta** — a test build of one new option.

#### New
- **"No air placement" for Easy Place** (Easy Place tab → "Server and anticheat", off by default). Stock Easy Place clicks the empty cell itself, so a block can go in where nothing stands next to it — a player without mods cannot do that, and it is why some servers ban Easy Place. With the option on, the mod places a block only against a block already next to the cell, clicking its face the way you build by hand. A cell with nothing next to it waits, and "Nothing to place against — air placement is off" shows above the hotbar. Slabs, stairs, logs, trapdoors, torches and buttons still come out the right way when a suitable neighbour is there.

**Good to know.** If you use Easy Place Fix+, update it to 1.0.24-beta.1: it drives placement then, and the option works only with that version.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.51 — 2026-12-22

Minecraft 26.4.1, 26.4, 26.3, 26.2, 1.21.11

#### Fixed
- fix — **The numbers in the HUD no longer depend on how Litematica matches items.** The mod now counts what you carry itself: enough — green, some — yellow, none — red. On Minecraft 26.4 a Litematica update broke these numbers, and they stayed red even when you had enough. Litematica for 26.2 does not have that problem, so nothing looks different for now; if the same change comes to 26.2, the numbers stay right.

**Good to know.** This is the only change in 26.2. "No air placement", also new in 1.0.51, is for 26.3 only.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.50 — 2026-12-12

Minecraft 26.4, 26.3, 26.2

This release brings one fix to 26.2. The other changes of 1.0.49 are for 26.3 and 26.4 only.

#### Fixed
- fix — **With Iris shaders on, the schematic preview did not build.** Instead of the model the preview showed "Could not build the model: Maximum capacity of ByteBufferBuilder exceeded" — in the library, in the "Selection" tab and in other previews. While Iris draws the world with a shader pack, it changes the vertex format for everything that builds block vertices, and the preview no longer fit its buffer. The mod now lays out the preview vertices itself, so Iris leaves them alone.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.49 — 2026-12-07

Minecraft 26.4, 26.3

The current Material HUD, now for Minecraft 26.4. Everything from 1.0.49 for 26.3 works the same way.

#### New for 26.4
- **The new 26.4 blocks are in the material list, in the HUD and in Easy Place:** snow bricks and packed ice bricks (with stairs, slabs and walls), calcite stairs, slab, wall and pillar, polished calcite and polished calcite bricks (with stairs, slabs and walls), chiseled packed ice, chiseled soulshale, brittle ice, icicles and ice crystals.
- **Jukebox.** In 26.4 it has a new state which the game turns on by itself when a storage block stands above the jukebox. Easy Place places the jukebox as before and does not try to pick that state by aiming.
- **Mushrooms.** In 26.4 a mushroom can be placed at any light level — Easy Place places them in the light too, as the game does.
- **Keys in the inventory and in the mod's windows.** In 26.4 the game hides the mouse cursor when you press Tab, Enter, Space or an arrow key in a menu. In the mod's windows the cursor stays where it is, and the "Banner recipe on hover" card still pages with the arrow keys and the mouse wheel.

**Good to know.** Zone Focus and Easy Place Fix+ need their own 26.4 builds (0.1.3 and 1.0.23 for 26.4). Syncmatica, Voxy and Chest Tracker are not out for 26.4 yet, so this build was not tested with them.

#### 📦 You need

Minecraft 26.4 · Fabric Loader 0.20.1+ · Fabric API · malilib 0.31.0 · Litematica 0.30.0 · Java 25

## 1.0.48 — 2026-12-05

Minecraft 26.3, 26.2, 1.21.11

Everything from 1.0.45–1.0.48, until now only for Minecraft 26.3, comes to 26.2 and 1.21.11 with this release.

#### Fixed & changed
- fix — **Chest search highlighted chests with the wrong banner.** The schematic needs a black banner with a pattern, but chests with plain black banners and with black banners of another pattern were marked too: the search compared the item type only. It now compares the pattern as well — only a chest holding exactly that banner is highlighted. The same goes for decorated pots with sherds, player heads and Light blocks, for slots of an open chest, the ender chest and item frames.
- Rotation is picked only for decorated pots with sherds. A pot without sherds (or with the same sherd on all four sides) is placed as is and counts as built at any rotation — in the list, in the Ctrl+B check and in Litematica's overlay. The pot's contents are ignored.

#### Party
- fix — **Blocks were left over, or a shortage remained, after building together.** Every cell of the schematic now belongs to one Party member: in each layer the cells are split by shares, interleaved, the same on every client. "Missing" in the HUD and in Materials counts only your cells, so in any layer and at any stage of the build the shares add up to exactly what is missing. Others' building doesn't change your share.
- A Party member sees only their own part in the world: holograms of other members' cells are hidden, and the crosshair and Easy Place pass through them. Place everything you see and the HUD reads zero. The share picked in the Party window decides which cells are shown; "Full list" shows the whole schematic. Armor stands and item frames from the schematic are split the same way.
- Block verification (Ctrl+B) in a Party marks "missing", "wrong block" and "wrong state" only in your own cells. "Extra" blocks are still shown to everyone.
- The Party works together with the other modes: "Only blocks from inventory", "Hide blocks without support", Litematica layers and Zone Focus zones.
- fix — **A Party member's client didn't find the schematic even though the file was the same.** The Party compared lists with the host's personal replacements and disables applied. It now splits the schematic as it is in the file. For a Party created before this fix, the host presses "Use the new list" in the Party window once and shares the invite again.
- fix — **A Party that was accepted but never found its schematic couldn't be left.** The Party window for such a schematic now also has "Leave the Party".
- While a Party is on, its "Party #N" button sits in the Material HUD header — on every Schematics tab and in Settings. The Party button in the Materials tab is always violet: a dim outline without a Party, a bright pulsing dashed outline with one. "Leave" and "Disband" have a red dashed outline.

**Good to know.** If you use Easy Place Fix+, update it to 1.0.23 as well: while it is installed, Easy Place is run by that mod. In a Party every member should be on the same version of the mod — cells are split differently now. The two plain-pot fixes from the 26.3 notes are not needed here: before 26.3 the game stores a pot without sherds in one way only.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.47 — 2026-12-05

Minecraft 26.3

#### Fixed & changed
- fix — **In a Party, a shortage remained after building even though the player had placed their part.** Schematic cells were already assigned to members, but the hologram showed every cell: a block placed into a partner's cell reduced the partner's list while your own cells stayed empty. Now a Party member sees only their own part in the world: holograms of other members' cells are hidden, and the crosshair and Easy Place pass through them. Place everything you see and the HUD reads zero. The share picked in the Party window decides which cells are shown; "Whole list" shows the whole schematic.
- Block verification (Ctrl+B) in a Party marks "missing", "wrong block" and "wrong state" only in your own cells. "Extra" blocks are still shown to everyone.
- The Party works together with the other modes: "Only blocks from inventory", "Hide unsupported blocks", Litematica layers and Zone Focus zones. Inside a zone the HUD and the holograms show your part of that zone, and Zone Focus auto-advance fires when your part is done.
- Armor stands, item frames and cushions from the schematic are split the same way: other members' ones are neither shown nor placed.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.46 — 2026-12-04

Minecraft 26.3

#### Fixed & changed
- fix — **In single-layer mode, blocks were left over after building together.** The Party share was counted for the whole schematic, while the HUD in layer mode showed only the current layer: each player took more of the layer than was theirs, and together they didn't place everything — some blocks belonged to no one. Now every cell of the schematic belongs to one member: in each layer the cells are split by shares, interleaved, the same on every client. "Missing" in the HUD and in Materials counts only your cells, so in any layer and at any stage of the build the shares add up to exactly what is missing. Others' building doesn't change your share. Tracking "placed by me" is no longer needed and is gone.
- While a Party is on, its "Party #N" button sits in the Material HUD header — on every Schematics tab and in Settings; it opens that Party's Materials.
- The Party button in the Materials tab is now always violet: a dim outline without a Party, a bright pulsing dashed outline with one.
- "Leave" and "Disband" in the Party window have a red dashed outline.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.45 — 2026-12-04

Minecraft 26.3

#### Fixed & changed
- fix — **A Party share kept shrinking while others built.** The Party halved whatever was still missing in the world and recounted after every block. If the partner stepped away, the builder got half of the rest again after every trip and fetched materials several times instead of once. The share is now fixed for the whole schematic: "missing" in the HUD and in Materials is your share minus what you placed yourself (the mod remembers your own placements, Easy Place included), but never more than is missing in the world. Others' building no longer reduces your share. To cover a partner who left, pick their share or "Whole list" in the Party window.
- fix — **A Party that was accepted but never found its schematic couldn't be left.** The Party window for such a schematic only offered to bind it. It now also has "Leave the Party".
- While a Party is on, the Party button in the Materials tab has its own violet color and a running, pulsing dashed outline; "Disband" and "Leave" in the Party window use the same color.
- fix — **A Party member's client didn't find the schematic even though the file was the same.** When the host had something disabled or replaced in the schematic (say, soul sand disabled), the Party compared lists with those edits applied, while the member's list was complete. The member saw "none of the loaded schematics is the host's one" and got no share. The Party now splits the schematic as it is in the file: block, layer and entity replacements or disables are personal and no longer affect the split. For a Party created before this fix, the host presses "Use the new list" in the Party window once and shares the invite again.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.44 — 2026-12-02

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **Game crash with the new Litematica (0.28.9).** The new Litematica stores the schematic outline width differently, and the mod crashed on the first frame of the world whenever a missing schematic entity (armor stand, item frame) was nearby. The width is now read in a way that works with both old and new Litematica versions.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.43 — 2026-12-01

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **Barrels that open as a 54-slot window were not remembered.** Some servers make barrels as big as a double chest (54 slots). The mod expected the vanilla 27 slots, skipped such a window, and the barrel never got into "In chests", "Count storage" or the storage search — only barrels with item frames on them were found, through the frames. A barrel or a single chest is now remembered with both a 27-slot and a 6-row (54-slot) window, counting every slot of the window that actually opened. Other windows that open after a click on a chest, like plugin menus, are still ignored.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.42 — 2026-11-27

Minecraft 26.3, 26.2, 1.21.11

#### Added
- **"Wrong block" toggle in the Materials tab.** The "Count 'Wrong block'" setting from 1.0.41 can now be switched right in the toolbar of the Materials tab, next to "Only missing" — no need to open the HUD settings. It is the same setting, so the HUD panel and the list export follow it too. The toggle is shown when the list is checked against the world: for a schematic placed in the world and for the "HUD list". When the toolbar is tight it has no label — a switch with an orange mark (the "Wrong block" colour of the block check), and the name is in the tooltip. With "Only empty spots" off in the HUD settings the toggle is greyed out: everything placed wrong is counted already.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.41 — 2026-11-27

Minecraft 26.3, 26.2, 1.21.11

The fix from 1.0.40, until now only for Minecraft 26.3, comes to 26.2 and 1.21.11 with this release.

#### Added
- **"Count 'Wrong block'".** A new toggle in the HUD tab, right under "Only empty spots". With it on, the material list counts a block as needed not only where the world is empty ("Missing" in the block check) but also where a block of another type stands ("Wrong block"): you will have to break it and place the right one anyway. It applies to the HUD panel, the Materials tab and the list export at once. A wrong state — rotation, half, on/off — is still not counted: the block is the same, no new one is needed. A banner, pot or head with a different pattern counts as a wrong block. Off by default — without it everything is counted exactly as before. With "Only empty spots" off the toggle is inactive: everything placed wrong is counted already. For far chunks last checked by an older version of the mod, the toggle starts to apply once you are near them again.
- **Far-origin note** ("far: N blocks") next to "Origin point" in the Selection tab, and **"Save a fixed copy"** in the Library for schematics you already saved: same blocks, entities and chest contents, but the origin sits at the corner of the schematic.

#### Fixed
- fix — **A schematic saved from the Selection tab did not show up for players without Material HUD** when "Own origin" was left far away from an earlier build: its blocks ended up hundreds of blocks from the origin, and Litematica placed the schematic out of sight. The "Save schematic" window now notices a far origin (more than 64 blocks from the selection), warns about it and by default moves it back to the selection.
- fix — **The origin's "Move in world" button switched your own origin on by itself.** It is now available only with "Own origin" on.

Details: 1.0.40 in the [changelog](https://modrinth.com/mod/material-hud/changelog).

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.40 — 2026-11-27

Minecraft 26.3

#### Fixed
- fix — **A schematic saved from the Selection tab did not show up for players without Material HUD.** If "Own origin" was on in the selection and the origin was left over from an earlier build somewhere else, the schematic was saved relative to it: its blocks ended up hundreds or thousands of blocks away from the origin. Litematica puts a schematic's origin at the player, so for anyone loading such a file without Material HUD the schematic appeared far away — out of sight. Our "Place" and "To me" position a schematic by its blocks, so for the author everything looked fine. The "Save schematic" window now notices a far origin (more than 64 blocks from the selection), warns about it and by default moves it back to the selection. Switch the toggle off if the origin is far away on purpose. An origin next to the selection and a selection without an own origin are saved as before.
- fix — **The origin's "Move in world" button switched your own origin on by itself.** In the Selection tab that button worked even with "Own origin" off: after it, the very next click with the Litematica tool put an own origin at the clicked spot instead of setting a corner. The button is now available only with "Own origin" on.

#### Added
- **Far-origin note.** In the Selection tab and on the "Look at the world" card, "far: N blocks" appears next to "Origin point" when your own origin is more than 64 blocks away from the selection.
- **Repair for schematics you already saved.** In the Library, the card of a schematic with a far origin shows a warning and a "Save a fixed copy" button. A file marked "(fixed)" appears next to it: same blocks, entities and chest contents, but the origin sits at the corner of the schematic — in Litematica such a copy shows up at the player. The original file and its placements stay as they are. Send the copy to other players.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.39 — 2026-11-25

Minecraft 26.3, 26.2, 1.21.11

Everything from 1.0.35–1.0.38, until now only for Minecraft 26.3, comes to 26.2 and 1.21.11 with this release.

#### New
- **Party: building as a team.** The Materials tab of a schematic has a **Party** button: the material list is split into shares between players, in whole stacks, so nobody takes someone else's blocks. Send the invitation with "Share to chat" or "Copy invitation" — players with Material HUD join with one click and see their share in the table, the HUD list and the export. No server side needed; everyone needs the same schematic file.
- **Banner recipes.** Hover a banner with a pattern — in the Materials tab, or with Shift held in the inventory and containers — and a recipe card opens: "What you need" and one page per pattern in loom order. Click a pattern or an item to see how to get it.
- **Pin a banner recipe at the loom.** Right-click a banner row in the Materials tab → "Pin recipe at the loom": the card stands next to the loom window, opens the next step when you put the banner in and marks the finished ones.
- **"Only missing" without a placement — by inventory.** For a schematic that isn't placed, the toggle works like "Hide available" in Litematica and hides what you already carry, shulker boxes and bundles included. Chests aren't subtracted — "Count storage" does that.
- **Storage numbers update by themselves.** "In inventory", "In chests" and "Missing" change as soon as you take or put away items or open a chest.
- **Export: "Count storage" and "Count up to Y".** The export window can export what is missing minus your inventory and known chests, and count only what is at or below a set height.

#### Fixed
- fix — "Hide portals" now applies to the block check (Ctrl+B) too: no boxes on portals and End portal frames, and the counters skip them.
- fix — the Materials tab showed the materials of a disabled schematic; now it shows the enabled one.
- fix — "Support from adjacent layer" listed blocks whose support could not be placed itself (hanging sign columns, vine chains) and offered falling blocks with nothing under them as a support.

Details of each step: 1.0.35–1.0.38 in the [changelog](https://modrinth.com/mod/material-hud/changelog).

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.38 — 2026-11-25

Minecraft 26.3

#### New
- **"Only missing" without a placement — by inventory.** For a schematic that isn't placed in the world, the "Only missing" toggle in the Materials tab now works like "Hide available" in Litematica: it hides what you already carry. "Total" and "Breakdown" show how much is still to gather. Items in shulker boxes and bundles in your inventory count too. Chests aren't subtracted — "Count storage" does that. Once the schematic is placed, it is compared with the build site again.

- **Storage numbers update by themselves.** The "In inventory", "In chests" and "Missing" columns change as soon as you take or put away items or open a chest — no need to press "Refresh".
- **Banner recipe in the Materials tab.** Hover a banner with a pattern in the material list — its icon or name — and the recipe card opens next to it: "What you need" and one page per pattern. Move the cursor onto the card: the mouse wheel and the ← → keys flip the pages, a click on a pattern or an item shows how to get it.

- **Pin a banner recipe at the loom.** Right-click a banner row in the Materials tab → "Pin recipe at the loom". The card then stands next to the loom window without hovering, opens the next step when you put the banner in and marks the finished ones. One banner at a time; the pin survives a restart. Remove it with the cross on the card or "Unpin banner recipe".

#### Changed
- **In the inventory the banner recipe needs Shift.** In the inventory and containers the card no longer opens on a plain hover: hold Shift and hover a banner with a pattern. Clicking outside the card with Shift held (moving items) hides it until Shift is released, so it doesn't cover neighbouring slots.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.37 — 2026-11-24

Minecraft 26.3

#### New
- **Party: "Copy invitation".** The Party window has a new "Invitation" row under the shares with a "Copy invitation" button. It puts on the clipboard the same line that "Share to chat" sends to public chat — paste it into a private message or a clan chat. The button is there for the host and for a member who accepted the invitation.
- **The invitation stays in the chat history.** After "Share to chat" and after "Copy invitation" the invitation is kept in the history of sent messages: open the chat and press the up arrow — it appears in the input field and can be sent again.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.36 — 2026-11-24

Minecraft 26.3

#### New
- **Party: building as a team.** The schematic's material list is split into shares between players, so nobody takes someone else's blocks. The Materials tab of a schematic has a new **Party** button: add the names (yours first; online players can be picked from a list) and press "Create Party". Each item is handed out in whole stacks, evenly; small amounts go to one player. "Share to chat" sends the invitation as an ordinary chat message — no server side is needed, just like Xaero's waypoints. Players with Material HUD see an "Accept invitation" link: one click and they are in and see their share in the Materials table, in the HUD list (and so in the chest search and in "Move everything needed") and in the export. The chat does not carry the schematic itself: everyone needs the same file.
- **Banner recipe on hover.** In the inventory and any container, hover a banner with a pattern: instead of the usual tooltip a carousel card opens next to the slot. The first page is "What you need": the base banner, dyes, banner pattern items and the loom. Then one page per pattern, in loom order: the banner before, the dye, the pattern and the banner after. Flip with the mouse wheel, the ← → keys or the arrows on the card. Click a pattern or an item to see how to get it: the crafting recipe or where to find it — bastion remnant chests, trial chamber vaults, the master cartographer. Works for any patterned banner, not only those from the schematic. Settings → HUD → "Banner recipe on hover", on by default; the card is translated into all 14 languages of the mod.

#### Fixed
- fix — with "Hide blocks without support" and "Support from adjacent layer" on, the panel list included blocks that cannot be placed from the current layer: a column of hanging signs one under another, cave vines under vines beyond the layer and other chains. Now a support from the adjacent layer counts only if it can be placed on its own — like an iron chain above a lantern: the lantern and the chain stay in the list. If the support itself has nothing to hold on to, the block is not listed until that support can be built.
- fix — "Support from adjacent layer" offered sand, gravel, concrete powder and other falling blocks with nothing under them as a support: once placed they fell. Now such a support is not shown or listed until there is a block under it.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.35 — 2026-11-24

Minecraft 26.3

#### New
- **"Count storage" in the export.** The "Schematic materials" switch of the export window now has three options: "All", "Only missing" and "Count storage". The third one exports what is missing minus what already sits in your inventory and known chests — the same number as the "Missing" column on the Materials tab. If "Count storage" is on in the tab, the window opens with this option.
- **"Count up to Y" in the export.** Below the switch there is a "Count up to Y = …" toggle — the same setting as in the HUD and on the Materials tab (the height itself is set in HUD settings). Turn it on and the materials are recounted: only what is at this height or below goes into the table, and the table header says "· up to Y = …". On a narrow screen this toggle did not fit on the Materials tab — now it is always there in the export window.

#### Fixed
- fix — the Materials tab showed materials of a disabled schematic. With several placements and only one left enabled, the tab kept showing the previous schematic, and the "Schematic" button picked the placement selected in Litematica even when it was disabled. Now the tab shows the enabled schematic (the HUD list if several are enabled). A disabled schematic can still be opened on purpose — via "Materials" in its row menu.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.34 — 2026-11-23

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Placement groups** ([#5](https://github.com/AELLCOM/litematica-material-hud/issues/5)). Put several placements into a group: "Select" → tick them → "To group (N)…", or "To group…" in a row's right-click menu. A group is a header row above its placements: the arrow or a double-click folds it, and on the right it shows how many placements it has and how many are on. "Materials" on the header counts every placement of the group together, checked against the world. The group menu also has "Rename group…", "Enable/Disable all", "Show/Hide all holograms", "Ungroup" and "Delete group with placements…". Groups belong to each world and dimension and survive rejoining.
- **Rename placements** ([#6](https://github.com/AELLCOM/litematica-material-hud/issues/6)). Schematics → Placements: "Rename…" in a row's right-click menu. Only the placement name changes, like Litematica's own "Rename" field; the schematic file stays as it is. The notification has "Undo". A shared Syncmatica placement cannot be renamed.
- **"Storage only nearby"** ([#4](https://github.com/AELLCOM/litematica-material-hud/issues/4); Settings → HUD → "Your stash"). "In chests" and "Count storage" count only storages within the "Storage radius" (64 blocks horizontally by default), not every chest you have ever opened on the server. Your ender chest always counts. Off by default.
- **Chests from Chest Tracker** ([#2](https://github.com/AELLCOM/litematica-material-hud/issues/2)). With [Chest Tracker (unofficial port)](https://modrinth.com/mod/VC2NohMN) installed, the storages it remembers in this world count as stock and show up in the chest search too — no need to open them again. If both mods remember a chest, the newer record wins. Option "Chests from Chest Tracker" in "Your stash", on by default.
- **Banner recipes at the loom** ([#3](https://github.com/AELLCOM/litematica-material-hud/issues/3)). While a loom is open and the panel lists patterned banners from the schematic, a card next to the loom shows which banner to take, then every pattern with its dye in order, plus the pattern item when one is needed. Steps the banner already has are ticked off, the next one is highlighted; patterns beyond six (the loom limit) are red. Turn it off with "Banner recipes at the loom" (HUD tab).

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional · Chest Tracker — optional

## 1.0.33 — 2026-11-21

Minecraft 26.3, 26.2, 1.21.11

#### Removed
- **"Team sheet".** Sending materials to a shared Google Sheet through an Apps Script web app is gone completely. The export window no longer has the "Team sheet" section ("Send to team sheet", "Copy script", "How to set up"), the "Export material list" menu no longer has the "Team sheet" item, and the Schematics settings no longer have "Team sheet: script address" and "Team sheet: key". The script is no longer shipped inside the mod, and exporting sends nothing over the network. A saved address and key are wiped from the config file on the next save. Excel, "Google Sheets" (a file to import) and the other formats work as before.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.32 — 2026-11-20

Minecraft 26.3, 26.2, 1.21.11

#### New
- **"Locked hotbar slots"** (Easy Place tab, "Hotbar slots" section). The settings show a hotbar just like in game, with your items and a padlock in every slot. Click a padlock to lock the slot: it turns gold and pulses slowly. The mod never puts blocks into a locked slot and never takes its item away — your sword, pickaxe or food stays put. Easy Place, schematic pick block, finishing tools, shelves and the chest transfer all skip locked slots. All slots are open by default. Litematica itself only picks blocks into the slots from its own `pickBlockableSlots` option (1–5 by default) — the locks apply on top of it.

#### Fixed
- fix — **"Hide blocks without support" did not affect the panel list.** The option hid the hologram and the Ctrl+B frames, but such blocks stayed in the "Layer materials" list as if they could be placed. There is now one rule for holograms and the list: a block that cannot be placed right now (no support in the world or among the schematic blocks of this layer) is hidden completely — from the list and from the "N / M blocks" count; the panel footer says how many cells are hidden. If the support is a schematic block that is not built yet, the block and its support stay in the list: place the support and the block hologram appears. It works as a chain too (bricks → pressure plate → carpet), for crops over dirt that still has to be tilled, and for sugar cane with sand and water from the schematic.
- fix — **a support on the next layer was listed even with "Support from the next layer" off.** With "Hide blocks without support" on, a layer block whose support lies on the next layer is now listed only together with "Support from the next layer" — then both the block and the support are in the list; without it the block is not listed until the support is built. Without "Hide blocks without support" the list is unchanged.
- fix — **a wall hanging sign with no block at its side was shown as a hologram.** The game checks its support only on placement, so the mod assumed it always holds. Such a sign is now hidden until there is a block at its side, as the option tooltip promises.
- fix — **with "Hide blocks without support" a big dripleaf was never shown, even with clay already below it.** A stem holds only with a leaf above it, and a leaf only on a stem: taken one by one the mod counted both as unsupported. The column is now checked as a whole.
- fix — **in the Materials tab, "Count storage" hid patterned banners that were actually missing.** Chests remembered items by kind only, without the pattern: any white banners in chests "covered" every white banner row at once — plain and each pattern — so "Only missing" + "Count storage" hid them. Storage now remembers the banner pattern, pot sherds, head skin and light level: a patterned banner is covered only by the same one, a plain one only by a plain one, and the same stock is no longer credited to several rows. The HUD panel counts the same way (it used to ignore chests for such rows). Storages opened before the update do not remember patterns — open them once more.
- fix — **the empty Materials table said "Nothing found" when the search was not what hid the rows.** If the search does match rows and "Only missing" or "Count storage" hid them, the table says so: everything is already placed or there is enough in storage.
- fix — **"Count up to Y" in the Materials tab did nothing for a schematic placed in the world.** The height limit only applied to the count from the schematic file; the world-checked count of the tab now stops at that height too, like the panel.
- fix — **a patterned banner in place of a plain one counted as built.** The schematic asks for a banner without a pattern (a plain pot, a head without a skin) and the same one with a pattern stands there — this is now "wrong block", not a finished cell.
- fix — **copper golem statues are gathered regardless of pose.** The pose is stored in the statue item itself, so a statue in the "wrong" pose was not taken in hand for Easy Place or pick block. A cell now accepts a statue in any pose — only oxidation and wax matter; the mod adjusts the pose with clicks itself, including when the schematic wants the standing one. A statue of the same copper standing in another pose counts as built in the list (in the Ctrl+B check it stays "wrong state" until the pose is adjusted).
- fix — **in "Only blocks from inventory" mode the head of an extended piston was shown without pistons on hand.** The piston base was hidden, but the head stayed as a hologram and counted as missing in the Ctrl+B check. The head now needs the same item as the base — a piston or a sticky piston: without it in your inventory the head is hidden.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.31 — 2026-11-19

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **a block disabled in the material list was still highlighted as missing by the block check.** The block check (Ctrl+B) did not track block disables and replacements from the material list and read blocks from Litematica's schematic world before its chunks finished rebuilding in the background. The check now rebuilds immediately whenever a block is disabled or re-enabled (as a whole, on a layer, or in the HUD list), reads states directly from the schematic containers, and never highlights disabled cells as missing or extra.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.30 — 2026-11-17

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **placed armor stands, item frames and paintings counted as missing from a distance.** The server only sends entities within its own radius around the player, which is smaller than the chunk distance. Beyond it the mod could not find the entity and showed it as not placed, both in the Ctrl+B check and in the material list. Beyond that radius the mod now uses the last check made up close; if there was none, the entity is not counted as missing.
- fix — **in "Only blocks from inventory" mode armor stands and other entities were shown without the item on hand.** An entity hologram, its frame in the Ctrl+B check and its highlight now show only when you carry the item for it, just like blocks.

#### New
- **Highlight entities** (*Ghost Alpha* tab, on by default). Armor stands, item frames, paintings and other schematic entities that are not in the world yet are highlighted just like missing blocks, in the same Litematica color.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.29 — 2026-11-14

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Hide portals** (*Ghost Alpha* tab, off by default). Holograms of End portal frames and of the portals themselves — Nether Portal, End Portal, End Gateway — are no longer drawn, and the crosshair passes through those spots to the blocks behind them. Obsidian and the rest of the schematic look as usual. Portals stay in the material list and in the Ctrl+B check. While the option is on, Easy Place can't put Eyes of Ender into frames — turn it off for that.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.28 — 2026-11-14

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Mobs in holograms** (*Ghost Alpha* tab, off by default). Chickens, villagers, horses and other mobs saved in a schematic are no longer drawn in its hologram. Turn the option on to see them again. Armor stands, item frames and paintings are always shown. A small 3D chicken sits next to the option.

#### Fixed
- fix — **a block vanished from the HUD when snow lay in its place.** Fallen snow filled the spot, so it counted as "wrong block", and with *Only empty spots* on (the default) the block dropped out of the list. A snow layer where the schematic wants another block now counts as an empty spot, however many layers there are. When the schematic itself asks for a snow layer, checking works as before.
- fix — ***Move everything needed* took patterned banners for a plain banner.** With a plain banner and a patterned banner of the same color in the schematic, the chest transfer took patterned banners for the plain row, then kept giving them back and taking them again; patterned banners in your inventory also counted as plain ones. Now the plain row takes only banners without a pattern, and a patterned row only the same pattern. The same goes for decorated pots and heads.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.27 — 2026-11-13

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **the Selection 3D preview could be empty — only the frame, no world** — when VoxyMap Addon was installed. Voxy draws this preview, and the map turns Voxy off outside itself to spare the game, which turned off our picture too. The preview no longer depends on any other mod: it checks that Voxy really drew the picture, and if anything held it back (another mod, or Voxy has nothing loaded yet), it draws its own preview until you reopen the screen. The 3D view of Zone Focus's zone manager gets the same fix.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.26 — 2026-11-11

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **leaving the placement editor with Esc put the schematic back where it was.** Now every way out keeps what you have set: Esc, Enter, *Done*, and closing the window any other way — including an unfinished drag and a number typed into the X/Y/Z field. A placement that was just created is no longer removed by Esc. Only the *Cancel* button puts everything back.
- fix — **a number typed on the placement card in "Look at the world" was lost** when the cursor screen was closed by something else. It is applied now.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.25 — 2026-11-06

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **the panel beside the inventory covered the recipe book tabs.** With the recipe book open and no room on the right (for example, the effects column is there), the panel moves to the left of the book — but it was placed right against the book and covered its category tabs. Now it sits left of the tabs and shrinks if it does not fit, as before.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.24 — 2026-10-29

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Your stash — count materials only from the chests you pick.** "In chests" used to count every storage you had ever opened on the server: friends' chests, the shared warehouse, a stray barrel. Now there is a small *Your stash* tile in Settings → HUD, right under *Look*. Bind *Pick chests*, press it in game and right-click your chests, barrels and shulker boxes to add them or take them out — the chest does not open and nothing is placed from your hand, Easy Place on or off. Picked storages glow green; picked but never opened ones glow orange, because the mod learns what is inside only when you open them. The first pick turns *Only chosen chests* on, and from then on "In chests", *Count storage* and the storage search highlight use only your stash. A picked chest stays picked when it becomes a double chest; a broken one leaves the list by itself. Off by default, the key is not set.
- **Your ender chest counts as storage** — like *litematica-enderchest-materials*, but smarter. Open it once and its contents, with shulker boxes and bundles inside, go into "In chests" and *Count storage*. The snapshot is kept after you leave the game, shared by all dimensions of the server and separate for each account. It counts in *Only chosen chests* mode too — nobody else can take from it. In picking mode, right-click the ender chest to count it or not. The storage search lights up every ender chest nearby when yours holds what you look for — they all open the same contents. *Count ender chest* sits next to *Count storage*, on by default.
- **The "In chests" column hint says what counts right now:** only chosen chests (and how many), the ender chest.
- **Find in chests** from the Materials table tells you when the item is only in chests you have not picked, or only in your ender chest with no ender chest nearby.

**Tip:** chests and the ender chest change the HUD only with *Count storage* on (rows you already have in storage disappear; *Show shortfall* subtracts them). The *In chests* column of the Materials table always counts them.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.23 — 2026-10-29

Minecraft 26.3

#### New
- **Your stash — count materials only from the chests you pick.** "In chests" used to count every storage you had ever opened on the server: friends' chests, the shared warehouse, a stray barrel. Now there is a small *Your stash* tile in Settings → HUD, right under *Look*. Bind *Pick chests*, press it in game and right-click your chests, barrels and shulker boxes to add them or take them out — the chest does not open and nothing is placed from your hand, Easy Place on or off. Picked storages glow green; picked but never opened ones glow orange, because the mod learns what is inside only when you open them. The first pick turns *Only chosen chests* on, and from then on "In chests", *Count storage* and the storage search highlight use only your stash. A picked chest stays picked when it becomes a double chest; a broken one leaves the list by itself. Off by default, the key is not set.
- **Your ender chest counts as storage** — like *litematica-enderchest-materials*, but smarter. Open it once and its contents, with shulker boxes and bundles inside, go into "In chests" and *Count storage*. The snapshot is kept after you leave the game, shared by all dimensions of the server and separate for each account. It counts in *Only chosen chests* mode too — nobody else can take from it. In picking mode, right-click the ender chest to count it or not. *Count ender chest* sits next to *Count storage*, on by default.
- **The "In chests" column hint says what counts right now:** only chosen chests (and how many), the ender chest.
- **Find in chests** from the Materials table tells you when the item is only in chests you have not picked.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.22 — 2026-10-26

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Block check (Ctrl+B) now highlights schematic entities too** — cushions, armor stands, item frames, paintings. A red box means the entity is missing or the frame is empty; a yellow box means it stands wrong (rotation, another cushion colour, another item in the frame). Same layers, area and range as blocks, and the count goes into the check summary.
- **Padlock in the placement editor.** Type the coordinates, press the padlock, and the schematic can no longer be moved by the mouse, the keys or Litematica's tool (it is Litematica's own lock). A locked placement shows a gold padlock and a gold frame in the world. In the Placements tab the right-click menu has *Lock* / *Unlock*. *Cancel* in the editor restores the lock as it was.
- **"Look at the world" in the placement editor**, like in the Selection tab. The editor closes, you walk and fly, and a placement card with live coordinates stays in the top right. **R** puts the cursor on the card (fields, +/−, rotate, mirror, *To me*, *Move in world*, padlock), **Esc** returns to the editor.
- **Placement editor buttons are coloured by meaning:** *Done* green, *Cancel* red dashed, −/+ in their axis colour, rotate and mirror blue, the padlock gold.
- **Rename schematics in the Library.** Right-click a schematic → *Rename…*. Placements in the world, block replacements and disabled blocks from Materials, Zone Focus zones and the thumbnail move to the new name with the file. The message after renaming has *Undo*.
- **Easy Place lights fire.** Fire and soul fire from the schematic are placed with flint and steel (or a fire charge): the mod clicks the block under the cell, as a player would.
- **Redstone, rails and string are visible in holograms.** The "missing block" overlay used to cover them with a solid blue square; now they get only the cell frame and you can see where the line goes. Settings → Ghost Alpha → *Redstone, rails and string without fill* (on by default).

#### Fixed
- fix — **a patterned banner was not placed while a banner of the same colour without a pattern (or with another pattern) was in hand.** Easy Place thought the right banner was already in hand and did not take it from the backpack, so the cell stayed empty. It happened mostly with a full hotbar. Now the banner with exactly the right pattern is taken.
- fix — **Easy Place did not place string.** A string cell was silently skipped in survival and creative.
- fix — **not every row of the Materials tab could be disabled** — Glow Berries, a flower in a pot, dirt under farmland and other rows whose item differs from the block had no *Disable*. Every row can be disabled now.
- fix — **water and lava from the schematic were never counted as built**, so the Water Bucket row never went down.
- fix — **with "Count up to Y" blocks were counted on the current layer only** when Litematica's layer mode was not *All*. Blocks are now counted up to Y, like entities.
- fix — **banners, pots and heads inside a shulker box or bundle did not count as "with you" in the HUD.** Plain blocks did; now both do.
- fix — **Light levels were merged into one row of the Materials table.** Each level has its own row now, as in the HUD.
- fix — **after removing the last placement, "HUD list" in the table still showed the old rows.**
- fix — **typing into a coordinate locked by axis in Litematica silently did nothing.** The field is grey now and the editor says the axis is locked.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.21 — 2026-10-24

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **Easy Place did not place the invisible Light block.** A Light block has no outline unless the Light item is in your hand, so the aim went straight through the hologram and no click happened at all. Light cells are now found, and Easy Place takes the Light item of **exactly the level the schematic wants** (it used to put level 15 where 7 was needed). No item of that level in the inventory — the cell is skipped instead of getting a wrong level. In creative the right level is picked by itself.
- fix — **all Light levels were merged into one row** of the material list. Each level now has its own row — **Light 15**, **Light 7** and so on — so you see which light to bring.
- fix — **a long line at the bottom of the HUD stretched the panel** across half the screen (for example *"Snapshot from Overworld: <long placement name> — totals frozen, inventory is live"*). Footer lines no longer set the panel width: when they do not fit, they **scroll inside the panel**. A long add-on area label at the right of the title scrolls too.
- fix — **menus and dropdowns grew to fit the longest schematic name** (the schematic picker in the Materials tab, *Source* in the export window). A very long name is now shown with an ellipsis and scrolls in full under the cursor.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.20 — 2026-10-23

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Count storage in the HUD.** Settings → HUD → *Panel content* → **Count storage** (off by default). The panel hides what you already have — in your inventory and in the chests, barrels and shulker boxes you have opened on this server in this dimension. If the schematic needs 144 dirt and it is in a chest, the Dirt row is gone; only what is missing entirely stays.
  - **A chest counts only after you open it** at least once — the mod remembers what it saw inside, as of your last look.
  - Rows covered only partly stay, and **"need N"** subtracts the chests too. The footer says how many rows are hidden.
  - **While a storage is open, the list is full**, so **Move everything needed** still takes the hidden items.
- The **Count storage** toggle in the **Materials** tab is now the same setting: it is remembered between launches and works without *Only missing*.

#### Fixed
- fix — the **In chests** column tooltip said shulker box contents in chests are not seen. They have been counted for a while; the text is fixed.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.19 — 2026-10-22

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Look: Aell UI, Vanilla or Vanilla+.** Settings → HUD → *Interface style* → *Look*. **Aell UI** is the default — nothing changes for you.
  - **Vanilla** switches every window of the mod to Minecraft's own look: settings, schematic library, materials table, export, dialogs, placement editor, the HUD panel, toasts and tooltips get vanilla buttons, sliders, text fields, tabs, tooltip and pop-up frames, a blurred background and the Minecraft click sound. Settings become tiles **"Name: value"** in two columns, like Minecraft's Options — right-click a tile to reset it.
  - **Vanilla+** is the same, but settings are **rows like Litematica's**: name on the left, a value tile and **Reset** on the right.
  - Litematica's own screens stay vanilla in both. **Zone Focus** and **Easy Place Fix+** follow Material HUD's look unless they pick their own.
- **Count up to Y.** Settings → HUD → *Count up to a height*: the materials list counts everything **at or below Y** (−60…321) while the world still shows only your current layer — plan the whole lower part, build one layer at a time. The same toggle sits in the **Materials** tab of the schematics window.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.18 — 2026-10-21

Minecraft 26.3, 26.2, 1.21.11

#### New
- **Disable anything in the materials list.** Right-click a row → **Disable block** now also works for **water and lava** (waterlogged stairs, slabs and fences stay dry), for **entities** — item frames, armor stands, paintings, minecarts, boats, End crystals — and for **items in frames** (the frame stays, empty). A disabled row stays in place, greyed out, with a gold button to bring it back. It leaves the holograms, the HUD, Easy Place and every export, and is remembered for that schematic file.
- **Disable from the HUD list.** The same menu item in the **HUD list** turns the block off in every enabled placement's schematic.
- The export window now says how many disabled blocks are left out of the table.

#### Fixed
- fix — **"Only missing" did nothing in a schematic's list.** A placed schematic is now checked against the world over the whole build — Litematica layers and the hologram don't matter, the placement can even be turned off. With the toggle on, **Total** becomes **Left** (what is still to place, the same number as in the HUD list) and the rows are sorted by it. For a schematic that isn't placed, the toggle is greyed out and its tooltip says why.
- fix — **an entity hologram could vanish** (a frame or an armor stand) when the same schematic was placed twice: Litematica's rebuild threads could overwrite each other.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.17 — 2026-10-20

Minecraft 26.3, 26.2, 1.21.11

- fix — **the game crashed near an End Portal or End Gateway in a schematic** ("Missing elements in vertex") when Litematica's translucent schematic blocks were on. Their holograms are now drawn as Litematica draws them; entity holograms stay translucent.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.16 — 2026-10-20

Minecraft 26.3, 26.2, 1.21.11

Everything from 1.0.15 (until now only for 26.3) plus the new layer cut.

#### Selection tab — 3D preview by Voxy

- **Have Voxy installed? The 3D preview now uses it.** If the [Voxy](https://modrinth.com/mod/voxy) mod is in your modpack, the 3D view on the Selection tab is drawn by Voxy itself — the same far-terrain LODs you see in game: textured, far beyond the loaded chunks, smooth to rotate, and Material HUD builds nothing on its own. Clicking a block in the view sets a corner, as before.
- **Voxy is optional and not included.** Without it — or on the Vulkan renderer, or with an Iris shader pack on — Material HUD draws the preview itself, as before.
- **Without Voxy the preview is much lighter too.** Reading the loaded area no longer stalls the game: at 32 chunks it went from ~25 s to 1.5–5 s. Rotating no longer re-sends the whole model every frame — it stays in video memory. At 32 chunks the terrain is twice as detailed and colored by the top block (grass, not the stone under it). The 2D map is only built while 2D is shown.

#### Selection tab — Look at the world
- **"Look at the world"** (top row): the menu slides away and you play as usual — walk, fly, break and place blocks — while the coordinates card stays in the top-right corner as a HUD.
- **R** — cursor on the card: type coordinates, press +/−, move a corner to where you stand, or **Reset** the selection right there. **R** again or a click outside the card — back to the game. **Esc** — back to the whole Selection screen. The key is in mod settings → Hotkeys → Screens.
- **Coordinates card** in the top right: X Y Z columns in axis colors, one big square +/− button per field — top half +, bottom half − (Shift ×10, Ctrl ×100, right-click — the opposite step).
- **Simple / Multi-box** moved to the screen's Settings → **Multi-box selection** (off by default).
- fix — **the origin point showed 60000000 when the selection was empty.** Now 0.

#### Selection tab — cut by layers
- **Cut the preview layer by layer inside your selection.** The "Cut" slider on the Selection tab now walks the layers of the selected box: move it left and the 3D view shows only the selection, block by block, up to that layer — the line under the view says "Layer 3 of 6 · Y 83". Far right — the whole area again. The mouse wheel over the slider steps one layer.
- **Works with Voxy too.** While you cut, Material HUD draws the view itself (Voxy can't cut it); back at the far right, Voxy draws again.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.15 — 2026-10-20

Minecraft 26.3

#### Selection tab — 3D preview by Voxy

- **Have Voxy installed? The 3D preview now uses it.** If the [Voxy](https://modrinth.com/mod/voxy) mod is in your modpack, the 3D view on the Selection tab is drawn by Voxy itself — the same far-terrain LODs you see in game: textured, far beyond the loaded chunks, smooth to rotate, and Material HUD builds nothing on its own. Clicking a block in the view sets a corner, as before.
- **Voxy is optional and not included.** Without it — or on the Vulkan renderer, or with an Iris shader pack on — Material HUD draws the preview itself, as before.
- **Without Voxy the preview is much lighter too.** Reading the loaded area no longer stalls the game: at 32 chunks it went from ~25 s to 1.5–5 s. Rotating no longer re-sends the whole model every frame — it stays in video memory. At 32 chunks the terrain is twice as detailed and colored by the top block (grass, not the stone under it). The 2D map is only built while 2D is shown.

#### Selection tab — Look at the world
- **"Look at the world"** (top row): the menu slides away and you play as usual — walk, fly, break and place blocks — while the coordinates card stays in the top-right corner as a HUD.
- **R** — cursor on the card: type coordinates, press +/−, move a corner to where you stand, or **Reset** the selection right there. **R** again or a click outside the card — back to the game. **Esc** — back to the whole Selection screen. The key is in mod settings → Hotkeys → Screens.
- **Coordinates card** in the top right: X Y Z columns in axis colors, one +/− button per field — top half +, bottom half − (Shift ×10, Ctrl ×100, right-click — the opposite step).
- **Simple / Multi-box** moved to the screen's Settings → **Multi-box selection** (off by default).
- fix — **the origin point showed 60000000 when the selection was empty.** Now 0.

For **26.2** and **1.21.11** this came out in **1.0.16**.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional · Voxy — optional

## 1.0.14 — 2026-10-18

Minecraft 26.3, 26.2, 1.21.11

#### Highlight all chests
- **Each item gets its own color.** With "Highlight all chests" on, every chest is labeled with the needed items it holds, in the same color as the item's bar in the HUD — like the HUD page search, but over the whole schematic.
- **You can tell the mode apart:** in "all chests" mode each mark has a thin **gold frame**; the HUD-list search has none.
- **The "Highlight all chests" key switches modes:** all chests ↔ HUD list only, with no warning window (the warning stays on the option in settings). A short message says which mode is on. Turning it off goes straight back to the HUD list instead of clearing the marks. The key is unbound by default.

#### Materials
- **Disable on current layer.** "Disable on a layer…" in the material list now opens on the layer you are building: the single layer Litematica shows, or the layer of the last block you placed in this schematic. Right-click a row → **Disable on current layer (N)** does it in one click.

#### HUD
- fix — **the "chunks beyond render distance" line stretched the HUD to the left.** A line longer than the panel now scrolls instead.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional

## 1.0.13 — 2026-10-17

Minecraft 26.3, 26.2, 1.21.11

Small fix on top of 1.0.12.

#### Fixed
- fix — **the label over highlighted chests read "All schematic materials"**, as if every chest held everything. It now says **Has schematic materials**: the chest holds at least one item the selected schematic needs.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional

## 1.0.12 — 2026-10-17

Minecraft 26.3, 26.2, 1.21.11

#### New — Litematica in the Material HUD look
- **All Litematica screens are restyled** in Material HUD colors: menus, lists, dialogs, fields, tooltips. Buttons that other mods add to Litematica stay where those mods put them. Option **Litematica menu in Material HUD colors**.
- **Litematica buttons open our screens** (option **Own screens instead of Litematica's**): **Area Editor** opens the new **Selection** tab, **Schematic Placements** and **Loaded Schematics** open **Placements**, **Load Schematics** opens **Library**. Hold Shift to get Litematica's own screen.

#### New — Selection tab
- **Mark an area without flying around it.** Corner 1 and corner 2 with X / Y / Z fields in red, green and blue. The button next to each field: left click +1, right click −1, the wheel works too. Every corner also has **to player** and **move in world** (Litematica's keys and tool move that corner).
- **Live preview of the loaded world** around you: **3D** (isometric) or **2D** (top-down map with shading). Click a block in the preview or on the map — the corners are set one after another. Works without Bobby or Voxy, uses only the chunks the game has loaded.
- **Quality / Optimized** and a **Cut** slider to look inside.
- **Origin point** — the point the schematic is placed by. Off: the corner with the smallest X/Y/Z. On: set it yourself. Hover the title for a short explanation.
- **Simple / Multi-box** selections, components in their own panel, **All selections…**, **Rename**.
- **Reset** removes the selection from the world and sets the fields to zero.
- **Analyze area** — the blocks inside the selection as a list in **Materials**.
- **Save schematic** — a panel with the name and Litematica's options (exclude entities, save from the hologram world, only visible blocks, support blocks). After saving you land in the **Library**: the new schematic is on top, framed in yellow with a **NEW** badge that fades out in 30 seconds.

#### New — Syncmatica
With Syncmatica installed and a server that has it:
- **Library**: **Place and share** in the right panel and in the right-click menu — place it, press Done, and it goes to the server.
- **Placements**: **Share** / **Remove from server**, a **server** tag on shared rows, **Hide for me**. **Server (N)** lists the server's placements: load, unload, download, remove.
- Moving a shared placement in the editor asks the server first and sends the new position on **Done**.

#### New — highlight all chests
- **Highlight all chests regardless of layer/page** (Search tab, off by default): every chest, barrel and shulker box holding anything from the whole schematic is marked in yellow — not just the current layer or HUD page. Asks before turning on, because there can be a lot of marks. Hotkey **Highlight all chests**, unbound by default.

#### New — placement editor
- **Layers block**: mode (all, single, all below, all above, range), the layer axis, the layer number with −/+ (hold for faster), **To me**. A range has **From** and **To**.
- **Ctrl+C / Ctrl+V** in the fields. Paste three numbers "X Y Z" into a position field to set the whole position at once.
- The schematic and file names are shown in full — long names scroll inside the panel.
- X / Y / Z in red, green and blue.

#### New — Placements and Library
- **Placements**: one **Placement** button instead of two. **Select** turns on checkboxes to delete several placements at once.
- **Library**: **Quality | Optimized** right on the preview.
- **Library and Zone Focus**: a schematic split into zones has its place buttons in the zone color with a dashed outline, and a new placement is split into the same zones right away.

#### Changed
- **Only missing** in **Materials** is now a gathering list: it hides only what is already built in the world. Your inventory and chests are no longer subtracted — turn on **Count storage** for that.

#### Fixed
- fix — **the Material HUD button in Litematica's main menu could sit under another mod's button** (for example Printer). It now always finds a free spot next to other mods' buttons.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25 · Syncmatica — optional

## 1.0.11 — 2026-10-15

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **auto transfer took too much.** If you closed the container while part of a stack was being moved, the whole stack on the cursor went into your inventory. The window now waits until the transfer is settled with the server, puts any extra back into the container and only then closes — you get exactly what the list needs, also with high ping.
- fix — **far-away patterned banners undercounted after a restart or a layer switch.** When the same pattern stood in one chunk in different positions (floor and wall, different rotations), "Missing" showed fewer than really needed. Same for decorated pots and player heads.
- fix — **Bobby: placed armor stands and item frames counted as missing.** While Bobby keeps the build's chunk from its cache, placed stands and frames are no longer listed as missing, and correct patterned banners, pots and heads are no longer "wrong block".
- fix — **shelves next to Inventory Profiles Next.** IPN's auto-refill put the item straight back into the emptied hand, so a powered shelf never got filled.
- fix — **shelves could take off your armor.** When the needed item was already in the hotbar, the shelf helper could click the wrong slot and move a helmet or chestplate.
- fix — **custom heads were named "'s Head".** Heads with an empty profile name are now shown as **Player Head**.
- fix — **the HUD panel could cover tooltips at very low frame rates.**

#### New
- **Chest search looks inside shulker boxes and bundles** in any container — a bundle inside a box too. Containers you opened before the update are picked up the next time you open them.
- **Disable on a layer…** in the row menu of **Materials**: choose the layer with a field or a slider (1 to the height of the schematic). The block disappears only on that layer — holograms, the HUD list and Easy Place skip it there. Bring it back with the gold button of the row or **Reset**.
- **Take shulker boxes** (transfer, off by default): what loose items don't cover is taken in shulker boxes that hold it, whole. If the loose stacks would not fit in your inventory, boxes go first.
- **Leave the container after taking** (on by default, works with auto transfer): when it took what was needed and nothing on the list is left in the container, the window closes. For 1.5 s after that, Esc does not open the pause menu.
- **Instant transfer** (on by default): everything needed is taken in one tick. If a server kicks you for fast inventory clicks, turn it off — then it's 4 clicks per tick.

#### Changed
- **The HUD counts in stacks on every row**, the top one too: "2065 (32x64+17)". Shulker boxes ("1.2 SB") are now an option — **Count in shulker boxes**.
- **Part of a stack is taken in a few clicks**: 30 of 64 is 4 clicks instead of 32.
- **Faster recount with supports**: a big carpet layer recounts in about 5 ms instead of 33 ms.
- **New mod icon** in Mod Menu.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.10 — 2026-10-13

Minecraft 26.3, 26.2, 1.21.11

#### Fixed
- fix — **the material list depended on what was rendered around you.** The HUD list is read straight from the schematic once more, so it shows the same numbers whether the area is rendered, the placement's rendering is off, or the build is thousands of blocks away in chunks that are not loaded.
- fix — **support blocks from the next layer were missing from the list.** When you build layer by layer, the blocks this layer stands on or hangs from are counted again: a floor under a torch, the chain above a lantern, the vine above a vine, the block under sand or gravel. No setting is needed for this any more (**Support from the next layer** now only affects holograms and Easy Place).
- fix — **far-away patterned banners counted as plain ones.** Banners with patterns, decorated pots with sherds and player heads are told apart everywhere, not only near you.
- fix — **"Missing" did not follow the build.** It goes down the moment a block is placed, supports included, and progress in chunks you have walked away from is still counted.

#### New
- **Signs count their support.** Standing, wall and hanging signs bring the block they stand on or hang from into the list of their layer.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.9 — 2026-10-13

Minecraft 26.3, 26.2, 1.21.11

#### Disabled blocks stay in place
A disabled block no longer drops to the bottom of **Materials**. Its row stays where it was, with the same numbers, dimmed and crossed out, with a gold "turn back on" button on the row — like resetting a key on the Keys tab. It still does not count towards totals or exports.

#### Reset and the "Changed" filter
**Restore schematic** is now just **Reset**: it still brings every replaced and disabled block back, as in the file. Next to it, the new **Changed** switch shows only the replaced and disabled blocks.

#### Chat stays quiet
Chat messages are now off by default. Key presses (guard toggles, holograms by inventory, storage search, layer check) are confirmed by a short line above the hotbar instead. Your old setting is reset once to the new default; turn **Chat messages** back on in the settings if you want them.

#### Shorter names in the HUD
Banners and decorated pots are listed by their name only: the pattern and the sherds are already visible on the icon. The full description stays in the **Materials** table.

#### Fixes
- fix — with **Easy Place Fix+** installed next to Material HUD, the pick-block helpers of the two mods clashed (Mixin "Method overwrite conflict"). Each mod now keeps its own.

---

#### Also in this line: 1.0.8

#### New: disable a block in the schematic
On the Schematics tab, in **Materials**, right-click a row and choose **Disable block**. The block leaves the holograms, the material list and Easy Place; the schematic file is not changed. The row stays in the list, crossed out, with a gold button that turns the block back on — like resetting a key on the Keys tab.

**Restore schematic** at the top of the list brings back every replaced and disabled block at once, as in the file. It shows up only while the schematic has changes.

#### New: chest highlight
Containers found by the search are now highlighted softly: a light fill in the shape of the block, a glow around it and a thin outline that slowly breathes. A double chest is one box. The color is the color of the item's row in the list, or one color of your choice (**Own highlight color** and **Hue**). **Highlight strength** sets how visible it is. A chest with several wanted items gets stripes of their colors.

#### New: corner stairs connect the right way
A corner stair can be saved in a schematic in two ways that look exactly the same. Schematics made with Axiom, WorldEdit or pasted without block updates often use the "other" one, and the stair connected as a straight one or turned the wrong way. Now Easy Place picks the facing that gives the right corner. Every stair position and connection was checked: 712 of 712 stairs come out right. A corner placed either way counts as done in Easy Place and in the material list.

#### New: toggle keys
Keys for **Block placing off the schematic** and **Do not dig the wrong thing**. No keys by default: set them on the Keys tab, in the new **Toggles** section. The "Holograms by inventory on/off" key moved there too. With Easy Place Fix+ installed, both mods share one key.

#### New: "Do not dig the wrong thing" in parts
Three switches under it, all on by default: **Outside the schematic**, **Correctly placed** and **Only in Easy Place mode** (off — the guard works whenever a schematic is shown). A block that differs from the schematic only in what it adjusts to its neighbours by itself — stair corners, fence and pane connections, leaves — now also counts as correctly placed and is protected.

#### Fixes
- fix — **Easy Place did not place some blocks until you took one in your hand or placed one yourself.** Litematica looked for the block in your inventory only with exactly the same item data, so a block with a name, a description or a server plugin tag was not found. Now it is found and taken into your hand like any other.

Also includes 1.0.7 (beta): the orbit camera in the placement editor no longer flies through blocks.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.8 — 2026-10-13

Minecraft 26.3, 26.2, 1.21.11

#### New: disable a block in the schematic
On the Schematics tab, in **Materials**, right-click a row and choose **Disable block**. The block leaves the holograms, the material list and Easy Place; the schematic file is not changed. The row stays in the list, crossed out, with a gold button that turns the block back on — like resetting a key on the Keys tab.

**Restore schematic** at the top of the list brings back every replaced and disabled block at once, as in the file. It shows up only while the schematic has changes.

#### New: chest highlight
Containers found by the search are now highlighted softly: a light fill in the shape of the block, a glow around it and a thin outline that slowly breathes. A double chest is one box. The color is the color of the item's row in the list, or one color of your choice (**Own highlight color** and **Hue**). **Highlight strength** sets how visible it is. A chest with several wanted items gets stripes of their colors.

#### New: corner stairs connect the right way
A corner stair can be saved in a schematic in two ways that look exactly the same. Schematics made with Axiom, WorldEdit or pasted without block updates often use the "other" one, and the stair connected as a straight one or turned the wrong way. Now Easy Place picks the facing that gives the right corner. Every stair position and connection was checked: 712 of 712 stairs come out right. A corner placed either way counts as done in Easy Place and in the material list.

#### New: toggle keys
Keys for **Block placing off the schematic** and **Do not dig the wrong thing**. No keys by default: set them on the Keys tab, in the new **Toggles** section. The "Holograms by inventory on/off" key moved there too. With Easy Place Fix+ installed, both mods share one key.

#### New: "Do not dig the wrong thing" in parts
Three switches under it, all on by default: **Outside the schematic**, **Correctly placed** and **Only in Easy Place mode** (off — the guard works whenever a schematic is shown). A block that differs from the schematic only in what it adjusts to its neighbours by itself — stair corners, fence and pane connections, leaves — now also counts as correctly placed and is protected.

#### Fixes
- fix — **Easy Place did not place some blocks until you took one in your hand or placed one yourself.** Litematica looked for the block in your inventory only with exactly the same item data, so a block with a name, a description or a server plugin tag was not found. Now it is found and taken into your hand like any other.

Also includes 1.0.7 (beta): the orbit camera in the placement editor no longer flies through blocks.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.7 — 2026-10-12

Minecraft 26.3, 26.2

#### New: the orbit camera no longer flies through blocks
In the placement editor's **Orbit** view the camera now collides with the world, like a player does. Rotating, zooming with the wheel, panning and **F** (whole schematic) all stop at the ground and at walls and slide along them instead of going through. Once the way is clear again, the camera catches up to where it was heading.

Only real blocks stop it: the schematic's holograms and liquids don't. The mouse aims from where the camera actually is, so clicks always match the picture.

Same as 1.0.7+26.3.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib 0.29.6 · Litematica 0.28.8 · Java 25

## 1.0.6 — 2026-10-10

Minecraft 26.3, 26.2

The current Material HUD, now for Minecraft 26.2 too. The last 26.2 build was 0.0.22, so this one brings everything since then:

- **The Schematics tab:** a library with search, thumbnails and a 3D preview; placing a schematic from above; all placements in one list; a materials table; replacing a block in a schematic; export to Excel, Google Sheets, CSV, Discord or a picture; a trash bin.
- **Easy Place:** entities from the schematic (armor stands, item frames, paintings, minecarts, boats, end crystals); finishing plants; observers, pistons and dispensers facing the right way; no more wrong blocks at speed on servers; iron guards against placing off the schematic or the wrong block; snow layers from any side.
- **The panel:** sits beside an open chest; "Move everything needed" button with an Auto mode; holograms only for blocks you carry; hiding blocks without support.
- **Zone Focus in the library:** with Zone Focus 0.0.8 you split a schematic into zones right in the library and see them in 3D.
- **New in 1.0.6:** "Give up on cells the server refuses" toggle on the Easy Place tab — turn it off and Easy Place never gives up on a cell the server refuses (e.g. a lectern for rerolling villager trades).

Not in 26.2 because the game doesn't have them: cushions and shelf mushrooms.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib 0.29.6 · Litematica 0.28.8 · Java 25

## 1.0.5 — 2026-10-10

Minecraft 26.3

#### New: automatic transfer
A small "Auto" toggle sits next to "Move everything needed". While it glows gold, opening a chest, barrel, shulker box, dispenser or hopper takes exactly what the current page is short of, without a click. If there is nothing to take, it stays silent. Furnaces, crafting tables and trading are left alone. It works even while the material panel is hidden. The same option is in the settings: "Auto-transfer on open", off by default.

#### New: iron Easy Place guards
Two options on the Easy Place tab, both off by default. They work for every block you place, by hand too, and only inside the schematic:
- "Block placing off the schematic": nothing goes into an empty schematic cell;
- "Block placing the wrong block": a cell takes only the block the schematic wants.

Outside the schematic everything places as usual, and chests, doors and levers still open.

#### New: translucent entity holograms
Cushions, item frames, armor stands, paintings, minecarts and chests from the schematic are now drawn translucent, with the same ghost transparency as blocks, so they no longer look like real ones before you place them.

#### New: support frame
With "Hide blocks without support", the cell a hidden block needs to hold on to (the ceiling above a hanging sign, the floor under pointed dripstone) gets an amber frame, so you can see what to build first. While "Support from the next layer" is on, these support blocks outside the visible layer are counted in the material list, and the transfer button takes them too.

#### New: build progress on the 3D preview
In the schematic library, the preview of a placed schematic shows built blocks as they are, missing ones as a light blue ghost and wrong blocks in red, with "built N%" in the status line.

#### New: Zone Focus in the schematic library
With the next Zone Focus (0.0.8): split a schematic into zones right in the library, even before placing it (the grid is kept for the file and applied when you place it), see numbered zone frames and build progress on the preview, and get a live "Manage zones" card on the Zone Focus tab. Zone Focus then checks blocks through Ctrl+B.

#### Smaller changes
- Easy Place carves pumpkins with shears to match the schematic, face on the right side.
- Snow layers can be added from any side: look at the snow from the side or from below, and Easy Place clicks its top.
- Y shows and hides the material panel inside the inventory and containers too; text fields keep their letters.
- The "Schematic library" button in the settings header replaces the "Schematics ›" tab.
- Settings section headers got colour accents.

#### Fixes
- fix — **On servers, Easy Place did not place cushions on snow 5–8 layers deep** ("the server rejected it three times"). For cauldrons, hoppers and composters Easy Place now clicks a spot of the bottom you can see, or asks you to stand higher, instead of leaving the cushion on the rim. An armor stand on snow with no blocks around is placed too.
- fix — **Fast building on a server sometimes placed the wrong block.** Taking a block from the backpack into the hand now waits for the server to confirm the previous placement. Blocks in the hotbar keep full speed; singleplayer is unaffected.
- fix — **Candles, turtle eggs, sea pickles, petals, leaf litter and snow layers did not reach the required count.**
- fix — **A ring of curved rails was never placed.**
- fix — **"Fill blocks" never filled a cauldron.** Water now goes in bottle by bottle up to the level (a full one may take a bucket), lava and powder snow by bucket.
- fix — **In creative, "Only blocks from inventory" hid the whole schematic.** In creative the whole schematic is shown now.
- fix — **In creative, finishing that needs a tool did nothing** (books into a chiseled bookshelf, bone meal, flint and steel, shears, axe…).
- fix — **Block finishing did not work with "Only blocks from inventory".** A block you can finish with a tool you carry is no longer hidden.
- fix — **The schematic and highlights blinked for a split second** in "Only blocks from inventory" when the inventory changed.
- fix — **The transfer sometimes took more than needed.** Extra items now go back to the container.
- fix — **The material list undercounted pink petals, wildflowers and leaf litter.**

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.4 — 2026-10-09

Minecraft 26.3

#### New: "Move everything needed" button
Open a chest, barrel, shulker box or any other storage container and a button appears above the material list. One click takes from the container exactly what the current page is still short of: what is missing minus what you already carry. Whole stacks move with a shift-click, and from a bigger stack only the shortfall is taken, the rest stays in the container. The button never sits above the container window. The result is shown above the hotbar even with chat messages off. It can be turned off in the settings.

#### New: "Hide blocks without support"
Highlight tab, off by default. Holograms of blocks that have nothing to hold on to right now are not drawn: a hanging sign without a ceiling or a wall, glow berries and pale hanging moss with nothing above, a vine in the air, a torch without a floor. A chain counts as held when its first link is, so a whole vine shows up once its top hangs from something. The Ctrl+B check skips these cells too. Build the support and the hologram appears by itself.

#### New: "Support from the next layer"
Highlight tab, off by default. When a block of the visible layer hangs on a schematic block in the next layer (a hanging sign on one layer, the ceiling above it on the next), that support block is shown together with the layer and Easy Place can place it, although it is outside the layer.

#### Smaller changes
- The panel hides while a settings menu of any of our mods is open and comes back when you close it.
- "Only blocks from inventory" now turns on Ghost Alpha inner sides, and turns them back off when you leave the mode.

#### Fixes
- fix — **A visible hologram could not be placed through an invisible one** in the "Only blocks from inventory" mode: a hidden block in front still caught Easy Place's aim. Hidden holograms are now passed through.
- fix — **Holes in holograms next to hidden blocks.** A face next to a hidden block is now drawn.
- fix — **The panel covered item tooltips in the player inventory, the crafting table and furnaces.** The tooltip is now drawn over the panel there too.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.3 — 2026-10-08

Minecraft 26.3

#### New: Ctrl+B follows "Only blocks from inventory"
With "Only blocks from inventory" turned on (Highlight tab), the Ctrl+B check shows only cells whose block you have with you: missing blocks, wrong blocks and wrong states. Extra blocks are not shown in this mode, since nothing has to be placed there. The summary starts with "from inventory:". Pick up or drop items and the frames update by themselves, no need to restart the check. With the mode off, Ctrl+B works as before.

#### Fixes
- fix — **Flowers and pots showed without being in your inventory** in the "Only blocks from inventory" mode: tall flowers, door tops and potted plants were always drawn. A potted plant now needs a flower pot first, and tall flowers and doors need their own item.
- fix — **A patterned banner with a name or description was not taken from the inventory.** Easy Place only picked a banner that matched the schematic exactly, so a banner with the right pattern but a custom name stayed in the backpack and nothing was placed. Now any banner with the right pattern is used. The same goes for decorated pots and heads.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.2 — 2026-10-08

Minecraft 26.3

- fix — **Freezes when opening and closing chests.** The mod saved its whole chest index to disk right in the game thread every time you opened or closed a chest, even with storage search turned off and even when nothing changed. The index grows with every chest you open, so the freeze grew too. Now the file is written in the background and only when something actually changed.
- fix — **Item tooltips in containers are on top of the panel again.** With a chest or inventory open, the material panel covered the tooltip of the item under the cursor. Now the panel is drawn under the tooltip and under the item you carry with the mouse.
- fix — **Plants over an empty flower pot.** The hologram of the plant the schematic wants in a pot was drawn as a separate block next to the pot: a whole cactus block, or a full-size flower shifted to the side. Now the plant is drawn inside the pot, at the size and place it will have once planted.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.1 — 2026-10-08

Minecraft 26.3

#### New: table style before export
Excel, Google Sheets and the team sheet now ask how the table should look before exporting. Two styles, each shown as a small preview of the sheet:
- **Light grey** (new default): grey surfaces with violet and gold accents.
- **Dark violet**: the dark theme of the picture card.

Click a style, then "Export" (or just press Enter). The choice is remembered, so next time two Enters are enough. The same setting is under "Table style" in the Schematics settings. For the team sheet, copy the script again so it picks up the style.

#### New: holograms only for blocks you have
A new toggle in the Highlight tab, "Only blocks from inventory": the schematic shows holograms only for blocks whose item is in your inventory right now. It works inside the current layer and the Zone Focus zone, and the Ctrl+B check still reports everything. You can also bind a key to it.

#### New: the panel goes to the right of the chest
While a chest or inventory is open, the material panel now sits to the right of the window by default. Prefer the left side? Turn off "Right of the window" in the HUD tab. If one side is too tight, the panel uses the other.

The mod's settings screen now opens full-screen by default for new installs.

#### Fixes
- fix — **Chest search marked the wrong chests.** Opening a chest could save its contents onto another chest that you had clicked a moment before (a locked chest, a click eaten by Easy Place, or a double click). Marks then showed blocks where there were none, and disappeared or came back as you reopened chests. Each chest now records only its own contents. Wrong records fix themselves the next time you open those chests.
- fix — **Flower pots.** An empty pot where the schematic wants a pot with a flower no longer counts as a wrong block: the flower stays in the material list, its hologram is shown above the pot, and the pot is no longer outlined red.
- fix — **Redstone dust dots.** Easy Place placed single redstone dust as a cross even when the schematic had a dot. A cross powers the blocks around it and a dot does not, so circuits could behave differently. The dot is now made right after placing.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 1.0.0 — 2026-10-07

Minecraft 26.3

#### New: the Schematics tab
Everything about your schematics in one place, right inside Material HUD. Open it from the "Schematics ›" tab in the settings, or with the "Material HUD" button in Litematica's main menu.

- **Library.** Browse your schematics folder, search, sort, see thumbnails and details (size, block count, author). Drag a schematic file into the window to add it.
- **3D preview.** Look at a schematic with real blocks before you place it: isometric, top or front view, or cut it by height. Huge schematics are drawn in a simpler way to keep the game fast. If you have enough memory, the new "Schematic display → Quality" setting draws real blocks for them too.

- **Placing.** "Place here" puts the schematic in front of you and shows it from above. Drag it with the mouse, rotate, mirror, drop it to the ground, snap it to the chunk grid, or nudge it with the arrows and the − / + buttons. You can also grab a corner of the hologram to lift or lower it. Made a mistake? Ctrl+Z.

- **Placements.** All schematics placed in your world in one list: select, move, hide or remove them.
- **Materials.** A table of everything you need: how many, how many shulker boxes and stacks, what is already in your inventory and chests, what is still missing. Counts match the HUD.

#### New: replace a block in a schematic
Don't like a block in the schematic? Click its name in Materials and pick another one, for example spruce planks instead of oak. Search by name, similar blocks come first. All such blocks change in the schematic itself, not only in the list: in the holograms too, and Easy Place will place the new block. Direction, slab half and similar properties are kept. Your schematic file is not changed, the replacement is remembered after a restart, and one click brings the original block back.

#### New: export tables
Send the material list wherever your team works:
- **Excel**: a ready "Collection sheet". Each player picks their name from a list and marks what they have collected, and a chart shows who did how much.
- **Google Sheets**, or straight into your team's shared sheet.
- **CSV**, **Discord** (split into messages), a **picture** and a **list for Litematica**.

Files are named after the schematic, nothing gets overwritten, and a button opens the exports folder.

#### New: trash and deleting schematics
Delete a schematic right in the Library (right-click, or the Delete key). It goes to the new Trash tab and stays there for 30 days. Restore it with one click, or delete it for good. If the schematic is placed in your world, the game warns you first.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.25 — 2026-10-05

Minecraft 26.3

#### Fixes
- **Observers, pistons, dispensers, droppers and barrels now face the way the schematic says.** Easy Place turned the player for them, but the server reads these blocks' facing from the head, which catches up with a new angle only on the next server tick — so they were placed facing wherever you were actually looking. The mod now gives the server that tick before clicking. Only cells you look at from the wrong side wait (a couple of ticks); the next blocks with the same angle go without delay. Works with *Pose one tick ahead* on or off.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.24 — 2026-10-03

Minecraft 26.3

#### New
- **Panel beside an open container.** With a chest, barrel, shulker box or your inventory open, the material list moves next to the container window — to its left, or to its right when the left side is tight. With little room it shrinks a bit, and it never covers the window, the recipe book or the effects column. Toggle *Beside an open container* on the HUD tab, on by default.
- **Wider settings and a full-screen option.** The settings panel grows to fit every tab name (up to two thirds of the window); *Full-screen settings* (HUD tab → Settings screen) stretches it over the whole window.
- **Esc unbinds a hotkey.** While capturing a key, Esc leaves it unset; a second click on the field brings the previous key back, the reset button gives the default.

#### Fixes
- The search icon in the settings header is a gold magnifier aligned with the text, and the hint disappears once you click the field.

#### 📦 You need

Minecraft 26.3 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.23 — 2026-10-01

Minecraft 26.3

#### New: entities from the schematic
- **Armor stands, cushions, item frames, paintings, end crystals, minecarts and boats** now appear in the material list and are counted correctly — the cushion color, the item inside a frame and its rotation are checked too.
- **Easy Place places them:** look at the entity's ghost and press your Easy Place key. Item frames also get their item and rotation.
- Paintings: the game picks the picture by itself, so it may differ from the schematic (the list then shows it as wrong). Boats are counted but not placed.

#### New: finishing plants
- Easy Place **trims vine tips with shears** so they stop growing, **adds glow berries with bone meal** and **grows shelf mushrooms**. Keep shears and bone meal in your inventory.

#### New: powered shelves
- **Powered shelves** (the solid panel look) are filled from the schematic too: the mod lays out your hotbar and swaps it into the shelves in one click.
- Unpowered shelves now get **exactly one item per slot** instead of your whole stack.

#### Fixes
- **Glow berries, weeping/twisting vines and kelp were counted as one item per column** — now every block counts.
- Vines count per face; kelp under water shows as missing instead of wrong.
- Easier to aim at thin vine ghosts — build a vine column just by looking at it.

Two new settings, both on by default: **Count entities** (HUD tab) and **Place entities** (Easy Place tab).

## 0.0.22 — 2026-09-30

Minecraft 26.3, 26.2

- **Ready for newer Litematica.** Litematica 0.29.1 (26.3) added three entity maps to `MaterialListUtils.getMaterialList` and removed the old overload, which crashed the 26.3 build. 26.2 (0.28.x) is not affected, but the call goes through the same `core/MaterialListCompat` bridge, so a backport to 0.28.x will not crash the HUD.

Everything else, including how the banner rows count your inventory, is the same as 0.0.21 (the slab completion is still out). The number 0.0.22 is reused: the earlier 0.0.22 was withdrawn on 22.09.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.21 — 2026-09-22

Minecraft 26.3, 26.2

Built from 0.0.20 (16.09). In: the list survives a dimension change (toggle "Keep the list across dimensions"), banner patterns and pot sherds are visible in the list (one row per pattern, exact-match inventory count), a filled shulker box can be placed with "Schematic only" on, and the mod says once per cell when a banner with a specific pattern is missing. Not in: completing the second half of a slab — pulled until verified separately. The earlier 0.0.21 and 0.0.22 were withdrawn; this 0.0.21 replaces them.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.20 — 2026-09-16

Minecraft 26.2

Bug Fixes

## 0.0.19 — 2026-09-13

Minecraft 26.2

- **Easy Place no longer drops a spare block one cell up.** The solver compares against the schematic only on properties a click can set and forgives the ones the surroundings decide: stair shape, `snowy` on grass, `distance` and `persistent` on leaves, fence connections. The "is there work here" test read any difference as work, so an already-placed stair whose neighbour was still missing looked unfinished: the mod lifted Litematica's two-second hold, the click landed on an occupied cell, and vanilla placement pushed it one cell past the face, usually upwards. 110 block types were affected: 64 stairs, 12 kinds of leaves, three soils and odds and ends. A cell whose only difference lies beyond what placement can set now counts as done, and a second guard cancels any automated click into a cell that already holds what the schematic asks for. Candles, sea pickles and snow layers still count as work.
- **The placement rate now covers state repairs too.** Finishing a door, trapdoor, candle, repeater or shelf ran before "blocks per second" and, in a tick where a placement had already gone out, added a second interaction and another pair of rotation packets, exactly what a server-side timer anticheat watches. Repairs and placements now share one budget: one action per interval.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.18 — 2026-09-02

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

- **Built-in Zone Focus module removed** — it lives on as the standalone [Litematica Zone Focus](https://modrinth.com/mod/litematica-zone-focus) mod. Install it if you used zones: the two mods work together exactly as before (zone-scoped counting, verification and search across the zone, the settings tab), and your zones are kept.
- **Five toggles removed — their behaviour is now always on:** "Open doors, set levers", "Fill shelves", "Cycle by clicking" (was off by default), "Page inside containers", "Count with the panel hidden".

#### Fixed

- **Easy Place no longer places a spare fence on top of the one it just placed** (same for walls, panes, bars and redstone wire). A placed block that differs from the schematic only by its neighbour connections now counts as done, and a click displaced off an occupied cell into a cell the schematic leaves empty is cancelled.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.17 — 2026-08-31

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

- **Zone clipping works again when the standalone Litematica Zone Focus mod is installed.** Material HUD carries a built-in copy of Zone Focus which correctly goes dormant when the standalone mod is present — but it still claimed the render hooks, and while dormant it filtered nothing. Schematic blocks, block entities, entities, the schematic raytrace and verifier mismatch markers stopped being limited to the active zone. The dormant module now leaves those hooks to the standalone mod.
- **Easy Place: a skipped cell is no longer silent.** With "Skip what would go in wrong" enabled, the mod cancels the click when it cannot place the block in the orientation the schematic asks for — most often an orientable block such as a log. Litematica counts the cell as handled either way and holds it for two seconds, so from the outside it looked as if the mod had simply stopped placing there. It now says so in chat, once per cell, and the reason goes to "Easy Place debug".

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.16 — 2026-08-30

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

- **The "Mark the zone" button in the inventory no longer hides under the effects panel.** Since 26.x the game draws active effects to the right of the inventory window — exactly where the button used to sit.
- **Its spot is recalculated every frame** instead of once when the screen opens, so a new effect, an opened recipe book or a GUI scale change are picked up immediately.
- **Order of preference:** right of the window, level with its top → left when effects are active → right below the effects panel when the recipe book occupies the left → below the window or against the screen edge on cramped resolutions. In creative the spot above the window is skipped: the tab row lives there.
- **Buttons other mods add to that screen are taken into account** — it will not sit on top of them.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.15 — 2026-08-29

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

- **Easy Place no longer sends bursts of clicks.** Placement speed is paced in client ticks instead of wall-clock milliseconds, so at most one automatic click leaves per tick at any "blocks per second" setting — server timer anticheats stop seeing packet bursts. Multi-step blocks (repeater delay, comparator mode, note block pitch) are stepped one press per pass.
- **The mod's button on Litematica's Render Layers screen** no longer overlaps the new "All" tab added in Litematica 0.28.6. The tab row is now measured from the screen itself, so the layout is right on new and older Litematica alike.

#### ✨ The Zone Focus tab is now the single home for zone settings

With the standalone **Litematica Zone Focus** installed, this tab used to hide half of itself. Now it shows everything:

- **Module toggle** — it edits the standalone mod's own setting, so it is one switch, not two.
- **Zone actions** — split into zones, one zone per sub-region, zone from Litematica's selection, zone list, clear, mark with the mouse — all routed to that mod's engine.
- **"Zone Focus settings..."** — the way into the standalone mod's own screen, where its zone verification and its hotkeys live.
- The **"Zones" button is gone** from the settings header: it opened a screen that no longer exists.

Without the standalone mod nothing changes — the built-in module works as before.

#### 📦 You need

Minecraft 26.2 · Fabric Loader · Fabric API · malilib · Litematica · Java 25

## 0.0.14 — 2026-08-20

Minecraft 26.2

**Zone Focus** splits a placed schematic into zones so you can build it piece by piece. It lives as Material HUD's third built-in module, next to Ghost Alpha and Easy Place, on a tab of its own.

- **Off by default.** One toggle on the new Zone Focus tab turns it on; all keybinds ship unbound.
- **Every zone action lives on the tab**: split into a grid (by zone count or by zone size), one zone per sub-region, a zone from your Litematica selection, the zone list with progress, clear. An action that can't run right now is greyed out with the reason.
- **Materials are counted for the active zone**, and Litematica layers keep working inside it — you scroll layers within the zone as usual (or count the whole zone at once, there's a toggle). Storage search can cover the whole zone too.
- **Everything outside the zone is simply not rendered**: no geometry is built for it at all, so a huge schematic stops weighing on FPS while you build its piece.
- **Mark a zone with the mouse**: hold LMB and drag a box right in the world; the scroll wheel moves a face. There's a slot-like button next to your inventory for it.
- **The split screen shows a top-down diagram**: it repeats the actual shape of the schematic and draws the cut lines and the first zone in the same colours you see in the world. Numbers can now be typed in — click a number, type, Enter.
- **No duplicated settings.** Zone blocks are checked by Material HUD's usual block check and chests are found by its usual storage search — both simply follow the active zone.
- **Plays nice with the standalone mod.** If the separate Litematica Zone Focus is installed, it keeps running the engine, and the tab here edits its settings — the values are the same on both screens.

#### In action

#### 📦 You need

Minecraft 26.2 · Fabric Loader 0.18.2+ · Fabric API · malilib · Litematica · Java 25

## 0.0.13 — 2026-08-16

Minecraft 26.2

New icon

## 0.0.12 — 2026-08-14

Minecraft 26.2

- **fixed** — Rails now land in the exact orientation the schematic shows — straight lines, turns and slopes, all four rail types.
- **fixed** — Rails no longer get skipped or misplaced while waiting for neighbours; no more permanent holes in the track.
- **fixed** — Double chests: the second half no longer stays a single chest. It's placed with a sneak click on the first chest — reliable on servers, all copper variants included.

#### ✨ New

- **new** — Levers are switched to match the schematic — right after placement or when you aim at one set wrong. Toggle: "Open doors, set levers".

## 0.0.11 — 2026-08-13

Minecraft 26.2

- **fixed** — Crash (`ArrayIndexOutOfBoundsException`) while counting materials on
  schematics whose declared region size is larger than the actual block container.
  The counter walked past the end of the schematic data instead of stopping at its
  edge; such cells are now skipped, the way Litematica itself handles them.

#### 📦 You need

Minecraft 26.2 · Fabric Loader 0.18.2+ · Fabric API · malilib · Litematica · Java 25

## 0.0.10 — 2026-08-12

Minecraft 26.2

Material HUD 0.0.10 - EasyPlace update

#### ✨ New

- **Finishing blocks with tools.** Copper is de-oxidized with an axe and waxed with a honeycomb, dirt becomes farmland with a hoe and a path with a shovel, a candle lands on its cake. Where survival has no item at all (candle cake, farmland, path), the base block goes down first — but only if the finishing tool is in your inventory.
- **Stripped logs.** No stripped log in your chests? The mod places a plain one and strips it with an axe from your inventory. If you have the stripped one, it places that.
- **Shelf filling.** Chiseled bookshelves and item shelves are filled to match the schematic: books and items go into their slots with clicks, the way a player does it. A wrong item on a shelf is swapped out in one click.
- **"Blocks per second"** — placement speed as one simple slider (default 10). Anticheat complaining? Set it to 5.
- **"Never turn the player"** and **"Treat the server as vanilla"** — for servers with an anticheat: they remove the camera snaps and the "impossible" clicks that get you kicked.
- **"Schematic only"** — Easy Place can no longer put a stray block inside the schematic (that random extra fence). If something you need stops placing, turn it off.
- **Copper golem poses.** A statue is clicked with an empty hand until it matches the schematic pose (sitting, running, star).
- **"Easy Place debug"** — tells you in chat why a block did not place. Handy when something is not working.
- Fewer settings: everything that should always work now just works — no toggles.

#### 🔧 Fixed

- **fixed** — Flowers, grass, saplings, lichen now place by aiming at their cell — no need to hit the thin stem.
- **fixed** — Glow berries, vines, kelp, hanging moss finally place. A vine can be grown by aiming anywhere along its ghost.
- **fixed** — Double chests finally build. The first half goes down as a single chest and vanilla merges the pair the moment the second half lands. All 12 chests: regular, trapped and the copper ones. Before, the pair never even started.
- **fixed** — Double slabs no longer stay single. The mod sends the second click itself, aimed at the slab's real surface — all 68 slab blocks.
- **fixed** — Signs no longer pop the edit screen: a freshly placed schematic sign gets its text straight from the schematic, no editor window on every signpost. Clicking an already-written sign still opens the editor, the vanilla way.
- **fixed** — Doors and trapdoors open/close to match the schematic right away instead of staying however they landed.
- **fixed** — Lily pads and frogspawn place outside the schematic again. With Easy Place on RMB they used to be blocked everywhere in the world.
- **fixed** — `U` and `Ctrl+U` work inside an open chest — no need to close it to toggle or clear the search.
- **fixed** — Storage search no longer switches itself off when a page is collected: turn the page and the chest marks are back.
- **fixed** — Search marks no longer linger from an unloaded schematic — remove the schematic and the chest marks go out on their own.
- **fixed** — Server confirmation is read from the packet number instead of a 300 ms timer: no more vine columns growing past the schematic or extra candles on a laggy connection — and no idle waiting on a fast one.
- **fixed** — A cell the server keeps refusing is dropped after six confirmed refusals, with one chat message saying where and why — instead of being clicked every two seconds forever.
- **fixed** — Lanterns no longer stand upright where the schematic wants them hanging: the cell waits until its ceiling is built.

## 0.0.9 — 2026-08-10

Minecraft 26.2

#### 🪴 Potted plants

A potted plant is two blocks in one cell — an empty pot, and a plant put into it
afterwards. Easy Place could build neither half.

- **The pot goes down first.** A potted plant has no item of its own, so Litematica
  asked for the *plant*: you got a dandelion in the ground instead of a pot. The empty
  pot is now placed first.
- **A pot that already stands gets filled.** An occupied cell used to kill the position
  outright; now the next click puts the plant in — from your hand, offhand, hotbar or
  inventory.
- Sent **without sneaking**, so the flower goes *into* the pot, not on top of it. Server
  confirmation is awaited between the two clicks. Every pot variant, vanilla and modded.
- New toggle in **Easy Place**: **Pot the plants** *(on)*. Material list unchanged.

#### 🖱️ Automated clicks

The mod's own clicks on blocks that already stand — flint and steel, bucket, bare hand,
plant into a pot — no longer go back through placement analysis. Their position, face,
item and angle are already worked out; re-deciding them could only cancel a click that
was correct.

## 0.0.8 — 2026-08-10

Minecraft 26.2

EasyPlace

🔧 Fixed

- Patterned banners are no longer placed at random. The pattern lives in the item, not in the block, so Easy Place could only tell banners apart by colour: out of three white banners with different patterns you got whichever came first. The mod now takes exactly the banner the schematic asks for.
- No banner with the right pattern in your inventory — the spot is skipped instead of being filled with the wrong one.
- A renamed banner with the same pattern still works.
- Same fix for decorated pots and player heads — their differences live in the item too.

Everything else is as in 0.0.7.

## 0.0.7 — 2026-08-10

Minecraft 26.2

#### 🌫️ Ghost Alpha

Built-in module with its own settings tab. **Ghost transparency** runs from 0% (the usual solid ghosts) to 100% (ghosts gone, schematic still working) — shared with Litematica's own setting and applied in the same frame.

<details>
<summary><b>Rest of the settings</b></summary>

- **Inner sides** — also draw the faces between neighbouring ghosts. Off, a see-through wall reads as one shell instead of a stack of boxes.
- **Lean inner sides** (on) — inner faces only where two different blocks meet. Same picture as Litematica's stock mode, but megabytes of video memory instead of gigabytes on a large schematic.
- **Sort by distance** — overlapping ghosts blend in the right order (costs a few frames).
- Got the standalone Ghost Alpha mod? The module stands down, that mod owns the settings, nothing is duplicated.

</details>

#### 🧱 Easy Place

Built-in module with its own settings tab, fixing the blocks Litematica's Easy Place has always got wrong. Master switch **Fix Easy Place** (on) — off, Litematica places exactly as before.

<details>
<summary><b>What it fixes</b></summary>

- **Match the schematic state** (on) — picks the face, hit spot, look angle and sneak state that reproduce exactly the state the schematic asks for: facing, axis, slab and stair half, door hinge, bell attachment, stair side, all 16 rotations of signs and skulls.
- Sneaking goes out as a real input packet, so blocks land flush against chests, furnaces and doors instead of opening them.
- **Do not overshoot the count** (on) — candles, sea pickles, turtle eggs, pink petals, leaf litter and now snow layers get exactly as many clicks as the schematic asks for, and the next click waits for the server to confirm.
- **Turn for the right facing** (on) — petals, leaf litter and grindstones take their facing from where you look, so the mod turns you for the click and turns back right after.
- Grindstones and other attachable blocks go up in mid-air, in the orientation the schematic asks for. Levers and buttons genuinely need support, so those wait until it exists.
- **Aim at thin blocks in the air** (on) — candles, chains and hanging signs are targeted by their whole block, so you can place them pointing at empty space instead of a two-pixel outline.
- **Light and put out** (on) — flint and steel or a fire charge lights candles, candle cakes and campfires, a shovel puts a campfire out, a bare hand snuffs a candle.
- **Waterlog** (on) — a water bucket fills the block, an empty bucket drains it.
- **Open doors and trapdoors** (on) — doors, trapdoors and fence gates the schematic wants open get one bare right click.
- **Skip what would go in wrong** (on) — if no click can give the state the schematic asks for, usually because the block it must attach to is not built yet, the position is skipped instead of placed wrong.
- **Do not fill shelves** (on) — automated clicks on a shelf go through as sneaking, so the block is placed and nothing is dropped into the shelf.
- **Fill blocks** (off) — glowstone into a respawn anchor, an eye of ender into an end portal frame, water into a cauldron. Off by default, it spends items.
- **Cycle by clicking** (off) — repeater delay, comparator mode, daylight detector and note block are stepped one click at a time until they match.
- Laggy server? Raise **Wait for confirmation, ms**.
- Running third-party EasyPlaceFix? Its master toggle is held off while our module is on and Material HUD does all the fixes, so grindstones stop landing sideways or one cell above. Switch our module off with its own toggle and EasyPlaceFix is re-enabled exactly as it was, with a chat notice both ways.

</details>

#### 🗄️ Shelves with items — new check

With the block check (Ctrl+B) on, **Shelves with items** (off) marks shelves holding items green and filled, so you see at a glance where resources are lying. The client knows a shelf's contents without opening it, so the search is instant and, unlike container search, does not need you to visit each one. Radius and marker cap are shared with the block check, and **Also outline empty shelves** (off) puts a thin outline on the empty ones.

#### 🔧 Fixed

- Counting no longer stops together with the hidden panel (Y) — the numbers are right the moment you show it. The old behaviour stays as **Count with the panel hidden** (on).
- The reset confirmation no longer wipes your settings when you click No.

<details>
<summary><b>Interface fixes</b></summary>

- Settings tabs never wrap to a second row: padding shrinks, then labels are ellipsised with the full label in the tooltip, then the strip scrolls. The changed-settings dot no longer pushes the next tab out, and the tile widens itself to fit the tab row.
- Section notes no longer spill out of the tile — the title carries a **?** and the note opens as a tooltip, in full. No more Format Error in labels and tooltips.
- Add-on buttons no longer vanish in a narrow window (a **...** list stays behind), Back no longer shrinks to zero width, and the button on Litematica's screens no longer covers its search bar — it is now an icon square with a hover label, in the tab row.
- Keybinds: the button shows the keys as you press them, Escape without typing restores the previous binding (also on tab switch and on closing the screen), and capture no longer breaks after the first key.
- Space in the search box no longer toggles the focused setting, and searching no longer overwrites the tab's remembered scroll position.

</details>

#### 📦 Requirements

Minecraft 26.2 · Fabric Loader 0.18.2+ · Fabric API · malilib · Litematica · Java 25

## 0.0.6 — 2026-08-09

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

**Ctrl + B tells you what is wrong with what you have already built.** The mod compares the schematic with the real world and draws a coloured box around every block that does not match — missing, wrong block, wrong state, extra. Press it again to clear.

#### Why is mine better than the Litematica verifier?

|  | Litematica's verifier | **Ctrl + B** |
|---|---|---|
| **Start** | placement GUI → Verifier → Start | one keybind, no screen |
| **Scope** | the whole placement | what the panel counts — your current layers, or the **Zone Focus** zone |
| **Updates** | re-run the scan | **live** — the moment you place or break a block |
| **Result** | a list in a GUI + overlay | outlines in the world + a colour-coded chat summary |

|  |  |
|---|---|
| ![Before](https://cdn.modrinth.com/data/cached_images/60d53fe016acaa4c0db68abd2fa45ce9b8d90e77.jpeg) | ![After](https://cdn.modrinth.com/data/cached_images/2a08a0f8891f9914c953d75a0b1ddf97659edf61.jpeg) |
| **Before** — spot the mistakes yourself | **After** — Ctrl + B marks every one |

Both can run at the same time without conflicts.

| Colour | Meaning |
|---|---|
| 🟥 Red | missing block |
| 🟧 Orange | wrong block |
| 🟨 Yellow | wrong state |
| 🟦 Blue | extra block |

- **New** — markers are **live**: they appear and vanish as you place or break, and an area returning into render distance re-checks itself.
- **New** — the check follows **what the panel counts** — your layer selection, or the zone when **Zone Focus** owns the counting area. No conflicts with Zone Focus's own verification.
- **New** — a **Verification** settings tab: master switch, the four categories, see-through, box fill, draw range, box limit.

#### 🐛 Fix — chests marked for items they do not contain

Contents are remembered **per block position**, and several paths wrote the wrong ones — or wrote them where no reopening could ever correct them:

- **Fix** — a screen that was **not** the chest you clicked (your inventory, crafting table, furnace, a mount's inventory, a chest minecart or boat) got recorded as that chest's contents;
- **Fix** — a click that opened nothing (sneak-placing against a chest, a blocked or protected chest) still armed the recording for 15 s → the window is now **3 s**, and such clicks no longer arm it at all;
- **Fix** — two containers opened in quick succession could **swap** their contents;
- **Fix** — after a double chest was taken apart and rebuilt, the snapshot stranded on the other half stayed visible **forever** — every later opening wrote to a different key;
- **Fix** — an item-frame label kept a chest glowing for an item that had run out;
- **Fix** — blocks that only *look* like containers (crafter, chiseled bookshelf, jukebox, decorated pot, campfire, lectern) could carry a mark **nothing** could clear.

> **A mark is now shown only if opening that very container would overwrite it** — anything wrong heals itself the next time you open the chest, and leftovers from older versions are cleaned up automatically.

⚠️ **Known limitation** — on servers where a plugin replaces a chest's screen with its own (shops, crates, protection menus), that screen is indistinguishable from a real chest for the client, so its items may still be recorded. Deleting `config/layerlist_storage.json` clears such records.

#### Changed — chat messages are colour-coded

- **Changed** — every line starts with a `»` mark in the mod's blue — messages no longer blend into each other or into server chat;
- **Changed** — the verification summary paints *missing* 🟥, *wrong block* 🟧, *wrong state* 🟨, *extra* 🟦 — a category at zero stays grey;
- **Changed** — the storage search lists block names in **exactly** the colours of their diamonds in the world and their stripes in the panel;
- **Changed** — on is green, off is grey, anything needing attention is amber.

## 0.0.5 — 2026-08-08

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

- Build progress is now remembered. A chunk you have visited keeps its counted progress when it leaves render distance — and survives leaving the world or server. The HUD no longer resets to "not built" on low render distance or after a rejoin. New HUD line: "N chunks beyond render distance — using saved progress"; the old "counted as not built" line now only covers chunks you never visited. Saved progress lives in config/layerlist/verify-cache/ (one file per world and dimension), is refreshed the moment a chunk loads again, and is tied to the exact placement and layer selection — a moved schematic never picks up stale numbers.
- Fixed: closing the game straight from a world no longer loses the last seconds of saved progress.
- Fixed: rebinding hotkeys takes effect immediately — previously a newly assigned key stayed dead until restart.
- New: mouse buttons can be bound — any button except the left one, recorded just like keyboard keys.
- Fixed: the "No schematic loaded" warning no longer lies — any enabled placement now counts, not only the one selected in Litematica.
- Fixed: typing in the mod switcher's dropdown filter works on the "Move HUD" screen.
- Fixed: no more empty "Default:" line in tooltips of button rows.

## 0.0.3 — 2026-08-04

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

**An important changes**

- The material list is counted from the schematic file, not from what is drawn around you. A schematic larger than your render distance used to give truncated numbers; now every block of the layer, range or zone is counted however far it reaches.
- The world is still compared where it is loaded, so "built / not built" is exact nearby. Blocks beyond the render distance cannot be checked and count as not built — the line under the list says how many chunks that is.

**Visuals**

- New: "Mark colors from blocks" (off) in the Highlight tab. On — a mark takes the color of the block itself, as before. Off — the mod's bright palette. Switching recolors the current search right away.

<details>
<summary>Simple Colors</summary>

</details>

<details>
<summary>Based on the item’s colour </summary>

</details>

## 0.0.2 — 2026-08-03

Minecraft 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11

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

## 0.0.1 — 2026-07-28

Minecraft 26.2

Initial release for Minecraft 26.2 (Fabric).

Requires Litematica and MaLiLib (built against 0.28.4 and 0.29.3) plus Fabric API. Client-side only.▎

