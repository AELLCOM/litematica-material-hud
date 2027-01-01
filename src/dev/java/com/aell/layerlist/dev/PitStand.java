package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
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
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Стенд из ямок: общий каркас для {@code icewater} и {@code epfix}. Слева образец, с него снимается схема, справа — та же
 * площадка без проверяемых клеток. Выживание, встроенный сервер, настоящие пакеты; раз в тик зовётся обработчик Easy
 * Place, как при зажатой клавише, пока клетки станции не совпадут со схемой. Итог сверяется с миром СЕРВЕРА: сами
 * клетки, лишние блоки вокруг, расход предметов, пакеты копания. С jar EPF+ в {@code run/mods} проверяется его движок.
 */
@Environment(EnvType.CLIENT)
abstract class PitStand implements CovJob
{
    static final BlockPos REF = new BlockPos(1200, 100, 0);
    static final BlockPos TARGET = new BlockPos(1200, 100, 20);
    static final int STEP = 8;
    static final String WALL = "minecraft:polished_andesite";

    enum Want { EXACT, BLOCK, EMPTY, ICE, DRY, KEEP }

    /** Своя проверка станции по миру сервера: {@code null} — всё верно, иначе что не так. */
    interface Check
    {
        @Nullable String run(ServerLevel world, BlockPos origin, ServerPlayer player);
    }

    /** Своё действие клиента вместо обработчика Easy Place: зовётся раз в тик, {@code call} — номер вызова. */
    interface Act
    {
        void run(Minecraft mc, BlockPos origin, int call);
    }

    static final class Station
    {
        final String name;
        final List<String> cells = new ArrayList<>();
        final List<String> both = new ArrayList<>();
        final List<String> refOnly = new ArrayList<>();
        final List<String> worldOnly = new ArrayList<>();
        final List<String> kit = new ArrayList<>();
        Want want = Want.EXACT;
        String mode = "survival";
        double x = 2.5D;
        double y = 1.0D;
        double z = 1.5D;
        long ms = 9000L;
        boolean click;
        boolean option = true;
        boolean noAir;
        /** Та же ямка, что у прошлой станции: мир не перестраивается. */
        boolean same;
        int ice = -1;
        /** Взгляд не наводить на клетку: так и смотреть, как поставили. */
        boolean fixedLook;
        float yaw;
        float pitch = 60.0F;
        int slot = 4;
        /** Опции Easy Place на время станции: поле настроек → значение. */
        final Map<String, Boolean> opts = new LinkedHashMap<>();
        final List<Check> checks = new ArrayList<>();
        final List<String> summon = new ArrayList<>();
        @Nullable Act act;
        /** Наводиться по очереди на все недоделанные клетки, а не ждать первую (растения, растяжки). */
        boolean sweep;
        /** Точка прицела от угла ямки вместо середины клетки (сущности). */
        @Nullable Vec3 aim;
        /** Удары по блокам считаются ошибкой. */
        boolean noDigs;
        /** Сколько отмен удара допустимо: сервер ломает лёд сам, с первого удара, и ваниль отвечает отменой. */
        int aborts;
        /** Сервер отвечает отказом на каждый клик и каждый сломанный блок (защита территории). */
        boolean against;

        Station(String name) { this.name = name; }

        Station cell(int x, int y, int z, String state) { this.cells.add(x + " " + y + " " + z + " " + state); return this; }
        Station both(String... rows) { this.both.addAll(List.of(rows)); return this; }
        Station ref(String... rows) { this.refOnly.addAll(List.of(rows)); return this; }
        Station world(String... rows) { this.worldOnly.addAll(List.of(rows)); return this; }
        Station kit(String... rows) { this.kit.addAll(List.of(rows)); return this; }
        Station want(Want value) { this.want = value; return this; }
        Station at(double x, double y, double z) { this.x = x; this.y = y; this.z = z; return this; }
        Station ice(int count) { this.ice = count; return this; }
        Station opt(String field, boolean value) { this.opts.put(field, value); return this; }
        Station look(float yaw, float pitch) { this.fixedLook = true; this.yaw = yaw; this.pitch = pitch; return this; }
        Station check(Check check) { this.checks.add(check); return this; }
        Station act(Act act) { this.act = act; return this; }
        Station time(long ms) { this.ms = ms; return this; }
        Station mode(String mode) { this.mode = mode; return this; }
        /** Сущность образца: «тип x y z nbt», координаты от угла ямки; «<x y z>» в nbt — клетка мира. */
        Station summon(String row) { this.summon.add(row); return this; }
        Station sweep() { this.sweep = true; return this; }
        Station aim(double x, double y, double z) { this.aim = new Vec3(x, y, z); return this; }
        Station noDigs() { this.noDigs = true; return this; }
        Station against() { this.against = true; return this; }

        /** Стенки вокруг прямоугольника клеток на высотах 0..top. */
        Station pit(int x1, int z1, int x2, int z2, int top)
        {
            for (int y = 0; y <= top; ++y)
            {
                for (int x = x1 - 1; x <= x2 + 1; ++x)
                {
                    for (int z = z1 - 1; z <= z2 + 1; ++z)
                    {
                        if (x < x1 || x > x2 || z < z1 || z > z2)
                        {
                            this.both.add(x + " " + y + " " + z + " " + WALL);
                        }
                    }
                }
            }

            return this;
        }
    }

    /** Метка в логе: {@code [icewater]}. */
    abstract String tag();

    abstract List<Station> stations();

    private static volatile boolean against;
    private static boolean hooked;

    /** Клик, который клиент предсказал, а сервер отверг, — то, что мод считает отказом. */
    private static void hook()
    {
        if (! hooked)
        {
            hooked = true;
            net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) ->
                    against && ! world.isClientSide() ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
            net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> ! against);
        }
    }

    /** Сколько раз с начала станции игрок начинал бить блок. */
    int strikes()
    {
        return (int) this.digs.seen.stream().filter(row -> row.equals("начал")).count();
    }

    /** Снимать схему вместе с сущностями. */
    boolean entities()
    {
        return false;
    }

    /** Опции на всё время стенда (поле настроек → значение). */
    void setup() {}

    /** Дополнительные проверки станции. */
    void extra(Station s, int iceLeft) {}

    private final List<Station> stations = new ArrayList<>(this.stations());
    final AirClicks tap = new AirClicks();
    private final Digs digs = new Digs();
    private final int[] slots = new int[this.stations.size()];
    private int index;
    private int phase;
    private int stage;
    private long nextAt;
    private long deadline;
    private long startedAt;
    private long doneAt;
    private long lastTick = Long.MIN_VALUE;
    private int calls;
    private boolean failed;
    private int passed;
    private int fails;
    private SchematicPlacement placement;
    /** Какими опции были до станции. */
    private final Map<String, Boolean> was = new LinkedHashMap<>();

    @Override
    public boolean begin(Minecraft mc)
    {
        MinecraftServer server = mc.getSingleplayerServer();

        if (server == null || mc.player == null)
        {
            return false;
        }

        // LL_ICE_ONLY / LL_PIT_ONLY=часть названия — прогнать только подходящие станции (вместе с их ямкой); несколько — через «|»
        String only = System.getenv("LL_PIT_ONLY") != null ? System.getenv("LL_PIT_ONLY") : System.getenv("LL_ICE_ONLY");

        if (only != null && ! only.isBlank())
        {
            List<String> parts = List.of(only.replace('_', ' ').split("\\|"));
            this.stations.removeIf(s -> parts.stream().noneMatch(s.name::contains));

            if (this.stations.isEmpty())
            {
                CovOut.log("[" + this.tag() + "] итог: OK, подходящих станций нет");
                return false;
            }
        }

        for (SchematicPlacement old : new ArrayList<>(DataManager.getSchematicPlacementManager().getAllSchematicsPlacements()))
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(old);
        }

        hook();
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);
        int last = -1;

        for (int i = 0; i < this.stations.size(); ++i)
        {
            last = this.stations.get(i).same && last >= 0 ? last : last + 1;
            this.slots[i] = last;
        }

        int width = (last + 1) * STEP;

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "gamerule random_tick_speed 0");
            command(server, "gamerule fire_spread_radius_around_player 0");
            command(server, "gamerule tnt_explodes false");
            command(server, "kill @e[type=!player,x=1190,y=90,z=-10,dx=" + (width + 30) + ",dy=40,dz=60]");
            command(server, "forceload add 1190 -10 " + (1200 + width + 10) + " 40");

            for (BlockPos o : new BlockPos[]{REF, TARGET})
            {
                for (int x = 0; x < width; x += 64)
                {
                    int to = Math.min(width, x + 63);
                    command(server, fill(o, x, -1, -4, to, -1, 9, "minecraft:stone"));
                    command(server, fill(o, x, 0, -4, to, 6, 9, "minecraft:air"));
                }
            }

            for (int i = 0; i < this.stations.size(); ++i)
            {
                Station s = this.stations.get(i);

                for (String row : s.both)
                {
                    set(server, REF, this.slots[i], row);
                    set(server, TARGET, this.slots[i], row);
                }

                for (String row : s.refOnly)
                {
                    set(server, REF, this.slots[i], row);
                }

                for (String row : s.summon)
                {
                    String[] e = row.split(" ", 5);
                    command(server, String.format(Locale.ROOT, "summon %s %.4f %.4f %.4f %s", e[0], REF.getX() + this.slots[i] * STEP + Double.parseDouble(e[1]),
                            REF.getY() + Double.parseDouble(e[2]), REF.getZ() + Double.parseDouble(e[3]), e.length > 4 ? absolute(e[4], this.slots[i]) : ""));
                }

                if (! s.same)
                {
                    for (String row : s.cells)
                    {
                        set(server, REF, this.slots[i], row);
                    }

                    for (String row : s.worldOnly)
                    {
                        set(server, TARGET, this.slots[i], row);
                    }
                }
            }

            command(server, "tp @a " + (REF.getX() + 4.5D) + " " + (REF.getY() + 8) + " " + (REF.getZ() + 10.5D));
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

        if (this.stage == 0)
        {
            AreaSelection area = new AreaSelection();
            area.setName("dev-" + this.tag());
            area.addSubRegionBox(new Box(REF.offset(0, -1, 0), REF.offset((this.slots[this.stations.size() - 1] + 1) * STEP - 1, 4, 7), "main"), false);
            area.setExplicitOrigin(REF);
            // С мира сервера: ряд станций длинный, и дальние чанки к клиенту могли ещё не прийти
            LitematicaSchematic schematic = server.submit(() -> LitematicaSchematic.createFromWorld(server.overworld(), area,
                    new LitematicaSchematic.SchematicSaveInfo(false, false, ! this.entities(), false), "dev", CovOut::log)).join();
            this.placement = SchematicPlacement.createFor(schematic, TARGET, "dev-" + this.tag(), true, true);
            DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
            DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
            both("EP_ENABLED", true);
            both("EP_DEBUG", true);
            both("EP_SKIP_WRONG", true);
            this.setup();
            Configs.Generic.EASY_PLACE_MODE.setBooleanValue(true);
            Configs.Generic.EASY_PLACE_SP_HANDLING.setBooleanValue(false);
            Configs.Generic.EASY_PLACE_PROTOCOL.setOptionListValue(EasyPlaceProtocol.NONE);
            this.tap.install(mc);
            this.digs.install(mc);
            this.stage = 1;
            this.nextAt = now + 4000L;
            return false;
        }

        if (this.index >= this.stations.size())
        {
            CovOut.log("[" + this.tag() + "] итог: " + (this.failed ? "FAIL" : "OK") + ", проверок " + this.passed + ", провалов " + this.fails);
            return true;
        }

        this.run(mc, server, now, this.stations.get(this.index));
        return false;
    }

    private void run(Minecraft mc, MinecraftServer server, long now, Station s)
    {
        int slot = this.slots[this.index];

        switch (this.phase)
        {
            case 0 ->
            {
                both("EP_ICE_WATER", s.option);
                both("EP_NO_AIR_PLACE", s.noAir);
                s.opts.forEach((field, value) -> {
                    this.was.putIfAbsent(field, read(field));
                    both(field, value);
                });
                double x = TARGET.getX() + slot * STEP + s.x;
                double y = TARGET.getY() + s.y;
                double z = TARGET.getZ() + s.z;
                server.execute(() -> {
                    command(server, "gamemode " + s.mode + " @a");
                    command(server, "clear @a");

                    for (String row : s.kit)
                    {
                        String[] p = row.split(" ", 2);
                        command(server, "item replace entity @a " + p[0] + " with " + p[1]);
                    }

                    if (s.same)
                    {
                        for (String row : s.worldOnly)
                        {
                            set(server, TARGET, slot, row);
                        }
                    }

                    command(server, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, y, z, s.yaw, s.pitch));
                });
                mc.player.getInventory().setSelectedSlot(s.click ? 1 : s.slot);
                this.calls = 0;
                against = s.against;
                this.phase = 1;
                this.nextAt = now + 1200L;
            }
            case 1 ->
            {
                long tick = mc.level.getGameTime();

                if (tick == this.lastTick)
                {
                    return;
                }

                this.lastTick = tick;

                if (this.calls == 0)
                {
                    this.tap.reset();
                    this.digs.reset();
                    this.startedAt = now;
                    this.doneAt = 0L;
                    this.deadline = now + s.ms;
                    CovOut.log("[" + this.tag() + "] станция «" + s.name + "»");
                }

                this.tap.drain(mc.level, null);
                BlockPos next = this.unmatched(mc, s, slot);

                if (next == null || now >= this.deadline)
                {
                    this.doneAt = now;
                    this.phase = 2;
                    this.nextAt = now + 900L;
                    return;
                }

                this.tap.snapshot(mc.level, next, 1);

                if (! s.fixedLook)
                {
                    this.aim(mc, next, s.aim == null ? null : s.aim.add(Vec3.atLowerCornerOf(TARGET.offset(slot * STEP, 0, 0))));
                }

                if (s.act != null)
                {
                    s.act.run(mc, TARGET.offset(slot * STEP, 0, 0), this.calls);
                }
                else if (! s.click || this.calls == 0)
                {
                    WorldUtils.handleEasyPlace(mc);
                }

                ++this.calls;

                if (this.calls == 30 && this.tap.clicks == 0 && s.want != Want.EMPTY && s.act == null)
                {
                    this.explain(mc, next);
                }
            }
            default ->
            {
                this.tap.drain(mc.level, null);
                this.judge(mc, server, s, slot);
                this.was.forEach(PitStand::both);
                this.was.clear();
                this.phase = 0;
                ++this.index;
                this.nextAt = now + 300L;
            }
        }
    }

    /** Тридцать тиков без единого клика: что видит Easy Place на этой клетке. */
    private void explain(Minecraft mc, BlockPos next)
    {
        var schematic = SchematicWorldHandler.getSchematicWorld();

        if (schematic == null)
        {
            return;
        }

        double range = fi.dy.masa.litematica.util.EasyPlaceUtils.getValidBlockRange(mc);
        var trace = fi.dy.masa.litematica.util.RayTraceUtils.getGenericTrace(mc.level, mc.player, range, true, false, false);
        BlockState wanted = schematic.getBlockState(next);
        CovOut.log("[" + this.tag() + "] кликов нет: клетка " + next.toShortString() + ", схема " + wanted + ", мир " + mc.level.getBlockState(next)
                + ", предмет " + fi.dy.masa.litematica.materials.MaterialCache.getInstance().getRequiredBuildItemForState(wanted, schematic, next)
                + ", прицел " + (trace == null ? "—" : trace.getHitType() + " " + trace.getBlockHitResult().getBlockPos().toShortString()
                + " " + trace.getBlockHitResult().getLocation()) + ", взгляд мира " + (mc.hitResult == null ? "—" : mc.hitResult.getLocation())
                + ", контур " + wanted.getShape(schematic, next).toAabbs());
    }

    /** Первая клетка станции, которая ещё не как в схеме; для станций «ждёт» — всегда первая. */
    private BlockPos unmatched(Minecraft mc, Station s, int slot)
    {
        if (s.cells.isEmpty())
        {
            return TARGET.offset(slot * STEP + 2, 0, 2);
        }

        List<BlockPos> left = new ArrayList<>();

        for (String row : s.cells)
        {
            BlockPos pos = at(TARGET, slot, row);

            if (s.want == Want.EMPTY || s.want == Want.ICE || s.want == Want.DRY || s.want == Want.KEEP
                    || ! matches(mc.level.getBlockState(pos), schematicState(pos), s.want))
            {
                left.add(pos);
            }
        }

        return left.isEmpty() ? null : left.get(s.sweep ? this.calls / 8 % left.size() : 0);
    }

    private static boolean matches(BlockState have, BlockState want, Want how)
    {
        return want != null && (have.equals(want) || (how == Want.BLOCK && have.is(want.getBlock()))
                || (how == Want.BLOCK && have.is(Blocks.KELP) && want.is(Blocks.KELP_PLANT)));
    }

    private void judge(Minecraft mc, MinecraftServer server, Station s, int slot)
    {
        long ms = this.doneAt - this.startedAt;
        List<String> wrong = new ArrayList<>();
        List<String> stray = new ArrayList<>();
        int[] left = new int[1];
        server.submit(() -> {
            Level world = server.overworld();

            for (String row : s.cells)
            {
                BlockPos pos = at(TARGET, slot, row);
                BlockState have = world.getBlockState(pos);
                BlockState want = world.getBlockState(at(REF, slot, row));
                boolean ok = switch (s.want)
                {
                    case EMPTY -> have.isAir();
                    case ICE -> have.is(Blocks.ICE);
                    case DRY -> have.is(want.getBlock()) && ! have.equals(want);
                    case KEEP -> true;
                    default -> matches(have, want, s.want);
                };

                if (! ok)
                {
                    wrong.add(pos.toShortString() + ": " + have + " вместо " + want);
                }
            }

            BlockPos o = TARGET.offset(slot * STEP, 0, 0);
            // Что стенд сам поставил только в мире, — не лишнее
            java.util.Set<BlockPos> own = new java.util.HashSet<>();
            s.worldOnly.forEach(row -> own.add(at(TARGET, slot, row)));

            for (BlockPos pos : BlockPos.betweenClosed(o.offset(0, -1, 0), o.offset(STEP - 1, 4, 7)))
            {
                BlockState have = world.getBlockState(pos);
                BlockState want = world.getBlockState(pos.offset(REF.getX() - TARGET.getX(), 0, REF.getZ() - TARGET.getZ()));

                if (! have.isAir() && want.isAir() && ! own.contains(pos))
                {
                    stray.add(pos.toShortString() + ": " + have);
                }
            }

            for (var player : server.getPlayerList().getPlayers())
            {
                left[0] += player.getInventory().countItem(Items.ICE);

                for (Check check : s.checks)
                {
                    String bad = check.run((ServerLevel) world, o, player);

                    if (bad != null)
                    {
                        wrong.add(bad);
                    }
                }
            }
        }).join();

        String kit = "лёд осталось " + left[0] + ", удары: " + this.digs.summary() + ", " + ms + " мс";
        this.check(s.name, wrong.isEmpty(), wrong.isEmpty() ? kit : String.join("; ", wrong) + "; " + kit);
        this.check(s.name + " — вокруг ничего лишнего", stray.isEmpty(), String.join("; ", stray));
        this.check(s.name + " — удар без отмены", this.digs.aborts <= s.aborts, this.digs.summary());

        if (s.noDigs)
        {
            this.check(s.name + " — ничего не копали", this.digs.seen.isEmpty(), this.digs.summary());
        }

        this.extra(s, left[0]);

        if (s.noAir)
        {
            this.check(s.name + " — ни одного клика в воздух", this.tap.air == 0, "в воздух " + this.tap.air + " из " + this.tap.clicks);
        }

        if (this.index == 0)
        {
            Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), message -> {});
        }
    }

    private void aim(Minecraft mc, BlockPos cell, @Nullable Vec3 own)
    {
        Level schematic = SchematicWorldHandler.getSchematicWorld();
        Vec3 aim = own != null ? own : Vec3.atCenterOf(cell);

        if (schematic != null && own == null)
        {
            BlockState state = schematic.getBlockState(cell);
            VoxelShape shape = state.getShape(schematic, cell);

            if (! shape.isEmpty() && ! (state.getBlock() instanceof LiquidBlock))
            {
                aim = shape.bounds().move(cell).getCenter();
            }
        }

        Vec3 eyes = mc.player.getEyePosition(1.0F);
        double dx = aim.x - eyes.x;
        double dy = aim.y - eyes.y;
        double dz = aim.z - eyes.z;
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    /** Опция у Material HUD и, если рядом jar EPF+, у него: движок ведёт он. */
    static void both(String field, boolean value)
    {
        for (String owner : new String[]{"com.aell.layerlist.config.LayerListConfigs", "com.aell.easyplacefixplus.config.FixConfigs"})
        {
            try
            {
                Object option = Class.forName(owner).getField(field).get(null);
                ((fi.dy.masa.malilib.config.options.ConfigBoolean) option).setBooleanValue(value);
            }
            catch (ClassNotFoundException ignored)
            {
            }
            catch (ReflectiveOperationException | LinkageError | ClassCastException e)
            {
                CovOut.log("[стенд] опции " + field + " нет у " + owner + ": " + e);
            }
        }
    }

    private static boolean read(String field)
    {
        try
        {
            Object option = Class.forName("com.aell.layerlist.config.LayerListConfigs").getField(field).get(null);
            return ((fi.dy.masa.malilib.config.options.ConfigBoolean) option).getBooleanValue();
        }
        catch (ReflectiveOperationException | LinkageError | ClassCastException e)
        {
            CovOut.log("[стенд] опция " + field + " не прочиталась: " + e);
            return false;
        }
    }

    private static BlockState schematicState(BlockPos pos)
    {
        Level schematic = SchematicWorldHandler.getSchematicWorld();
        return schematic != null ? schematic.getBlockState(pos) : null;
    }

    private static BlockPos at(BlockPos origin, int slot, String row)
    {
        String[] p = row.split(" ");
        return origin.offset(slot * STEP + Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
    }

    /** В данных сущности «<x y z>» от угла ямки → «[I;x,y,z]» в мире образца. */
    private static String absolute(String nbt, int slot)
    {
        return java.util.regex.Pattern.compile("<(-?\\d+) (-?\\d+) (-?\\d+)>").matcher(nbt).replaceAll(m -> "[I;"
                + (REF.getX() + slot * STEP + Integer.parseInt(m.group(1))) + "," + (REF.getY() + Integer.parseInt(m.group(2))) + ","
                + (REF.getZ() + Integer.parseInt(m.group(3))) + "]");
    }

    private static void set(MinecraftServer server, BlockPos origin, int slot, String row)
    {
        BlockPos pos = at(origin, slot, row);
        command(server, String.format(Locale.ROOT, "setblock %d %d %d %s", pos.getX(), pos.getY(), pos.getZ(), row.split(" ", 4)[3]));
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    final void check(String what, boolean ok, String detail)
    {
        CovOut.log("[" + this.tag() + "] " + (ok ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
        this.failed |= ! ok;
        this.passed += ok ? 1 : 0;
        this.fails += ok ? 0 : 1;
    }

    static void command(MinecraftServer server, String command)
    {
        try
        {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
        }
        catch (RuntimeException e)
        {
            CovOut.log("[стенд] команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }

        against = false;
        this.tap.remove();
        this.digs.remove();
        Configs.Generic.EASY_PLACE_MODE.setBooleanValue(false);
        both("EP_DEBUG", false);
        both("EP_ICE_WATER", false);
        both("EP_NO_AIR_PLACE", false);
        this.was.forEach(PitStand::both);
    }

    /** Пакеты копания, ушедшие на сервер: начал, отменил, закончил. */
    private static final class Digs extends ChannelOutboundHandlerAdapter
    {
        private static final String NAME = "dev_digs";
        private final ConcurrentLinkedQueue<String> seen = new ConcurrentLinkedQueue<>();
        private Channel channel;
        volatile int aborts;

        void install(Minecraft mc)
        {
            try
            {
                Connection connection = mc.getConnection().getConnection();

                for (Field field : Connection.class.getDeclaredFields())
                {
                    if (field.getType() == Channel.class)
                    {
                        field.setAccessible(true);
                        this.channel = (Channel) field.get(connection);
                    }
                }

                if (this.channel.pipeline().get(NAME) != null)
                {
                    this.channel.pipeline().remove(NAME);
                }

                this.channel.pipeline().addBefore("packet_handler", NAME, this);
            }
            catch (ReflectiveOperationException | RuntimeException e)
            {
                CovOut.log("[стенд] перехват пакетов копания не поставить: " + e);
            }
        }

        void remove()
        {
            try
            {
                if (this.channel != null && this.channel.pipeline().get(NAME) != null)
                {
                    this.channel.pipeline().remove(NAME);
                }
            }
            catch (RuntimeException ignored)
            {
            }
        }

        void reset()
        {
            this.seen.clear();
            this.aborts = 0;
        }

        String summary()
        {
            return this.seen.isEmpty() ? "нет" : String.join(" ", this.seen);
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception
        {
            if (msg instanceof ServerboundPlayerActionPacket packet)
            {
                switch (packet.getAction())
                {
                    case START_DESTROY_BLOCK -> this.seen.add("начал");
                    case STOP_DESTROY_BLOCK -> this.seen.add("закончил");
                    case ABORT_DESTROY_BLOCK ->
                    {
                        this.seen.add("ОТМЕНИЛ");
                        ++this.aborts;
                    }
                    default ->
                    {
                    }
                }
            }

            super.write(ctx, msg, promise);
        }
    }
}
