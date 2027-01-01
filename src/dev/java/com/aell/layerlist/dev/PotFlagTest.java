package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.easyplace.ItemData;
import com.aell.layerlist.hud.TransferButton;
import com.aell.layerlist.storage.StorageSearch;
import com.aell.layerlist.verify.LayerVerifier;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.EasyPlaceProtocol;
import fi.dy.masa.litematica.util.WorldUtils;
import fi.dy.masa.malilib.util.LayerMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Режим {@code potflag} (жалоба 05.12.2026): флаги и вазы.
 *
 * <p>Схема в ряд: обычный чёрный флаг, чёрный флаг с крестом, три обычные вазы, записанные по-разному (без данных о
 * сторонах; «четыре кирпича»; без данных, но с содержимым), и ваза с черепком. Шесть сундуков: простые чёрные флаги,
 * чёрные флаги с чужим узором, чёрные флаги с крестом, обычные вазы (обоих видов записи), вазы с нужным черепком
 * вперемешку с чужим, и сундук только с чужим — флаги с чужим узором и вазы с чужим черепком.
 *
 * <p>Проверяется: обычные вазы — одна строка списка; подсветка сундуков — только с точно тем предметом; автонабор
 * берёт ровно нехватку и ничего не возвращает; Easy Place ставит обычную вазу предметом «из верстака» в клетку любой
 * записи и не подбирает под неё поворот («Не поворачивать игрока» включено), вазу с черепком ставит с поворотом схемы;
 * список и проверка Ctrl+B считают обычную вазу с другим поворотом построенной.
 */
@Environment(EnvType.CLIENT)
public final class PotFlagTest implements CovJob
{
    private static final BlockPos REF = new BlockPos(1500, 100, 0);
    private static final BlockPos TARGET = new BlockPos(1500, 100, 14);
    private static final String CROSS = "[{pattern:\"minecraft:cross\",color:\"white\"}]";
    private static final String STRIPE = "[{pattern:\"minecraft:stripe_top\",color:\"red\"}]";
    // До 26.3 стороны вазы — список из четырёх id (сзади, слева, справа, спереди), а не запись по сторонам
    private static final String BRICKS = "\"minecraft:brick\",\"minecraft:brick\",\"minecraft:brick\"";
    private static final String ANGLER = "[\"minecraft:angler_pottery_sherd\"," + BRICKS + "]";
    private static final String ANGLER_SHORT = "[\"minecraft:angler_pottery_sherd\"]";
    private static final String ARCHER = "[\"minecraft:archer_pottery_sherd\"," + BRICKS + "]";
    private static final String ALL_BRICK = "[\"minecraft:brick\"," + BRICKS + "]";
    /** Клетки схемы: x вдоль ряда. */
    private static final int X_BANNER = 1, X_CROSS = 2, X_POT_EMPTY = 3, X_POT_BRICK = 4, X_POT_ANGLER = 5, X_POT_FULL = 6;
    private static final String[] CHEST_NAMES = {"простые флаги", "флаги с чужим узором", "флаги с крестом",
            "обычные вазы", "вазы с нужным и чужим черепком", "только чужое"};

    private int stage;
    private int chest;
    private int arrived = -1;
    private int attempts;
    private long nextAt;
    private long started;
    private boolean failed;
    private int lastPots = -1;
    private int givenBack;
    private boolean sampling;
    private SchematicPlacement placement;
    private final boolean[] saved = new boolean[8];
    /** Прежние значения тех же опций у Easy Place Fix+ ({@code null} — мода в прогоне нет). */
    private Boolean epfNoTurn;
    private Boolean epfSkipWrong;

    @Override
    public String name()
    {
        return "potflag (флаги и вазы: подсветка сундуков, автонабор, Easy Place)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        MinecraftServer server = mc.getSingleplayerServer();

        if (server == null || mc.player == null)
        {
            return false;
        }

        for (SchematicPlacement old : new ArrayList<>(DataManager.getSchematicPlacementManager().getAllSchematicsPlacements()))
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(old);
        }

        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        StorageSearch.getInstance().clear();

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "forceload add 1490 -10 1520 30");
            command(server, "time set noon");
            command(server, "weather clear");

            for (BlockPos o : new BlockPos[]{REF, TARGET})
            {
                command(server, fill(o, -3, -1, -3, 14, -1, 12, "minecraft:stone"));
                command(server, fill(o, -3, 0, -3, 14, 5, 12, "minecraft:air"));
                // Свет сверху: в свежем пустом мире соседний чанк стенда остаётся без света неба, вазы в нём чёрные на снимках
                command(server, fill(o, -3, 3, -3, 14, 3, 12, "minecraft:light[level=15]"));
            }

            command(server, set(REF, X_BANNER, "minecraft:black_banner[rotation=8]"));
            command(server, set(REF, X_CROSS, "minecraft:black_banner[rotation=8]{patterns:" + CROSS + "}"));
            command(server, set(REF, X_POT_EMPTY, "minecraft:decorated_pot[facing=north]"));
            command(server, set(REF, X_POT_BRICK, "minecraft:decorated_pot[facing=east]{sherds:" + ALL_BRICK + "}"));
            command(server, set(REF, X_POT_ANGLER, "minecraft:decorated_pot[facing=south]{sherds:" + ANGLER + "}"));
            command(server, set(REF, X_POT_FULL, "minecraft:decorated_pot[facing=west]{item:{id:\"minecraft:stone\",count:5}}"));
            command(server, "tp @a " + (REF.getX() + 3.5D) + " " + REF.getY() + " " + (REF.getZ() + 5.5D) + " 180 20");
        });

        this.nextAt = Util.getMillis() + 3000L;
        return true;
    }

    @Override
    public boolean waiting()
    {
        return ! this.sampling && Util.getMillis() < this.nextAt;
    }

    @Override
    public boolean step(Minecraft mc)
    {
        long now = Util.getMillis();

        // Пока идёт автонабор, каждый вызов смотрим, не убавилось ли ваз в рюкзаке: убавилось — мод вернул их в сундук
        if (this.sampling && mc.player != null)
        {
            int pots = pots(mc.player.getInventory(), null);

            if (this.lastPots >= 0 && pots < this.lastPots)
            {
                ++this.givenBack;
            }

            this.lastPots = pots;
        }

        if (now < this.nextAt || mc.player == null || mc.level == null)
        {
            return false;
        }

        MinecraftServer server = mc.getSingleplayerServer();
        long wait = 1000L;

        switch (this.stage)
        {
            case 0 ->
            {
                this.log("схема-образец в мире: " + this.describe(mc, REF));
                AreaSelection area = new AreaSelection();
                area.setName("dev-potflag");
                area.addSubRegionBox(new Box(REF, REF.offset(7, 0, 2), "main"), false);
                area.setExplicitOrigin(REF);
                LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area,
                        new LitematicaSchematic.SchematicSaveInfo(false, false, true, false), "dev", CovOut::log);
                this.placement = SchematicPlacement.createFor(schematic, TARGET, "dev-potflag", true, true);
                DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
                LayerListConfigs.HUD_ENABLED = true;
                this.saved[0] = LayerListConfigs.HUD_TRANSFER_AUTO.getBooleanValue();
                this.saved[1] = LayerListConfigs.HUD_TRANSFER_AUTO_CLOSE.getBooleanValue();
                this.saved[2] = LayerListConfigs.HUD_TRANSFER_INSTANT.getBooleanValue();
                this.saved[3] = LayerListConfigs.EP_NO_TURN.getBooleanValue();
                this.saved[4] = LayerListConfigs.EP_SKIP_WRONG.getBooleanValue();
                this.saved[5] = LayerListConfigs.EP_ENABLED.getBooleanValue();
                this.saved[6] = Configs.Generic.EASY_PLACE_MODE.getBooleanValue();
                this.saved[7] = LayerListConfigs.ONLY_MISSING.getBooleanValue();
                LayerListConfigs.ONLY_MISSING.setBooleanValue(false);
                LayerListConfigs.USE_STOCK.setBooleanValue(false);
                LayerListConfigs.SKIP_ITEMS_IN_INVENTORY.setBooleanValue(false);
                LayerListConfigs.COUNT_CHOSEN_CHESTS.setBooleanValue(false);
                LayerListConfigs.SEARCH_ALL_CHESTS.setBooleanValue(false);
                LayerListConfigs.HUD_TRANSFER_BUTTON.setBooleanValue(true);
                LayerListConfigs.HUD_TRANSFER_AUTO.setBooleanValue(false);
                LayerListConfigs.HUD_TRANSFER_INSTANT.setBooleanValue(true);
                LayerListConfigs.HUD_TRANSFER_AUTO_CLOSE.setBooleanValue(false);
                LayerCountManager.getInstance().markDirty();

                server.execute(() -> {
                    command(server, "gamemode survival @a");
                    command(server, "clear @a");
                    this.chest(server, 0, "{Slot:0b,id:\"minecraft:black_banner\",count:5}");
                    this.chest(server, 1, "{Slot:0b,id:\"minecraft:black_banner\",count:5,components:{\"minecraft:banner_patterns\":" + STRIPE + "}}");
                    this.chest(server, 2, "{Slot:0b,id:\"minecraft:black_banner\",count:5,components:{\"minecraft:banner_patterns\":" + CROSS + "}}");
                    this.chest(server, 3, "{Slot:0b,id:\"minecraft:decorated_pot\",count:8},"
                            + "{Slot:1b,id:\"minecraft:decorated_pot\",count:2,components:{\"minecraft:pot_decorations\":[]}}");
                    this.chest(server, 4, "{Slot:0b,id:\"minecraft:decorated_pot\",count:3,components:{\"minecraft:pot_decorations\":" + ARCHER + "}},"
                            + "{Slot:1b,id:\"minecraft:decorated_pot\",count:2,components:{\"minecraft:pot_decorations\":" + ANGLER + "}},"
                            + "{Slot:2b,id:\"minecraft:decorated_pot\",count:2,components:{\"minecraft:pot_decorations\":" + ANGLER_SHORT + "}}");
                    this.chest(server, 5, "{Slot:0b,id:\"minecraft:decorated_pot\",count:4,components:{\"minecraft:pot_decorations\":" + ARCHER + "}},"
                            + "{Slot:1b,id:\"minecraft:black_banner\",count:4,components:{\"minecraft:banner_patterns\":" + STRIPE + "}}");
                });
                wait = 4000L;
            }
            case 1 ->
            {
                Map<String, int[]> rows = this.rows();
                this.log("строки списка: " + show(rows));
                this.expect(rows, "black_banner", 1);
                this.expect(rows, "black_banner+cross", 1);
                this.expect(rows, "decorated_pot", 3);
                this.expect(rows, "decorated_pot+angler_pottery_sherd", 1);
                this.check("обычные вазы, записанные по-разному, — одна строка списка (всего строк ваз 2)",
                        rows.keySet().stream().filter(key -> key.startsWith("decorated_pot")).count() == 2, show(rows));

                // Только до 26.3: ключи вазы с черепком — те же, что писали версии до 1.0.48 (сторона без черепка «-»),
                // иначе прежние записи складов, замены и отключения с такой вазой перестали бы находиться
                ItemStack sherdPot = new ItemStack(Items.DECORATED_POT);
                sherdPot.set(DataComponents.POT_DECORATIONS, new net.minecraft.world.level.block.entity.PotDecorations(
                        Items.ANGLER_POTTERY_SHERD, Items.BRICK, Items.BRICK, Items.BRICK));
                String oldData = "d:minecraft:angler_pottery_sherd;d:-;d:-;d:-;";
                String oldId = "minecraft:decorated_pot#" + Integer.toHexString(oldData.hashCode()) + "." + oldData.length();
                String id = com.aell.layerlist.core.DataItems.dataId(sherdPot);
                this.check("ключ записи склада у вазы с черепком — как до 1.0.48", oldId.equals(id), id + " / ждали " + oldId);
                String itemKey = com.aell.layerlist.schematics.materials.ItemKeys.of(sherdPot);
                this.check("ключ строки у вазы с черепком — как до 1.0.48",
                        itemKey.contains("[sherds=minecraft:angler_pottery_sherd,-,-,-]"), itemKey);
                ItemStack brickPot = new ItemStack(Items.DECORATED_POT);
                brickPot.set(DataComponents.POT_DECORATIONS, new net.minecraft.world.level.block.entity.PotDecorations(
                        Items.BRICK, Items.BRICK, Items.BRICK, Items.BRICK));
                this.check("обычная ваза — без данных в ключах", com.aell.layerlist.core.DataItems.dataId(brickPot) == null
                        && ! com.aell.layerlist.schematics.materials.ItemKeys.of(brickPot).contains("sherds"),
                        com.aell.layerlist.core.DataItems.dataId(brickPot) + " / "
                                + com.aell.layerlist.schematics.materials.ItemKeys.of(brickPot));
                this.chest = 0;
            }
            case 2 ->
            {
                // Открыть и закрыть каждый сундук — мод запоминает содержимое
                if (mc.screen instanceof AbstractContainerScreen<?>)
                {
                    mc.player.closeContainer();
                    ++this.chest;
                    this.nextAt = now + 500L;
                    return false;
                }

                if (this.chest < CHEST_NAMES.length)
                {
                    if (this.arrived != this.chest)
                    {
                        this.arrived = this.chest;
                        this.go(server, this.chest);
                    }
                    else
                    {
                        this.open(mc, this.chest);
                    }

                    this.nextAt = now + 1200L;
                    return false;
                }

                this.arrived = -1;
                StorageSearch.getInstance().togglePage(LayerCountManager.getInstance().searchEntries());
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 25",
                        TARGET.getX() + 5.5D, TARGET.getY() + 2, TARGET.getZ() + 11.5D)));
                wait = 2500L;
            }
            case 3 ->
            {
                StorageSearch search = StorageSearch.getInstance();
                Map<BlockPos, List<Integer>> matches = search.getMatches();
                Integer banner = null, cross = null, pot = null, angler = null;

                for (MaterialListEntry entry : LayerCountManager.getInstance().getAllEntries())
                {
                    switch (key(entry.getStack()))
                    {
                        case "black_banner" -> banner = search.colorFor(entry.getStack());
                        case "black_banner+cross" -> cross = search.colorFor(entry.getStack());
                        case "decorated_pot" -> pot = search.colorFor(entry.getStack());
                        case "decorated_pot+angler_pottery_sherd" -> angler = search.colorFor(entry.getStack());
                        default -> { }
                    }
                }

                this.check("у каждой из четырёх строк свой цвет поиска", banner != null && cross != null && pot != null
                        && angler != null && new java.util.HashSet<>(List.of(banner, cross, pot, angler)).size() == 4,
                        "флаг " + banner + ", флаг с крестом " + cross + ", ваза " + pot + ", ваза с черепком " + angler);
                this.marked(matches, 0, banner);
                this.marked(matches, 1, null);
                this.marked(matches, 2, cross);
                this.marked(matches, 3, pot);
                this.marked(matches, 4, angler);
                this.marked(matches, 5, null);
                this.shot(mc, "подсветка сундуков");
            }
            case 4 ->
            {
                // Автонабор: сундук обычных ваз. Нужно 3; возвратов в сундук быть не должно
                if (this.arrived != 3)
                {
                    this.arrived = 3;
                    this.go(server, 3);
                    this.nextAt = now + 1500L;
                    return false;
                }

                LayerListConfigs.HUD_TRANSFER_AUTO.setBooleanValue(true);
                this.lastPots = -1;
                this.givenBack = 0;
                this.sampling = true;
                this.open(mc, 3);
                this.started = now;
                wait = 1500L;
            }
            case 5 ->
            {
                if (TransferButton.busy() && now - this.started < 15000L)
                {
                    this.nextAt = now + 50L;
                    return false;
                }

                long took = now - this.started;
                this.sampling = false;
                int plain = pots(mc.player.getInventory(), null);
                this.check("автонабор: обычных ваз взято ровно 3", plain == 3, "взято " + plain);
                this.check("автонабор: вазы в сундук не возвращались (нет «набрал — выложил»)", this.givenBack == 0,
                        "возвратов " + this.givenBack + ", перенос шёл " + took + " мс");
                this.log("автонабор обычных ваз: " + took + " мс, возвратов " + this.givenBack);
                this.shot(mc, "автонабор ваз");
                wait = 800L;
            }
            case 6 ->
            {
                if (this.arrived != 4)
                {
                    mc.player.closeContainer();
                    this.arrived = 4;
                    this.go(server, 4);
                    this.nextAt = now + 1500L;
                    return false;
                }

                this.open(mc, 4);
                this.started = now;
                wait = 1500L;
            }
            case 7 ->
            {
                if (TransferButton.busy() && now - this.started < 15000L)
                {
                    this.nextAt = now + 50L;
                    return false;
                }

                Inventory inv = mc.player.getInventory();
                int angler = pots(inv, Items.ANGLER_POTTERY_SHERD);
                int archer = pots(inv, Items.ARCHER_POTTERY_SHERD);
                this.check("автонабор: ваза с нужным черепком — 1, с чужим — 0", angler == 1 && archer == 0,
                        "с нужным " + angler + ", с чужим " + archer);
                this.check("автонабор: обычных ваз по-прежнему 3", pots(inv, null) == 3, "обычных " + pots(inv, null));
                mc.player.closeContainer();
                LayerListConfigs.HUD_TRANSFER_AUTO.setBooleanValue(false);
                // Easy Place: «Не поворачивать игрока» — мод не подставляет взгляд ради стороны блока
                LayerListConfigs.EP_ENABLED.setBooleanValue(true);
                LayerListConfigs.EP_NO_TURN.setBooleanValue(true);
                LayerListConfigs.EP_SKIP_WRONG.setBooleanValue(true);
                // У Easy Place Fix+ значения свои (с нашими сводятся только при сохранении) — включаем и у него
                this.epfNoTurn = epf("EP_NO_TURN", true);
                this.epfSkipWrong = epf("EP_SKIP_WRONG", true);
                this.log("Easy Place ведёт " + (com.aell.layerlist.easyplace.EasyPlaceModule.isActive()
                        ? "модуль Material HUD" : "Easy Place Fix+ (его «Не поворачивать игрока» было " + this.epfNoTurn + ")"));
                Configs.Generic.EASY_PLACE_MODE.setBooleanValue(true);
                Configs.Generic.EASY_PLACE_SP_HANDLING.setBooleanValue(false);
                Configs.Generic.EASY_PLACE_PROTOCOL.setOptionListValue(EasyPlaceProtocol.NONE);
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 30",
                        TARGET.getX() + 4.5D, TARGET.getY(), TARGET.getZ() + 5.5D)));
                this.attempts = 0;
                this.chest = 0;
                wait = 2500L;
            }
            case 8 ->
            {
                // Три обычные вазы подряд, игрок смотрит на север: в схеме они повёрнуты на север, восток и запад
                int[] cells = {X_POT_EMPTY, X_POT_BRICK, X_POT_FULL};

                if (this.chest < cells.length)
                {
                    BlockPos cell = cell(cells[this.chest]);

                    if (! (mc.level.getBlockState(cell).getBlock() instanceof DecoratedPotBlock) && this.attempts < 16)
                    {
                        ++this.attempts;
                        aim(mc, cell);
                        WorldUtils.handleEasyPlace(mc);
                        this.nextAt = now + 300L;
                        return false;
                    }

                    ++this.chest;
                    this.attempts = 0;
                    this.nextAt = now + 300L;
                    return false;
                }

                BlockState wantEast = Util.make(() -> mc.level.getBlockState(cell(X_POT_BRICK)));
                this.placed(mc, X_POT_EMPTY, "обычная ваза: в схеме без данных о сторонах, в руке — из верстака");
                this.placed(mc, X_POT_BRICK, "обычная ваза: в схеме повёрнута на восток, игрок смотрит на север");
                this.placed(mc, X_POT_FULL, "обычная ваза: в схеме с содержимым, в руке пустая");
                this.check("поворот под обычную вазу не подбирался: она встала так, как смотрел игрок",
                        wantEast.getBlock() instanceof DecoratedPotBlock
                                && wantEast.getValue(BlockStateProperties.HORIZONTAL_FACING) != Direction.EAST,
                        String.valueOf(wantEast));
                // Ваза с черепком: поворот важен — возвращаем мод к обычной подстановке взгляда
                LayerListConfigs.EP_NO_TURN.setBooleanValue(false);
                epf("EP_NO_TURN", false);
                this.attempts = 0;
                wait = 500L;
            }
            case 9 ->
            {
                BlockPos cell = cell(X_POT_ANGLER);

                if (! (mc.level.getBlockState(cell).getBlock() instanceof DecoratedPotBlock) && this.attempts < 16)
                {
                    ++this.attempts;
                    aim(mc, cell);
                    WorldUtils.handleEasyPlace(mc);
                    this.nextAt = now + 300L;
                    return false;
                }

                BlockState state = mc.level.getBlockState(cell);
                this.check("ваза с черепком поставлена и повёрнута как в схеме (на юг)",
                        state.getBlock() instanceof DecoratedPotBlock
                                && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.SOUTH,
                        String.valueOf(state));
                this.check("на вазе нужный черепок", mc.level.getBlockEntity(cell) instanceof DecoratedPotBlockEntity pot
                        && ItemData.sherds(pot.getDecorations()).get(0) == Items.ANGLER_POTTERY_SHERD,
                        this.describe(mc, TARGET));
                Configs.Generic.EASY_PLACE_MODE.setBooleanValue(false);

                if (! LayerVerifier.getInstance().isHighlighting())
                {
                    LayerVerifier.getInstance().toggle();
                }

                LayerCountManager.getInstance().markDirty();
                wait = 5000L;
            }
            case 10 ->
            {
                this.log("построено: " + this.describe(mc, TARGET));
                Map<String, int[]> rows = this.rows();
                this.log("строки списка после стройки: " + show(rows));
                int[] pot = rows.get("decorated_pot");
                this.check("список: три обычные вазы построены, хотя две повёрнуты не как в схеме",
                        pot != null && pot[0] == 3 && pot[1] == 0 && pot[2] == 0,
                        pot == null ? show(rows) : "всего " + pot[0] + ", не хватает " + pot[1] + ", не то " + pot[2]);
                int[] angler = rows.get("decorated_pot+angler_pottery_sherd");
                this.check("список: ваза с черепком построена", angler != null && angler[1] == 0 && angler[2] == 0,
                        angler == null ? show(rows) : "не хватает " + angler[1] + ", не то " + angler[2]);
                var wrongState = LayerVerifier.getInstance().getVisible().get(LayerVerifier.Category.WRONG_STATE);
                var wrongBlock = LayerVerifier.getInstance().getVisible().get(LayerVerifier.Category.WRONG_BLOCK);
                boolean clean = true;

                for (int x : new int[]{X_POT_EMPTY, X_POT_BRICK, X_POT_ANGLER, X_POT_FULL})
                {
                    clean &= ! wrongState.contains(cell(x)) && ! wrongBlock.contains(cell(x));
                }

                this.check("Ctrl+B: вазы не значатся ни «не тем состоянием», ни «не тем блоком»", clean,
                        "не то состояние: " + wrongState + ", не тот блок: " + wrongBlock);
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 30",
                        TARGET.getX() + 5.0D, TARGET.getY() + 1, TARGET.getZ() + 4.5D)));
                wait = 2000L;
            }
            case 11 -> this.shot(mc, "вазы поставлены");
            case 12 ->
            {
                // От обратного: ваза с черепком, повёрнутая не как в схеме (там — на юг), остаётся ошибкой
                server.execute(() -> command(server, set(TARGET, X_POT_ANGLER,
                        "minecraft:decorated_pot[facing=north]{sherds:" + ANGLER + "}")));
                wait = 3000L;
            }
            case 13 ->
            {
                LayerCountManager.getInstance().markDirty();
                wait = 5000L;
            }
            case 14 ->
            {
                this.log("после разворота вазы с черепком: " + this.describe(mc, TARGET));
                Map<String, int[]> rows = this.rows();
                int[] angler = rows.get("decorated_pot+angler_pottery_sherd");
                this.check("список: ваза с черепком, повёрнутая не так, не считается построенной",
                        angler != null && angler[1] + angler[2] > 0,
                        angler == null ? show(rows) : "не хватает " + angler[1] + ", не то " + angler[2]);
                int[] pot = rows.get("decorated_pot");
                this.check("список: обычные вазы по-прежнему построены", pot != null && pot[1] == 0 && pot[2] == 0,
                        pot == null ? show(rows) : "не хватает " + pot[1] + ", не то " + pot[2]);
                var wrongState = LayerVerifier.getInstance().getVisible().get(LayerVerifier.Category.WRONG_STATE);
                var wrongBlock = LayerVerifier.getInstance().getVisible().get(LayerVerifier.Category.WRONG_BLOCK);
                this.check("Ctrl+B: ваза с черепком, повёрнутая не так, — «не то состояние»",
                        wrongState.contains(cell(X_POT_ANGLER)), "не то состояние: " + wrongState);
                boolean clean = true;

                for (int x : new int[]{X_POT_EMPTY, X_POT_BRICK, X_POT_FULL})
                {
                    clean &= ! wrongState.contains(cell(x)) && ! wrongBlock.contains(cell(x));
                }

                this.check("Ctrl+B: обычные вазы по-прежнему без замечаний", clean,
                        "не то состояние: " + wrongState + ", не тот блок: " + wrongBlock);
                wait = 500L;
            }
            case 15 -> this.shot(mc, "ваза с черепком повёрнута не так");
            case 16 ->
            {
                // Ваза с чужим черепком в клетке обычной вазы (в схеме та смотрит на восток): список считает её
                // не построенной, а защита копания даёт её сломать — послабление поворота её не прикрывает
                server.execute(() ->
                {
                    command(server, set(TARGET, X_POT_BRICK, "minecraft:air"));
                    command(server, set(TARGET, X_POT_BRICK, "minecraft:decorated_pot[facing=south]{sherds:" + ARCHER + "}"));
                });
                wait = 3000L;
            }
            case 17 ->
            {
                LayerCountManager.getInstance().markDirty();
                wait = 5000L;
            }
            case 18 ->
            {
                this.log("после чужой вазы в клетке обычной: " + this.describe(mc, TARGET));
                Map<String, int[]> rows = this.rows();
                int[] pot = rows.get("decorated_pot");
                this.check("список: клетка обычной вазы с чужой узорной вазой не считается построенной",
                        pot != null && pot[1] + pot[2] > 0,
                        pot == null ? show(rows) : "не хватает " + pot[1] + ", не то " + pot[2]);
                var wrongState = LayerVerifier.getInstance().getVisible().get(LayerVerifier.Category.WRONG_STATE);
                var wrongBlock = LayerVerifier.getInstance().getVisible().get(LayerVerifier.Category.WRONG_BLOCK);
                // Ctrl+B узор не сверяет (как у флагов и голов): чужая ваза в клетке обычной им не отмечается —
                // известное ограничение, не проверка
                this.log("Ctrl+B про чужую вазу в клетке обычной: не то состояние " + wrongState.contains(cell(X_POT_BRICK))
                        + ", не тот блок " + wrongBlock.contains(cell(X_POT_BRICK)));
                this.check("Ctrl+B: соседние обычные вазы по-прежнему без замечаний",
                        ! wrongState.contains(cell(X_POT_EMPTY)) && ! wrongState.contains(cell(X_POT_FULL)),
                        "не то состояние: " + wrongState);

                boolean guard = LayerListConfigs.EP_DIG_GUARD.getBooleanValue();
                boolean epOnly = LayerListConfigs.EP_DIG_GUARD_EP_ONLY.getBooleanValue();
                boolean correct = LayerListConfigs.EP_DIG_GUARD_CORRECT.getBooleanValue();
                LayerListConfigs.EP_DIG_GUARD.setBooleanValue(true);
                LayerListConfigs.EP_DIG_GUARD_EP_ONLY.setBooleanValue(false);
                LayerListConfigs.EP_DIG_GUARD_CORRECT.setBooleanValue(true);
                Boolean epfGuard = epf("EP_DIG_GUARD", true);
                Boolean epfOnly = epf("EP_DIG_GUARD_EP_ONLY", false);
                Boolean epfCorrect = epf("EP_DIG_GUARD_CORRECT", true);
                Boolean foreign = digBlocked(cell(X_POT_BRICK));
                Boolean turned = digBlocked(cell(X_POT_FULL));
                epf("EP_DIG_GUARD", epfGuard);
                epf("EP_DIG_GUARD_EP_ONLY", epfOnly);
                epf("EP_DIG_GUARD_CORRECT", epfCorrect);
                LayerListConfigs.EP_DIG_GUARD.setBooleanValue(guard);
                LayerListConfigs.EP_DIG_GUARD_EP_ONLY.setBooleanValue(epOnly);
                LayerListConfigs.EP_DIG_GUARD_CORRECT.setBooleanValue(correct);
                this.check("защита копания: чужую узорную вазу в клетке обычной сломать можно",
                        Boolean.FALSE.equals(foreign), "ответ защиты: " + foreign);
                this.check("защита копания: обычную вазу, повёрнутую не как в схеме, бережёт",
                        Boolean.TRUE.equals(turned), "ответ защиты: " + turned);
                wait = 500L;
            }
            default ->
            {
                this.log("итог: " + (this.failed ? "FAIL" : "OK"));
                return true;
            }
        }

        this.nextAt = now + wait;
        ++this.stage;
        return false;
    }

    private static BlockPos cell(int x)
    {
        return TARGET.offset(x, 0, 1);
    }

    private static BlockPos chestPos(int index)
    {
        return TARGET.offset(index * 2, 0, 6);
    }

    private void chest(MinecraftServer server, int index, String items)
    {
        BlockPos pos = chestPos(index);
        command(server, String.format(Locale.ROOT, "setblock %d %d %d minecraft:chest[facing=south]{Items:[%s]}",
                pos.getX(), pos.getY(), pos.getZ(), items));
    }

    /** Встать перед сундуком. Клик — отдельным шагом: пока сервер ждёт подтверждения телепорта, клики он не принимает. */
    private void go(MinecraftServer server, int index)
    {
        BlockPos pos = chestPos(index);
        server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 30",
                pos.getX() + 0.5D, pos.getY(), pos.getZ() + 2.5D)));
    }

    private void open(Minecraft mc, int index)
    {
        BlockPos pos = chestPos(index);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, 0.5), Direction.SOUTH, pos, false));
    }

    private void marked(Map<BlockPos, List<Integer>> matches, int index, Integer color)
    {
        List<Integer> colors = matches.get(chestPos(index));
        String what = "сундук «" + CHEST_NAMES[index] + "»";

        if (color == null)
        {
            this.check(what + " не подсвечен", colors == null || colors.isEmpty(), "цвета " + colors);
        }
        else
        {
            this.check(what + " подсвечен только своим цветом", colors != null && colors.size() == 1
                    && colors.get(0).equals(color), "цвета " + colors + ", ждали " + color);
        }
    }

    private void placed(Minecraft mc, int x, String what)
    {
        BlockState state = mc.level.getBlockState(cell(x));
        this.check("Easy Place поставил — " + what, state.getBlock() instanceof DecoratedPotBlock, String.valueOf(state));
    }

    private static void aim(Minecraft mc, BlockPos cell)
    {
        Vec3 eyes = mc.player.getEyePosition(1.0F);
        Vec3 aim = Vec3.atLowerCornerOf(cell).add(0.5D, 0.5D, 0.5D);
        double dx = aim.x - eyes.x;
        double dy = aim.y - eyes.y;
        double dz = aim.z - eyes.z;
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    /** Вазы в ряду у {@code origin}: поворот и стороны, как их записала игра. */
    private String describe(Minecraft mc, BlockPos origin)
    {
        List<String> out = new ArrayList<>();

        for (int x : new int[]{X_POT_EMPTY, X_POT_BRICK, X_POT_ANGLER, X_POT_FULL})
        {
            BlockPos pos = origin.offset(x, 0, 1);
            BlockState state = mc.level.getBlockState(pos);
            String sides = mc.level.getBlockEntity(pos) instanceof DecoratedPotBlockEntity pot
                    ? String.valueOf(pot.getDecorations()) : "нет сущности блока";
            out.add("x" + x + " " + (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : state) + " " + sides);
        }

        return String.join(" | ", out);
    }

    /** Строки списка панели: ключ → {всего, не хватает, не то}. */
    private Map<String, int[]> rows()
    {
        Map<String, int[]> rows = new TreeMap<>();

        for (MaterialListEntry entry : LayerCountManager.getInstance().getAllEntries())
        {
            rows.merge(key(entry.getStack()), new int[]{entry.getCountTotal(), entry.getCountMissing(),
                    entry.getCountMismatched(), 1}, (a, b) -> new int[]{a[0] + b[0], a[1] + b[1], a[2] + b[2], a[3] + b[3]});
        }

        return rows;
    }

    private static String key(ItemStack stack)
    {
        String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        BannerPatternLayers layers = stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);

        if (! layers.layers().isEmpty())
        {
            String pattern = layers.layers().get(0).pattern().getRegisteredName();
            key += "+" + pattern.substring(pattern.indexOf(':') + 1);
        }

        for (Item sherd : ItemData.sherds(stack))
        {
            if (sherd != Items.BRICK)
            {
                key += "+" + BuiltInRegistries.ITEM.getKey(sherd).getPath();
            }
        }

        return key;
    }

    private static String show(Map<String, int[]> rows)
    {
        List<String> out = new ArrayList<>();

        for (Map.Entry<String, int[]> row : rows.entrySet())
        {
            out.add(row.getKey() + " всего " + row.getValue()[0] + ", не хватает " + row.getValue()[1]
                    + (row.getValue()[3] > 1 ? " (строк " + row.getValue()[3] + ")" : ""));
        }

        return out.toString();
    }

    private void expect(Map<String, int[]> rows, String key, int total)
    {
        int[] row = rows.get(key);
        this.check("строка «" + key + "»: всего " + total + ", одной строкой", row != null && row[0] == total && row[3] == 1,
                show(rows));
    }

    /** Ваз у игрока: {@code sherd == null} — обычных (в любой записи), иначе — с этим черепком сзади. */
    private static int pots(Inventory inv, Item sherd)
    {
        int n = 0;

        for (int i = 0; i < inv.getContainerSize(); ++i)
        {
            ItemStack stack = inv.getItem(i);

            if (! stack.is(Items.DECORATED_POT))
            {
                continue;
            }

            List<Item> sherds = ItemData.sherds(stack);

            if (sherd == null ? ItemData.plainPot(sherds) : sherds.get(0) == sherd)
            {
                n += stack.getCount();
            }
        }

        return n;
    }

    private static String set(BlockPos o, int x, String block)
    {
        return String.format(Locale.ROOT, "setblock %d %d %d %s", o.getX() + x, o.getY(), o.getZ() + 1, block);
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    /**
     * Та же опция у Easy Place Fix+: ставит значение ({@code null} — не трогать) и отдаёт прежнее; {@code null} —
     * мода в прогоне нет.
     */
    private static Boolean epf(String field, Boolean value)
    {
        try
        {
            Object option = Class.forName("com.aell.easyplacefixplus.config.FixConfigs").getField(field).get(null);

            if (! (option instanceof fi.dy.masa.malilib.config.options.ConfigBoolean config))
            {
                return null;
            }

            boolean old = config.getBooleanValue();

            if (value != null)
            {
                config.setBooleanValue(value);
            }

            return old;
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            return null;
        }
    }

    /** Ответ защиты копания того мода, что сейчас ведёт Easy Place (модуль MHUD или EPF+); {@code null} — не спросить. */
    private static Boolean digBlocked(BlockPos pos)
    {
        if (com.aell.layerlist.easyplace.EasyPlaceModule.isActive())
        {
            return com.aell.layerlist.easyplace.DigGuard.blocks(pos);
        }

        try
        {
            return (Boolean) Class.forName("com.aell.easyplacefixplus.core.DigGuard").getMethod("blocks", BlockPos.class)
                    .invoke(null, pos);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            CovOut.log("[potflag] защиту копания EPF+ спросить не удалось: " + e);

            return null;
        }
    }

    private void shot(Minecraft mc, String name)
    {
        this.log("снимок " + name);
        Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), message -> {});
    }

    private void log(String text)
    {
        CovOut.log("[potflag] " + text);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log("[potflag] " + (ok ? "OK   " : "FAIL ") + what + (ok ? "" : " — " + detail));
        this.failed |= ! ok;
    }

    private static void command(MinecraftServer server, String command)
    {
        try
        {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
        }
        catch (RuntimeException e)
        {
            CovOut.log("[potflag] команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }

        StorageSearch.getInstance().clear();

        if (LayerVerifier.getInstance().isHighlighting())
        {
            LayerVerifier.getInstance().toggle();
        }

        LayerListConfigs.HUD_TRANSFER_AUTO.setBooleanValue(this.saved[0]);
        LayerListConfigs.HUD_TRANSFER_AUTO_CLOSE.setBooleanValue(this.saved[1]);
        LayerListConfigs.HUD_TRANSFER_INSTANT.setBooleanValue(this.saved[2]);
        LayerListConfigs.EP_NO_TURN.setBooleanValue(this.saved[3]);
        epf("EP_NO_TURN", this.epfNoTurn);
        epf("EP_SKIP_WRONG", this.epfSkipWrong);
        LayerListConfigs.EP_SKIP_WRONG.setBooleanValue(this.saved[4]);
        LayerListConfigs.EP_ENABLED.setBooleanValue(this.saved[5]);
        Configs.Generic.EASY_PLACE_MODE.setBooleanValue(this.saved[6]);
        LayerListConfigs.ONLY_MISSING.setBooleanValue(this.saved[7]);
    }
}
