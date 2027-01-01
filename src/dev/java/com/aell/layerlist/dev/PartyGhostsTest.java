package com.aell.layerlist.dev;

import com.aell.layerlist.api.CountScope;
import com.aell.layerlist.api.LayerListApi;
import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.ghost.HiddenGhosts;
import com.aell.layerlist.ghost.PartyGhosts;
import com.aell.layerlist.party.Parties;
import com.aell.layerlist.party.Party;
import com.aell.layerlist.verify.LayerVerifier;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.util.LayerMode;
import fi.dy.masa.malilib.util.LayerRange;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Режим {@code partyghosts} (05.12.2026): в Party игрок видит только свою часть — в HUD, в голограммах, в проверке
 * Ctrl+B, вместе с «Только блоки из инвентаря» и с зонами Zone Focus (jar Zone Focus — в {@code run/mods}, всё
 * рефлексией; без него шаги зон пропускаются с пометкой).
 *
 * <p>Схема стенда: 12×10 камня (y = 0), досок (y = 1) и стекла (y = 2) — 360 клеток, Party на двоих. Жалоба,
 * с которой всё началось: «выставил все блоки слоя, назначенные мне, напарник ставит свои, а в HUD у меня недостача».
 */
@Environment(EnvType.CLIENT)
public final class PartyGhostsTest implements CovJob
{
    private static final String TAG = "[partyghosts] ";
    private static final String ZM = "com.aell.zonefocus.zone.ZoneManager";
    private static final String CFG = "com.aell.zonefocus.config.ZoneFocusConfigs";
    private static final BlockPos REF = new BlockPos(2100, 100, 0);
    private static final BlockPos PLACE = new BlockPos(2100, 100, 24);
    private static final int SIZE_X = 12;
    private static final int SIZE_Y = 3;
    private static final int SIZE_Z = 10;
    private static final String STONE = "minecraft:stone";
    private static final String PLANKS = "minecraft:oak_planks";
    private static final String GLASS = "minecraft:glass";
    private static final String FRIEND = "Tester_42";
    private static final String ID = "ghosts1";

    private int stage;
    private long nextAt;
    private boolean failed;
    private LitematicaSchematic schematic;
    private SchematicPlacement placement;
    private boolean inventoryWas;
    private boolean hudWas;
    private boolean zf;
    private int mine;
    private int friend;
    private long remembered;
    private BlockPos wrongMine;
    private BlockPos wrongFriend;

    @Override
    public String name()
    {
        return "partyghosts (Party: в мире видна только своя часть; Ctrl+B, инвентарь, Zone Focus)";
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

        this.zf = FabricLoader.getInstance().isModLoaded("zonefocus");
        this.zfClear();
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        LayerVerifier.getInstance().stop();
        Parties.TestHooks.clear();
        this.inventoryWas = LayerListConfigs.GHOST_INVENTORY_ONLY.getBooleanValue();
        this.hudWas = LayerListConfigs.HUD_ENABLED;
        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);
        LayerListConfigs.USE_STOCK.setBooleanValue(false);
        LayerListConfigs.MATERIAL_CUTOFF.setBooleanValue(false);
        LayerListConfigs.ONLY_MISSING.setBooleanValue(true);
        LayerListConfigs.HUD_ENABLED = true;

        server.execute(() -> {
            command(server, "gamemode survival @a");
            command(server, "clear @a");
            command(server, "forceload add 2090 -10 2130 50");
            command(server, fill(REF, -4, -1, -4, 18, -1, 44, "minecraft:smooth_stone"));
            command(server, fill(REF, -4, 0, -4, 18, 12, 44, "minecraft:air"));
            command(server, fill(REF, 0, 0, 0, SIZE_X - 1, 0, SIZE_Z - 1, STONE));
            command(server, fill(REF, 0, 1, 0, SIZE_X - 1, 1, SIZE_Z - 1, PLANKS));
            command(server, fill(REF, 0, 2, 0, SIZE_X - 1, 2, SIZE_Z - 1, GLASS));
            // Смотровая площадка к югу от места постройки: игрок в выживании, стоит и смотрит на голограмму сверху
            command(server, fill(PLACE, 4, 6, 15, 7, 6, 17, "minecraft:smooth_stone"));
            command(server, "tp @a " + (PLACE.getX() + 6.0D) + " " + (PLACE.getY() + 7) + " " + (PLACE.getZ() + 16.5D) + " 180 38");
        });

        this.nextAt = Util.getMillis() + 4000L;
        return true;
    }

    @Override
    public boolean waiting()
    {
        return Util.getMillis() < this.nextAt;
    }

    @Override
    public boolean step(Minecraft mc)
    {
        long now = Util.getMillis();

        if (now < this.nextAt || mc.player == null || mc.level == null)
        {
            return false;
        }

        MinecraftServer server = mc.getSingleplayerServer();
        String self = Parties.self();
        long wait = 3500L;

        try
        {
            switch (this.stage)
            {
                case 0 ->
                {
                    this.schematic = schematic(mc, REF, REF.offset(SIZE_X - 1, SIZE_Y - 1, SIZE_Z - 1), "dev-party-ghosts");
                    this.placement = SchematicPlacement.createFor(this.schematic, PLACE, "Склад", true, true);
                    DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                    Parties.base(this.schematic);
                    LayerCountManager.getInstance().markDirty();
                }
                case 1 ->
                {
                    Parties.Base base = Parties.base(this.schematic);
                    this.check("отпечаток списка схемы посчитан", base != null, "");
                    this.check("до Party: в HUD вся схема, 360", this.hudMissing() == 360L, String.valueOf(this.hudMissing()));
                    this.check("до Party фильтр голограмм выключен", ! PartyGhosts.active(), "");

                    if (base != null)
                    {
                        Parties.put(new Party(ID, "Склад", List.of(self, FRIEND), base.fingerprint(), true, Party.VIEW_MINE,
                                "", "", Util.getMillis()));
                    }

                    PartyGhosts.takeCulled();
                    LayerCountManager.getInstance().markDirty();
                    wait = 5000L;
                }
                // ===== Голограммы: только свои клетки =====
                case 2 ->
                {
                    this.check("Party идёт — фильтр голограмм включился", PartyGhosts.active() && PartyGhosts.regions() == 1,
                            "подобластей " + PartyGhosts.regions());
                    this.mine = this.cells(0, null, false);
                    this.friend = this.cells(1, null, false);
                    this.check("каждая клетка схемы чья-то: мои " + this.mine + " + напарника " + this.friend + " = 360",
                            this.mine + this.friend == 360 && this.mine > 0 && this.friend > 0, "");
                    this.check("HUD: «не хватает» = мои клетки", this.hudMissing() == this.mine,
                            this.hudMissing() + " / " + this.mine);
                    this.checkHidden("прицел и голограммы: мои клетки видны, клетки напарника скрыты", 0);
                    int culled = PartyGhosts.takeCulled();
                    this.check("сборка голограмм пропустила клетки напарника", culled >= this.friend, "пропущено " + culled);

                    for (int y = 0; y < SIZE_Y; ++y)
                    {
                        CovOut.log(TAG + "слой y=" + y + ": мои " + this.layer(0, y) + ", напарника " + this.layer(1, y));
                    }

                    shot(mc, "pg-1-только-моя-часть");
                    this.view(Party.VIEW_ALL);
                }
                case 3 ->
                {
                    this.check("«Весь список» — фильтр голограмм выключен", ! PartyGhosts.active(), "");
                    this.check("«Весь список» — ни одна клетка не скрыта", this.hiddenCount() == 0, "скрыто " + this.hiddenCount());
                    this.check("«Весь список» — в HUD вся схема", this.hudMissing() == 360L, String.valueOf(this.hudMissing()));
                    shot(mc, "pg-2-весь-список");
                    this.view(1);
                }
                case 4 ->
                {
                    this.check("выбрана доля напарника — в HUD его клетки", this.hudMissing() == this.friend,
                            this.hudMissing() + " / " + this.friend);
                    this.checkHidden("выбрана доля напарника — видны его клетки, мои скрыты", 1);
                    this.view(Party.VIEW_MINE);
                    // Жалоба 05.12: режим одного слоя, ставлю всё, что назначено мне в слое
                    LayerRange range = DataManager.getRenderLayerRange();
                    range.setLayerMode(LayerMode.SINGLE_LAYER);
                    range.setAxis(Direction.Axis.Y);
                    range.setLayerSingle(PLACE.getY());
                }
                // ===== Жалоба: поставил всё своё в слое =====
                case 5 ->
                {
                    int mineLayer = this.layer(0, 0);
                    this.check("слой y=0: в HUD мои клетки слоя", this.hudMissing() == mineLayer, this.hudMissing() + " / " + mineLayer);
                    this.build(server, mc, 0, 0, Integer.MAX_VALUE);
                }
                case 6 ->
                {
                    this.check("поставил все свои клетки слоя — в HUD недостачи нет", this.hudMissing() == 0L,
                            String.valueOf(this.hudMissing()));
                    this.check("в слое не осталось ни одной моей голограммы", this.shownCount(0) == 0, "видно " + this.shownCount(0));
                    this.view(1);
                }
                case 7 ->
                {
                    int friendLayer = this.layer(1, 0);
                    this.check("доля напарника в слое — все его клетки, мои на неё не повлияли", this.hudMissing() == friendLayer,
                            this.hudMissing() + " / " + friendLayer);
                    this.remembered = this.hudMissing();
                    // Напарник ставит три своих
                    this.build(server, mc, 1, 0, 3);
                    this.view(Party.VIEW_MINE);
                }
                case 8 ->
                {
                    this.check("напарник ставит свои — у меня в HUD по-прежнему ноль", this.hudMissing() == 0L,
                            String.valueOf(this.hudMissing()));
                    this.view(1);
                }
                case 9 ->
                {
                    this.check("у напарника недостача уменьшилась на три", this.hudMissing() == this.remembered - 3L,
                            this.hudMissing() + " / " + (this.remembered - 3L));
                    this.view(Party.VIEW_MINE);
                    DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);

                    if (! LayerVerifier.getInstance().isHighlighting())
                    {
                        LayerVerifier.getInstance().toggle();
                    }

                    wait = 6000L;
                }
                // ===== Проверка Ctrl+B =====
                case 10 ->
                {
                    LayerVerifier verifier = LayerVerifier.getInstance();
                    int mineEmpty = this.cells(0, null, true);
                    this.check("проверка досчитала", ! verifier.isScanning(), verifier.getProgressPercent() + "%");
                    this.check("Ctrl+B: «пропущено» — только мои пустые клетки", verifier.getCount(LayerVerifier.Category.MISSING) == mineEmpty,
                            verifier.getCount(LayerVerifier.Category.MISSING) + " / " + mineEmpty);
                    // Не тот блок: в одной моей клетке и в одной клетке напарника (слой досок)
                    this.wrongMine = this.firstEmpty(0, 1);
                    this.wrongFriend = this.firstEmpty(1, 1);
                    this.check("клетки для «не того блока» нашлись", this.wrongMine != null && this.wrongFriend != null, "");

                    if (this.wrongMine != null && this.wrongFriend != null)
                    {
                        BlockPos a = this.wrongMine;
                        BlockPos b = this.wrongFriend;
                        server.execute(() -> {
                            command(server, setblock(a, "minecraft:cobblestone"));
                            command(server, setblock(b, "minecraft:cobblestone"));
                        });
                    }
                }
                case 11 ->
                {
                    LayerVerifier verifier = LayerVerifier.getInstance();
                    this.check("Ctrl+B: «не тот блок» — только в моей клетке (1, у напарника не отмечен)",
                            verifier.getCount(LayerVerifier.Category.WRONG_BLOCK) == 1,
                            String.valueOf(verifier.getCount(LayerVerifier.Category.WRONG_BLOCK)));
                    this.check("отмечена именно моя клетка", this.wrongMine != null
                            && verifier.getVisible().get(LayerVerifier.Category.WRONG_BLOCK).contains(this.wrongMine), "");
                    shot(mc, "pg-3-проверка-только-моё");
                    this.view(Party.VIEW_ALL);
                }
                case 12 ->
                {
                    LayerVerifier verifier = LayerVerifier.getInstance();
                    this.check("«Весь список»: Ctrl+B отмечает оба «не тех блока»",
                            verifier.getCount(LayerVerifier.Category.WRONG_BLOCK) == 2,
                            String.valueOf(verifier.getCount(LayerVerifier.Category.WRONG_BLOCK)));
                    this.view(Party.VIEW_MINE);
                    BlockPos a = this.wrongMine;
                    BlockPos b = this.wrongFriend;
                    server.execute(() -> {
                        if (a != null && b != null)
                        {
                            command(server, setblock(a, "minecraft:air"));
                            command(server, setblock(b, "minecraft:air"));
                        }

                        // Дальше — «Только блоки из инвентаря»: с собой только доски
                        command(server, "clear @a");
                        command(server, "give @a " + PLANKS + " 64");
                    });
                    LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(true);
                    wait = 5000L;
                }
                // ===== «Только блоки из инвентаря» =====
                case 13 ->
                {
                    int minePlanks = this.emptyInLayer(0, 1);
                    int shown = 0;
                    int wrong = 0;

                    for (BlockPos pos : this.all())
                    {
                        if (! this.empty(mc, pos))
                        {
                            continue;
                        }

                        boolean hidden = HiddenGhosts.hidden(pos);
                        boolean want = PartyGhosts.ownerAt(pos) == 0 && pos.getY() == PLACE.getY() + 1;
                        shown += hidden ? 0 : 1;
                        wrong += hidden == want ? 1 : 0;
                    }

                    this.check("инвентарь + Party: видны только мои клетки досок (" + minePlanks + ")", shown == minePlanks && wrong == 0,
                            "видно " + shown + ", расхождений " + wrong);
                    this.check("Ctrl+B с инвентарём: «пропущено» — только мои клетки досок",
                            LayerVerifier.getInstance().getCount(LayerVerifier.Category.MISSING) == minePlanks,
                            LayerVerifier.getInstance().getCount(LayerVerifier.Category.MISSING) + " / " + minePlanks);
                    shot(mc, "pg-4-инвентарь-и-party");
                    LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);

                    if (this.zf)
                    {
                        this.zfConfig("COUNT_BY_ZONE", true);
                        this.zfConfig("CLIP_SCHEMATIC_RENDER", true);
                        this.zfConfig("AUTO_ZONE_BY_POSITION", false);
                        this.zfConfig("AUTO_NEXT_WHEN_DONE", false);
                        Object zm = zm();
                        call(zm, "splitGrid", this.placement, 2, 1, 1);
                        call(zm, "setActiveIndex", 0);
                    }
                    else
                    {
                        CovOut.log(TAG + "Zone Focus не загружен — шаги зон пропущены");
                        this.stage = 99;
                    }

                    wait = 5000L;
                }
                // ===== Zone Focus =====
                case 14 ->
                {
                    CountScope scope = LayerListApi.getCountScope();
                    List<Box> boxes = scope == null ? List.of() : scope.getBoxes();
                    this.check("Zone Focus: зон две, счёт идёт по активной", scope != null && scope.isActive() && ! boxes.isEmpty()
                            && (int) call(zm(), "getZoneCount") == 2, "коробок " + boxes.size());
                    int mineZone = this.cells(0, boxes, true);
                    int friendZone = this.cells(1, boxes, true);
                    this.remembered = friendZone;
                    this.check("зона 1: в HUD мои пустые клетки зоны", this.hudMissing() == mineZone, this.hudMissing() + " / " + mineZone);
                    this.check("зона 1: Ctrl+B «пропущено» — мои пустые клетки зоны",
                            LayerVerifier.getInstance().getCount(LayerVerifier.Category.MISSING) == mineZone,
                            LayerVerifier.getInstance().getCount(LayerVerifier.Category.MISSING) + " / " + mineZone);
                    this.check("зона 1: в зоне есть и мои клетки, и клетки напарника", mineZone > 0 && friendZone > 0,
                            mineZone + " / " + friendZone);
                    this.checkHidden("зона 1: клетки напарника скрыты и в зоне", 0);
                    shot(mc, "pg-5-zone-focus-зона-1");
                    this.view(1);
                }
                case 15 ->
                {
                    this.check("зона 1: доля напарника — его пустые клетки зоны", this.hudMissing() == this.remembered,
                            this.hudMissing() + " / " + this.remembered);
                    this.view(Party.VIEW_MINE);
                    call(zm(), "setActiveIndex", 1);
                }
                case 16 ->
                {
                    List<Box> boxes = LayerListApi.getCountScope().getBoxes();
                    int mineZone = this.cells(0, boxes, true);
                    this.check("зона 2: в HUD мои пустые клетки второй зоны", this.hudMissing() == mineZone && mineZone > 0,
                            this.hudMissing() + " / " + mineZone);
                    // Автопереход Zone Focus: свою часть зоны 1 достраиваю — зона сменится, хотя напарник свою не закончил
                    call(zm(), "setActiveIndex", 0);
                    this.zfConfig("AUTO_NEXT_WHEN_DONE", true);
                    wait = 2500L;
                }
                case 17 ->
                {
                    this.check("автопереход включён, моя часть зоны 1 ещё не готова — зона та же",
                            (int) call(zm(), "getActiveIndex") == 0, "зона " + call(zm(), "getActiveIndex"));
                    List<Box> boxes = LayerListApi.getCountScope().getBoxes();

                    for (int y = 0; y < SIZE_Y; ++y)
                    {
                        this.buildIn(server, mc, 0, y, boxes);
                    }

                    wait = 6000L;
                }
                case 18 ->
                {
                    this.check("достроил свою часть зоны 1 — Zone Focus сам перешёл на зону 2",
                            (int) call(zm(), "getActiveIndex") == 1, "зона " + call(zm(), "getActiveIndex"));
                    this.zfConfig("AUTO_NEXT_WHEN_DONE", false);
                }
                default ->
                {
                    CovOut.log(TAG + "итог: " + (this.failed ? "FAIL" : "OK"));
                    return true;
                }
            }
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.check("шаг " + this.stage + " прошёл без ошибок", false, String.valueOf(e.getCause() != null ? e.getCause() : e));
            this.stage = 99;
        }

        this.nextAt = now + wait;
        ++this.stage;
        return false;
    }

    @Override
    public void close()
    {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        LayerVerifier.getInstance().stop();
        this.zfClear();

        if (this.zf)
        {
            try
            {
                this.zfConfig("AUTO_NEXT_WHEN_DONE", false);
            }
            catch (ReflectiveOperationException ignored)
            {
            }
        }

        Parties.remove(ID);
        Parties.TestHooks.clear();
        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(this.inventoryWas);
        LayerListConfigs.HUD_ENABLED = this.hudWas;
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);

        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }

        if (server != null)
        {
            server.execute(() -> {
                command(server, fill(PLACE, -1, 0, -1, SIZE_X, 12, 20, "minecraft:air"));
                command(server, "forceload remove 2090 -10 2130 50");
            });
        }
    }

    // ===== Клетки =====

    /** Все клетки размещения в мире. */
    private List<BlockPos> all()
    {
        List<BlockPos> out = new ArrayList<>(SIZE_X * SIZE_Y * SIZE_Z);

        for (int y = 0; y < SIZE_Y; ++y)
        {
            for (int z = 0; z < SIZE_Z; ++z)
            {
                for (int x = 0; x < SIZE_X; ++x)
                {
                    out.add(PLACE.offset(x, y, z));
                }
            }
        }

        return out;
    }

    /** В клетке ещё не тот блок, что в схеме. */
    private boolean empty(Minecraft mc, BlockPos pos)
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        return world != null && mc.level != null && world.getBlockState(pos) != mc.level.getBlockState(pos);
    }

    /** Клетки участника: во всей схеме или в коробках зоны; {@code emptyOnly} — только недостроенные. */
    private int cells(int member, @Nullable List<Box> boxes, boolean emptyOnly)
    {
        Minecraft mc = Minecraft.getInstance();
        int count = 0;

        for (BlockPos pos : this.all())
        {
            if (PartyGhosts.ownerAt(pos) == member && (boxes == null || inside(boxes, pos)) && (! emptyOnly || this.empty(mc, pos)))
            {
                ++count;
            }
        }

        return count;
    }

    private int layer(int member, int y)
    {
        int count = 0;

        for (BlockPos pos : this.all())
        {
            count += pos.getY() == PLACE.getY() + y && PartyGhosts.ownerAt(pos) == member ? 1 : 0;
        }

        return count;
    }

    private int emptyInLayer(int member, int y)
    {
        Minecraft mc = Minecraft.getInstance();
        int count = 0;

        for (BlockPos pos : this.all())
        {
            count += pos.getY() == PLACE.getY() + y && PartyGhosts.ownerAt(pos) == member && this.empty(mc, pos) ? 1 : 0;
        }

        return count;
    }

    private @Nullable BlockPos firstEmpty(int member, int y)
    {
        Minecraft mc = Minecraft.getInstance();

        for (BlockPos pos : this.all())
        {
            if (pos.getY() == PLACE.getY() + y && PartyGhosts.ownerAt(pos) == member && this.empty(mc, pos))
            {
                return pos;
            }
        }

        return null;
    }

    private static boolean inside(List<Box> boxes, BlockPos pos)
    {
        for (Box box : boxes)
        {
            BlockPos a = box.getPos1();
            BlockPos b = box.getPos2();

            if (a != null && b != null
                    && pos.getX() >= Math.min(a.getX(), b.getX()) && pos.getX() <= Math.max(a.getX(), b.getX())
                    && pos.getY() >= Math.min(a.getY(), b.getY()) && pos.getY() <= Math.max(a.getY(), b.getY())
                    && pos.getZ() >= Math.min(a.getZ(), b.getZ()) && pos.getZ() <= Math.max(a.getZ(), b.getZ()))
            {
                return true;
            }
        }

        return false;
    }

    /** Недостроенные клетки: скрыта ровно та, что закреплена не за {@code shown}. */
    private void checkHidden(String what, int shown)
    {
        Minecraft mc = Minecraft.getInstance();
        int wrong = 0;
        int hidden = 0;

        for (BlockPos pos : this.all())
        {
            if (! this.empty(mc, pos))
            {
                continue;
            }

            boolean is = HiddenGhosts.any() && HiddenGhosts.hidden(pos);
            hidden += is ? 1 : 0;
            wrong += is != (PartyGhosts.ownerAt(pos) != shown) ? 1 : 0;
        }

        this.check(what, wrong == 0 && hidden > 0, "скрыто " + hidden + ", расхождений " + wrong);
    }

    private int hiddenCount()
    {
        Minecraft mc = Minecraft.getInstance();
        int hidden = 0;

        for (BlockPos pos : this.all())
        {
            hidden += this.empty(mc, pos) && HiddenGhosts.any() && HiddenGhosts.hidden(pos) ? 1 : 0;
        }

        return hidden;
    }

    /** Сколько голограмм участника видно в текущем слое Litematica. */
    private int shownCount(int member)
    {
        Minecraft mc = Minecraft.getInstance();
        LayerRange range = DataManager.getRenderLayerRange();
        int shown = 0;

        for (BlockPos pos : this.all())
        {
            shown += range.isPositionWithinRange(pos) && this.empty(mc, pos) && PartyGhosts.ownerAt(pos) == member
                    && ! (HiddenGhosts.any() && HiddenGhosts.hidden(pos)) ? 1 : 0;
        }

        return shown;
    }

    /** Поставить блоки схемы в клетки участника в слое (не больше {@code limit}). */
    private void build(MinecraftServer server, Minecraft mc, int member, int y, int limit)
    {
        this.buildCells(server, mc, member, y, null, limit);
    }

    private void buildIn(MinecraftServer server, Minecraft mc, int member, int y, List<Box> boxes)
    {
        this.buildCells(server, mc, member, y, boxes, Integer.MAX_VALUE);
    }

    private void buildCells(MinecraftServer server, Minecraft mc, int member, int y, @Nullable List<Box> boxes, int limit)
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();
        List<String> commands = new ArrayList<>();

        for (BlockPos pos : this.all())
        {
            if (commands.size() >= limit || world == null)
            {
                break;
            }

            if (pos.getY() == PLACE.getY() + y && PartyGhosts.ownerAt(pos) == member && this.empty(mc, pos)
                    && (boxes == null || inside(boxes, pos)))
            {
                BlockState state = world.getBlockState(pos);
                commands.add(setblock(pos, BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()));
            }
        }

        server.execute(() -> commands.forEach(command -> command(server, command)));
    }

    // ===== HUD и Party =====

    private long hudMissing()
    {
        long got = 0L;

        for (MaterialListEntry entry : LayerCountManager.getInstance().getAllEntries())
        {
            got += entry.getCountMissing();
        }

        return got;
    }

    private void view(int view)
    {
        Party party = Parties.byId(ID);

        if (party != null)
        {
            Parties.put(party.withView(view));
        }
    }

    // ===== Zone Focus (рефлексией) =====

    private void zfClear()
    {
        if (! this.zf)
        {
            return;
        }

        try
        {
            call(zm(), "clear");
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            CovOut.log(TAG + "зоны не сброшены: " + e);
        }
    }

    private void zfConfig(String name, boolean value) throws ReflectiveOperationException
    {
        ((ConfigBoolean) Class.forName(CFG).getField(name).get(null)).setBooleanValue(value);
    }

    private static Object zm() throws ReflectiveOperationException
    {
        return Class.forName(ZM).getMethod("getInstance").invoke(null);
    }

    private static Object call(Object target, String name, Object... args) throws ReflectiveOperationException
    {
        for (Method m : target.getClass().getMethods())
        {
            if (! m.getName().equals(name) || m.getParameterCount() != args.length || Modifier.isStatic(m.getModifiers()))
            {
                continue;
            }

            Class<?>[] params = m.getParameterTypes();
            boolean ok = true;

            for (int i = 0; i < params.length && ok; ++i)
            {
                ok = args[i] == null ? ! params[i].isPrimitive() : wrap(params[i]).isInstance(args[i]);
            }

            if (ok)
            {
                m.setAccessible(true);
                return m.invoke(target, args);
            }
        }

        throw new NoSuchMethodException(target.getClass().getSimpleName() + "." + name + "/" + args.length);
    }

    private static Class<?> wrap(Class<?> c)
    {
        if (! c.isPrimitive())
        {
            return c;
        }

        return c == int.class ? Integer.class : c == boolean.class ? Boolean.class : c == long.class ? Long.class
                : c == double.class ? Double.class : c == float.class ? Float.class : c == byte.class ? Byte.class
                : c == short.class ? Short.class : Character.class;
    }

    // ===== Мир =====

    private static LitematicaSchematic schematic(Minecraft mc, BlockPos from, BlockPos to, String name)
    {
        AreaSelection area = new AreaSelection();
        area.setName(name);
        area.addSubRegionBox(new Box(from, to, "main"), false);
        area.setExplicitOrigin(from);
        return LitematicaSchematic.createFromWorld(mc.level, area, new LitematicaSchematic.SchematicSaveInfo(false, false, true, false),
                "dev", CovOut::log);
    }

    private static void shot(Minecraft mc, String name)
    {
        CovOut.log(TAG + "снимок " + name);
        Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), message -> {});
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    private static String setblock(BlockPos pos, String block)
    {
        return String.format(Locale.ROOT, "setblock %d %d %d %s", pos.getX(), pos.getY(), pos.getZ(), block);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log(TAG + (ok ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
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
            CovOut.log(TAG + "команда не прошла (" + command + "): " + e);
        }
    }
}
