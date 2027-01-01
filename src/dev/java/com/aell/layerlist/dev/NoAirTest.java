package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.easyplace.NoAirPlace;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.EasyPlaceProtocol;
import fi.dy.masa.litematica.util.WorldUtils;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.malilib.util.LayerMode;
import java.util.ArrayList;
import java.util.Locale;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Режим {@code noair}: опция «Не ставить блоки в воздух» (просьба 20.12.2026 — сервер Java + Bedrock, где Easy
 * Place запрещён из-за установки в воздух).
 *
 * <p>Исходящие клики по блокам перехватываются на сетевом канале клиента. Клик «в воздух» — пакет, у которого
 * кликнутая клетка перед кликом была пустой (воздух, вода). Круг «выкл.»: висящий камень встаёт именно таким
 * кликом (так проверяется и сам перехват). Круг «вкл.»: ни одного клика в воздух; клетки с соседом встают как в
 * схеме (плиты, ступень, бревно, факел, кнопка, лишайник, лоза, люк, свечи, цепочка, клетка в воде, сосед-сундук
 * без открытия экрана); клетки без соседа и те, что честным кликом не поставить (верхняя плита и бревно по оси X
 * на одном полу), остаются пустыми. С jar EPF+ в {@code run/mods} тот же стенд проверяет движок EPF+.
 */
@Environment(EnvType.CLIENT)
public final class NoAirTest implements CovJob
{
    private static final BlockPos REF = new BlockPos(1000, 100, 0);
    private static final BlockPos TARGET = new BlockPos(1000, 100, 14);
    private static final int WIDTH = 74;
    private static final long PLACE_MS = 5000L;
    private static final long EMPTY_MS = 2500L;

    private enum Want { EXACT, BLOCK, EMPTY }

    /**
     * @param at       клетка относительно начала площадки
     * @param state    что просит схема
     * @param supports блоки, которые стоят в мире заранее: «x y z блок»
     * @param pre      что стоит в самой клетке мира до установки (вода) либо {@code null}
     * @param standDy  где встаёт игрок относительно клетки: по высоте (ноги)
     * @param standDz  и по Z (к северу от клетки — отрицательное)
     */
    private record Cell(String name, BlockPos at, String state, Want want, String[] supports, String pre,
            double standDy, double standDz)
    {
        Cell(String name, int x, int y, int z, String state, Want want, String... supports)
        {
            this(name, new BlockPos(x, y, z), state, want, supports, null, 1.0D, -1.0D);
        }
    }

    private static final Cell[] CELLS = {
            new Cell("камень на полу", 1, 0, 2, "minecraft:stone", Want.EXACT),
            new Cell("камень в воздухе, сосед сбоку", 4, 2, 2, "minecraft:stone", Want.EXACT, "4 2 3 minecraft:polished_andesite"),
            new Cell("верхняя плита, сосед сбоку", 7, 2, 2, "minecraft:smooth_stone_slab[type=top]", Want.EXACT,
                    "7 2 3 minecraft:polished_andesite"),
            new Cell("нижняя плита, сосед сбоку", 10, 2, 2, "minecraft:smooth_stone_slab[type=bottom]", Want.EXACT,
                    "10 2 3 minecraft:polished_andesite"),
            new Cell("верхняя плита, сосед только снизу — честным кликом не поставить", 13, 0, 2,
                    "minecraft:smooth_stone_slab[type=top]", Want.EMPTY),
            new Cell("ступень вверх ногами, сосед сбоку", 16, 2, 2, "minecraft:oak_stairs[half=top,facing=south]", Want.EXACT,
                    "16 2 3 minecraft:polished_andesite"),
            new Cell("бревно по оси X, сосед только снизу — честным кликом не поставить", 19, 0, 2,
                    "minecraft:oak_log[axis=x]", Want.EMPTY),
            new Cell("бревно по оси X, сосед с запада", 22, 2, 2, "minecraft:oak_log[axis=x]", Want.EXACT,
                    "21 2 2 minecraft:polished_andesite"),
            new Cell("бревно по оси Z, сосед с юга", 25, 2, 2, "minecraft:oak_log[axis=z]", Want.EXACT,
                    "25 2 3 minecraft:polished_andesite"),
            new Cell("настенный факел", 28, 1, 2, "minecraft:wall_torch[facing=north]", Want.EXACT,
                    "28 1 3 minecraft:polished_andesite"),
            new Cell("кнопка на стене", 31, 1, 2, "minecraft:stone_button[face=wall,facing=north]", Want.EXACT,
                    "31 1 3 minecraft:polished_andesite"),
            new Cell("камень, сосед — сундук (клик с приседом, экран не открывается)", 34, 2, 2, "minecraft:stone", Want.EXACT,
                    "34 2 3 minecraft:chest[facing=north]"),
            new Cell("светящийся лишайник", 37, 1, 2, "minecraft:glow_lichen[south=true]", Want.EXACT,
                    "37 1 3 minecraft:polished_andesite"),
            new Cell("плакучая лоза под блоком", new BlockPos(40, 1, 2), "minecraft:weeping_vines", Want.BLOCK,
                    new String[]{"40 2 2 minecraft:polished_andesite"}, null, -0.5D, -1.5D),
            new Cell("цепочка 1 (опора — готовый блок)", 43, 2, 2, "minecraft:stone", Want.EXACT, "42 2 2 minecraft:polished_andesite"),
            new Cell("цепочка 2 (опора — только что поставленный)", 44, 2, 2, "minecraft:stone", Want.EXACT),
            new Cell("цепочка 3", 45, 2, 2, "minecraft:stone", Want.EXACT),
            new Cell("цепочка 4", 46, 2, 2, "minecraft:stone", Want.EXACT),
            new Cell("камень в клетке с водой", new BlockPos(49, 0, 2), "minecraft:stone", Want.EXACT,
                    new String[]{"48 0 2 minecraft:polished_andesite", "50 0 2 minecraft:polished_andesite",
                            "49 0 1 minecraft:polished_andesite", "49 0 3 minecraft:polished_andesite"},
                    "minecraft:water", 1.0D, -1.0D),
            new Cell("три свечи на полу", 52, 0, 2, "minecraft:candle[candles=3]", Want.EXACT),
            new Cell("люк в верхней половине", 55, 2, 2, "minecraft:oak_trapdoor[half=top,facing=north]", Want.EXACT,
                    "55 2 3 minecraft:polished_andesite"),
            new Cell("наблюдатель на полу", 58, 0, 2, "minecraft:observer[facing=down]", Want.EXACT),
            new Cell("камень в воздухе без соседей", 61, 2, 2, "minecraft:stone", Want.EMPTY),
            new Cell("бревно в воздухе без соседей", 64, 2, 2, "minecraft:oak_log[axis=x]", Want.EMPTY),
            new Cell("двойная плита на полу", 67, 0, 2, "minecraft:smooth_stone_slab[type=double]", Want.EXACT),
            new Cell("верхняя плита под блоком", new BlockPos(70, 1, 2), "minecraft:smooth_stone_slab[type=top]", Want.EXACT,
                    new String[]{"70 2 2 minecraft:polished_andesite"}, null, -0.5D, -1.5D) };

    /** Клетка круга «выкл.»: без опции висящий камень обязан встать кликом в воздух. */
    private static final int FLOATING = 22;

    private int stage;
    private int cell;
    private int phase;
    private long nextAt;
    private long deadline;
    private long lastTick = Long.MIN_VALUE;
    private boolean failed;
    private boolean optionWas;
    private int clicks;
    private int airClicks;
    private int totalAir;
    private int totalClicks;
    private final AirClicks tap = new AirClicks();
    private SchematicPlacement placement;

    @Override
    public String name()
    {
        return "noair («Не ставить блоки в воздух»)";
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
        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);
        this.optionWas = LayerListConfigs.EP_NO_AIR_PLACE.getBooleanValue();

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "forceload add 990 -10 1080 30");

            for (BlockPos o : new BlockPos[]{REF, TARGET})
            {
                command(server, fill(o, -2, -1, -2, WIDTH, -1, 6, "minecraft:stone"));
                command(server, fill(o, -2, 0, -2, WIDTH, 5, 6, "minecraft:air"));
            }

            // Сначала опоры: факел, кнопка и лоза без них не удержались бы
            for (Cell c : CELLS)
            {
                for (String support : c.supports())
                {
                    String[] p = support.split(" ");
                    BlockPos at = new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                    command(server, set(REF, at, p[3]));
                    command(server, set(TARGET, at, p[3]));
                }
            }

            for (Cell c : CELLS)
            {
                command(server, set(REF, c.at(), c.state()));

                if (c.pre() != null)
                {
                    command(server, set(TARGET, c.at(), c.pre()));
                }
            }

            command(server, "tp @a " + (REF.getX() + 4.5D) + " " + (REF.getY() + 3) + " " + (REF.getZ() + 0.5D));
        });

        this.nextAt = Util.getMillis() + 3000L;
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

        switch (this.stage)
        {
            case 0 ->
            {
                mc.player.getAbilities().flying = true;
                mc.player.onUpdateAbilities();

                AreaSelection area = new AreaSelection();
                area.setName("dev-noair");
                area.addSubRegionBox(new Box(REF, REF.offset(WIDTH - 2, 3, 4), "main"), false);
                area.setExplicitOrigin(REF);
                LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area,
                        new LitematicaSchematic.SchematicSaveInfo(false, false, true, false), "dev", CovOut::log);
                this.placement = SchematicPlacement.createFor(schematic, TARGET, "dev-noair", true, true);
                DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
                LayerListConfigs.EP_ENABLED.setBooleanValue(true);
                LayerListConfigs.EP_DEBUG.setBooleanValue(true);
                epfOption("EP_ENABLED", true);
                epfOption("EP_DEBUG", true);
                Configs.Generic.EASY_PLACE_MODE.setBooleanValue(true);
                Configs.Generic.EASY_PLACE_SP_HANDLING.setBooleanValue(false);
                // LL_NOAIR_PROTOCOL=v3 | slab — проверка с протоколом Easy Place (по умолчанию без него)
                String protocol = System.getenv("LL_NOAIR_PROTOCOL");
                Configs.Generic.EASY_PLACE_PROTOCOL.setOptionListValue("v3".equals(protocol) ? EasyPlaceProtocol.V3
                        : "slab".equals(protocol) ? EasyPlaceProtocol.SLAB_ONLY : EasyPlaceProtocol.NONE);
                CovOut.log("[noair] протокол Easy Place: " + Configs.Generic.EASY_PLACE_PROTOCOL.getOptionListValue());
                this.tap.install(mc);
                this.option(false);
                this.cell = FLOATING;
                this.phase = 0;
                this.stage = 1;
                this.nextAt = now + 4000L;
            }
            // Круг «выкл.»: висящий камень встаёт, и встаёт кликом в воздух
            case 1 ->
            {
                Boolean placed = this.work(mc, server, now, CELLS[FLOATING], Want.EXACT);

                if (placed == null)
                {
                    return false;
                }

                this.check("выкл.: камень в воздухе без соседей встаёт", placed, "в мире " + mc.level.getBlockState(TARGET.offset(CELLS[FLOATING].at())));
                this.check("выкл.: он встал кликом в воздух (перехват пакетов работает)", this.airClicks > 0,
                        "кликов " + this.clicks + ", в воздух " + this.airClicks);

                BlockPos pos = TARGET.offset(CELLS[FLOATING].at());
                server.execute(() -> command(server, "setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " minecraft:air"));
                this.option(true);
                this.cell = 0;
                this.phase = 0;
                this.stage = 2;
                this.nextAt = now + 1500L;
            }
            // Круг «вкл.»: все клетки по очереди
            case 2 ->
            {
                Cell c = CELLS[this.cell];
                Boolean ok = this.work(mc, server, now, c, c.want());

                if (ok == null)
                {
                    return false;
                }

                BlockPos pos = TARGET.offset(c.at());
                BlockState have = mc.level.getBlockState(pos);
                String detail = "в мире " + have + ", в схеме " + schematicState(pos) + ", кликов " + this.clicks;

                switch (c.want())
                {
                    case EMPTY -> this.check("вкл.: " + c.name() + " — клетка пустая, кликов не было",
                            ok && this.clicks == 0, detail);
                    default -> this.check("вкл.: " + c.name() + " — встал как в схеме", ok, detail);
                }

                this.check("вкл.: " + c.name() + " — ни одного клика в воздух", this.airClicks == 0,
                        "в воздух " + this.airClicks + " из " + this.clicks);

                if (c.name().contains("сундук"))
                {
                    this.check("вкл.: экран сундука не открылся", mc.screen == null, String.valueOf(mc.screen));
                }

                this.totalAir += this.airClicks;
                this.totalClicks += this.clicks;

                this.phase = 0;

                if (++this.cell >= CELLS.length)
                {
                    this.stage = 3;
                }

                this.nextAt = now + 300L;
            }
            // Снимки для глаз: без отладки в чате. Висящая клетка с пояснением над хотбаром и построенная цепочка
            case 3 ->
            {
                BlockPos floating = TARGET.offset(CELLS[FLOATING].at());

                switch (this.phase)
                {
                    case 0 ->
                    {
                        LayerListConfigs.EP_DEBUG.setBooleanValue(false);
                        epfOption("EP_DEBUG", false);
                        mc.gui.getChat().clearMessages(false);
                        server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f 0 40",
                                floating.getX() + 0.5D, floating.getY() + 1.0D, floating.getZ() - 1.0D)));
                        this.deadline = now + 2200L;
                        this.nextAt = now + 1200L;
                    }
                    case 1 ->
                    {
                        // Секунду «держим клавишу» над висящей клеткой: над хотбаром появляется пояснение
                        if (now < this.deadline)
                        {
                            long tick = mc.level.getGameTime();

                            if (tick != this.lastTick)
                            {
                                this.lastTick = tick;
                                this.aim(mc, floating);
                                WorldUtils.handleEasyPlace(mc);
                            }

                            return false;
                        }

                        this.check("вкл.: после «нажатий» висящая клетка осталась пустой", mc.level.getBlockState(floating).isAir(),
                                String.valueOf(mc.level.getBlockState(floating)));
                        shot(mc, "noair-no-support");
                        this.nextAt = now + 600L;
                    }
                    case 2 ->
                    {
                        // Вид на цепочку сбоку: четыре камня, поставленные один от другого от готового блока
                        BlockPos chain = TARGET.offset(44, 2, 2);
                        server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f",
                                chain.getX() - 2.5D, chain.getY() - 0.5D, chain.getZ() - 4.0D)));
                        this.nextAt = now + 1200L;
                    }
                    case 3 ->
                    {
                        this.lookAt(mc, Vec3.atCenterOf(TARGET.offset(45, 2, 2)));
                        mc.gui.getChat().clearMessages(false);
                        this.nextAt = now + 800L;
                    }
                    default ->
                    {
                        shot(mc, "noair-chain");
                        this.stage = 4;
                        this.nextAt = now + 600L;
                        return false;
                    }
                }

                ++this.phase;
            }
            default ->
            {
                this.check("вкл.: всего кликов в воздух — 0", this.totalAir == 0, this.totalAir + " из " + this.totalClicks);
                CovOut.log("[noair] кликов по блокам за круг «вкл.»: " + this.totalClicks);
                CovOut.log("[noair] итог: " + (this.failed ? "FAIL" : "OK"));
                return true;
            }
        }

        return false;
    }

    /**
     * Работа над одной клеткой: телепорт, клики Easy Place раз в тик до нужного исхода либо до срока, пауза на
     * долёт пакетов. {@code null} — ещё не закончили; иначе — получился ли ожидаемый исход.
     */
    private Boolean work(Minecraft mc, MinecraftServer server, long now, Cell c, Want want)
    {
        BlockPos pos = TARGET.offset(c.at());

        switch (this.phase)
        {
            case 0 ->
            {
                double x = pos.getX() + 0.5D;
                double y = pos.getY() + c.standDy();
                double z = pos.getZ() + c.standDz();
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f 0 40", x, y, z)));
                this.clicks = 0;
                this.airClicks = 0;
                this.tap.reset();
                this.deadline = 0L;
                this.phase = 1;
                this.nextAt = now + 800L;
                return null;
            }
            case 1 ->
            {
                long tick = mc.level.getGameTime();

                if (tick == this.lastTick)
                {
                    return null;
                }

                this.lastTick = tick;
                this.drain(mc);

                if (this.deadline == 0L)
                {
                    this.deadline = now + (want == Want.EMPTY ? EMPTY_MS : PLACE_MS);
                    CovOut.log("[noair] клетка «" + c.name() + "» " + pos.toShortString() + ": схема " + schematicState(pos)
                            + ", мир " + mc.level.getBlockState(pos));
                }

                if ((want != Want.EMPTY && matches(mc, pos, want)) || now >= this.deadline)
                {
                    this.phase = 2;
                    this.nextAt = now + 500L;
                    return null;
                }

                this.snapshot(mc, pos);
                this.aim(mc, pos);
                WorldUtils.handleEasyPlace(mc);
                return null;
            }
            default ->
            {
                this.drain(mc);
                return want == Want.EMPTY ? emptyLike(mc.level.getBlockState(pos), c) : matches(mc, pos, want);
            }
        }
    }

    private static boolean emptyLike(BlockState have, Cell c)
    {
        return have.isAir();
    }

    private static boolean matches(Minecraft mc, BlockPos pos, Want want)
    {
        BlockState schematic = schematicState(pos);
        BlockState have = mc.level.getBlockState(pos);

        if (schematic == null)
        {
            return false;
        }

        return want == Want.BLOCK ? have.is(schematic.getBlock()) : have.equals(schematic);
    }

    /** Что стояло в клетке и вокруг неё перед кликом: по этому снимку пакет и судится. */
    private void snapshot(Minecraft mc, BlockPos pos)
    {
        this.tap.snapshot(mc.level, pos, 1);
    }

    /** Пакеты кликов, ушедшие с прошлого шага: клик по клетке, которая перед ним была пустой, — «в воздух». */
    private void drain(Minecraft mc)
    {
        this.tap.drain(mc.level, line -> CovOut.log("[noair]   пакет: " + line));
        this.clicks = this.tap.clicks;
        this.airClicks = this.tap.air;
    }

    /** Взгляд в середину голограммы (у факела, кнопки, лишайника она не в середине клетки). */
    private void aim(Minecraft mc, BlockPos cell)
    {
        Level schematic = SchematicWorldHandler.getSchematicWorld();
        Vec3 aim = Vec3.atCenterOf(cell);

        if (schematic != null)
        {
            VoxelShape shape = schematic.getBlockState(cell).getShape(schematic, cell);

            if (! shape.isEmpty())
            {
                aim = shape.bounds().move(cell).getCenter();
            }
        }

        this.lookAt(mc, aim);
    }

    private void lookAt(Minecraft mc, Vec3 aim)
    {
        Vec3 eyes = mc.player.getEyePosition(1.0F);
        double dx = aim.x - eyes.x;
        double dy = aim.y - eyes.y;
        double dz = aim.z - eyes.z;
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    private void option(boolean on)
    {
        LayerListConfigs.EP_NO_AIR_PLACE.setBooleanValue(on);
        epfOption("EP_NO_AIR_PLACE", on);
        CovOut.log("[noair] «Не ставить блоки в воздух» = " + on);
    }

    /** С jar EPF+ в {@code run/mods} Easy Place ведёт он: его опции — рефлексией (без EPF+ — ничего). */
    private static void epfOption(String field, boolean value)
    {
        try
        {
            Object option = Class.forName("com.aell.easyplacefixplus.config.FixConfigs").getField(field).get(null);
            ((fi.dy.masa.malilib.config.options.ConfigBoolean) option).setBooleanValue(value);
            CovOut.log("[noair] EPF+: " + field + " = " + value);
        }
        catch (ClassNotFoundException ignored)
        {
        }
        catch (ReflectiveOperationException | LinkageError | ClassCastException e)
        {
            CovOut.log("[noair] EPF+: опции " + field + " нет — " + e);
        }
    }

    private static BlockState schematicState(BlockPos pos)
    {
        Level schematic = SchematicWorldHandler.getSchematicWorld();
        return schematic != null ? schematic.getBlockState(pos) : null;
    }

    private static String set(BlockPos origin, BlockPos c, String block)
    {
        BlockPos pos = origin.offset(c);
        return String.format(Locale.ROOT, "setblock %d %d %d %s", pos.getX(), pos.getY(), pos.getZ(), block);
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    private static void shot(Minecraft mc, String name)
    {
        CovOut.log("[noair] снимок " + name);
        Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), message -> {});
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log("[noair] " + (ok ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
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
            CovOut.log("[noair] команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }

        this.tap.remove();
        Configs.Generic.EASY_PLACE_MODE.setBooleanValue(false);
        LayerListConfigs.EP_DEBUG.setBooleanValue(false);
        LayerListConfigs.EP_NO_AIR_PLACE.setBooleanValue(this.optionWas);
        epfOption("EP_DEBUG", false);
        epfOption("EP_NO_AIR_PLACE", false);
    }
}
