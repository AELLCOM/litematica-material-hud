package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.verify.LayerVerifier;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.util.LayerMode;
import fi.dy.masa.malilib.util.position.LayerRange;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;

/**
 * Режим {@code tickcost} (28.12.2026, жалоба «задержка между мышкой и игрой при стройке»): сколько длится каждый тик счёта
 * материалов и проверки блоков на настоящей схеме ({@code LL_TICK_FILE}) с настройками игрока. Тик идёт в потоке рендера:
 * всё, что он стоит, — это кадр, который на столько же позже.
 */
@Environment(EnvType.CLIENT)
public final class TickCostTest implements CovJob
{
    private static final BlockPos REF = new BlockPos(800, Integer.parseInt(System.getenv().getOrDefault("LL_TICK_Y", "70")), 0);
    private static final int CALLS = Integer.parseInt(System.getenv().getOrDefault("LL_TICK_CALLS", "300"));

    private int stage;
    private long nextAt;
    private SchematicPlacement placement;

    @Override
    public String name()
    {
        return "tickcost (цена одного тика счёта на большой схеме)";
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

        LayerListConfigs.HUD_ENABLED = true;
        LayerListConfigs.REFRESH_INTERVAL.setIntegerValue(20);
        LayerListConfigs.BLOCKS_PER_TICK.setIntegerValue(250_000);
        LayerListConfigs.GHOST_HIDE_UNSUPPORTED.setBooleanValue(true);
        LayerListConfigs.GHOST_SUPPORT_FROM_LAYERS.setBooleanValue(true);
        LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(true);
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "tp @a " + (REF.getX() + 90) + " 180 " + (REF.getZ() + 90) + " 0 60"));
        this.nextAt = Util.getMillis() + 6000L;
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
        if (this.waiting() || mc.player == null || mc.level == null)
        {
            return false;
        }

        if (this.stage == 0)
        {
            Path file = Path.of(System.getenv("LL_TICK_FILE"));
            LitematicaSchematic schematic = LitematicaSchematic.createFromFile(file.getParent(), file.getFileName().toString());
            this.placement = SchematicPlacement.createFor(schematic, REF, "dev-tickcost", true, true);
            DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
            this.stage = 1;
            this.nextAt = Util.getMillis() + 15_000L;
            return false;
        }

        if (this.stage == 1)
        {
            this.measure(mc, "вся схема", LayerMode.ALL);
            this.measure(mc, "один слой", LayerMode.SINGLE_LAYER);
        }

        if (this.stage == 1)
        {
            this.measure(mc, "слои 175-292", LayerMode.LAYER_RANGE);
            this.stage = 2;
        }

        // Сверка: мир у схемы меняется случайно, счёт с готовыми чанками обязан совпасть с полным
        if (this.stage % 2 == 0)
        {
            if (this.stage / 2 > ROUNDS)
            {
                CovOut.log("[tickcost] сверка: " + (this.wrong == 0 ? "OK, расхождений нет" : "FAIL, расхождений " + this.wrong) + ", кругов " + ROUNDS);
                return true;
            }

            this.change(mc);
            ++this.stage;
            this.nextAt = Util.getMillis() + 3_600L;
            return false;
        }

        this.compare(mc);
        ++this.stage;
        return false;
    }

    private void measure(Minecraft mc, String what, LayerMode mode)
    {
        LayerRange range = DataManager.getRenderLayerRange();
        range.setLayerMode(mode);
        range.setAxis(Direction.Axis.Y);

        if (mode == LayerMode.SINGLE_LAYER)
        {
            range.setLayerSingle(REF.getY() + 20);
        }

        if (mode == LayerMode.LAYER_RANGE)
        {
            range.setLayerRangeMin(Integer.parseInt(System.getenv().getOrDefault("LL_TICK_MIN", "175")));
            range.setLayerRangeMax(292);
        }

        LayerCountManager hud = LayerCountManager.getInstance();
        LayerVerifier verifier = LayerVerifier.getInstance();
        this.report(what + ", прогрев", times(CALLS / 2, () -> hud.onClientTick(mc)));
        this.report(what + ", список материалов", times(CALLS, () -> hud.onClientTick(mc)));
        // Стройка: блок ставится каждые два тика — и счёт, закончив, сразу начинает заново
        int[] tick = {0};
        double[][] building = {null};
        sampled(() -> building[0] = times(CALLS, () ->
        {
            if (++tick[0] % 2 == 0)
            {
                hud.blocksChanged();
                hud.onWorldBlockChanged(REF.offset(tick[0] % 16, 110, 3));
            }

            hud.onClientTick(mc);
        }));
        this.report(what + ", во время стройки", building[0]);
        this.oneChunk(mc, hud, what);
        // Опоры соседнего слоя для голограмм: свой обход слоёв, тоже в потоке рендера
        int[] at = {0};
        this.report(what + ", опоры голограмм во время стройки", times(CALLS, () ->
        {
            if (++at[0] % 2 == 0)
            {
                com.aell.layerlist.ghost.GhostSupport.onBlockChanged(REF.offset(30 + at[0] % 16, 40, 33));
            }

            com.aell.layerlist.ghost.GhostSupport.onClientTick(mc);
        }));
        CovOut.log("[tickcost] " + what + ": слои " + range.getMinLayerBoundary() + ".." + range.getMaxLayerBoundary() + ", опор вне слоя "
                + com.aell.layerlist.ghost.GhostSupport.supportCount());
        this.report(what + ", проверка блоков", times(CALLS / 3, () -> verifier.onClientTick(mc)));
        CovOut.log("[tickcost] " + what + ": блоков " + hud.getBlocksTotal() + ", не поставлено " + hud.getBlocksMissing());
    }

    private static final int ROUNDS = Integer.parseInt(System.getenv().getOrDefault("LL_TICK_ROUNDS", "8"));
    private final java.util.Random random = new java.util.Random(28L);
    private int wrong;

    /** Случайные клетки схемы у игрока: поставить как в схеме, не то или сломать. */
    private void change(Minecraft mc)
    {
        var world = fi.dy.masa.litematica.world.SchematicWorldHandler.getSchematicWorld();
        MinecraftServer server = mc.getSingleplayerServer();
        BlockPos at = mc.player.blockPosition();
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> set = new java.util.HashMap<>();

        for (int i = 0; i < 60_000 && set.size() < 80; ++i)
        {
            BlockPos pos = new BlockPos(at.getX() - 40 + this.random.nextInt(80), (i % 2 == 0 ? DataManager.getRenderLayerRange().getMinLayerBoundary() - 1 + this.random.nextInt(3) : 170 + this.random.nextInt(110)), at.getZ() - 40 + this.random.nextInt(80));
            var state = world.getBlockState(pos);

            if (! state.isAir())
            {
                int kind = this.random.nextInt(10);
                set.put(pos, kind < 6 ? state : kind < 8 ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()
                        : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
        }

        this.changed = set.size();
        server.execute(() -> set.forEach((pos, state) -> server.overworld().setBlock(pos, state, 2 | 16)));
    }

    private int changed;

    private void compare(Minecraft mc)
    {
        LayerCountManager hud = LayerCountManager.getInstance();
        long at = System.nanoTime();
        Object[] fast = this.count(mc, hud);
        double fastMs = (System.nanoTime() - at) / 1e6;
        int reused = reused(hud);
        LayerCountManager.forceFull = true;
        at = System.nanoTime();
        Object[] full = this.count(mc, hud);
        double fullMs = (System.nanoTime() - at) / 1e6;
        LayerCountManager.forceFull = false;
        this.count(mc, hud);
        String[] names = {"всего", "не хватает", "не то", "данные: всего", "данные: не хватает", "данные: не то", "скрыто"};
        StringBuilder bad = new StringBuilder();

        for (int i = 0; i < names.length; ++i)
        {
            if (! java.util.Objects.equals(fast[i], full[i]))
            {
                bad.append(names[i]).append(' ');
            }
        }

        if (! bad.isEmpty())
        {
            ++this.wrong;
        }

        // Опоры соседнего слоя: по чанкам и крайним слоям — против перебора всего диапазона, как было
        var had = com.aell.layerlist.ghost.GhostSupport.cellsForTest();
        var want = com.aell.layerlist.ghost.GhostSupport.everythingForTest(mc.level);

        if (! had.equals(want))
        {
            bad.append("опоры голограмм ").append(had.size()).append(" вместо ").append(want.size()).append(' ');
            ++this.wrong;
        }

        CovOut.log("[tickcost] круг " + this.stage / 2 + ": опор вне слоя " + want.size());
        CovOut.log(String.format(Locale.ROOT, "[tickcost] круг %d: изменено %d, готовых чанков %d, %.1f мс против %.1f; не поставлено %d, скрыто %s; %s",
                this.stage / 2, this.changed, reused, fastMs, fullMs, hud.getBlocksMissing(), full[6], bad.isEmpty() ? "совпало" : "РАСХОЖДЕНИЕ: " + bad));
    }

    private Object[] count(Minecraft mc, LayerCountManager hud)
    {
        hud.markDirty();

        do
        {
            hud.onClientTick(mc);
        }
        while (flag(hud, "counting") || flag(hud, "dirty"));

        Object snap = field(hud, "pinned");
        String[] parts = {"total", "missing", "mismatch", "dataTotal", "dataMissing", "dataMismatch", "blocksHidden"};
        Object[] out = new Object[parts.length];

        for (int i = 0; i < parts.length; ++i)
        {
            out[i] = field(snap, parts[i]);
        }

        return out;
    }

    private static int reused(LayerCountManager hud)
    {
        return (Integer) field(hud, "talliesReused");
    }

    private static boolean flag(LayerCountManager hud, String name)
    {
        return (Boolean) field(hud, name);
    }

    private static Object field(Object of, String name)
    {
        try
        {
            var field = of.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        }
        catch (ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /** Кто занимает поток в долгих тиках: снимок стека раз в полмиллисекунды, самые частые наши места. */
    private static void sampled(Runnable work)
    {
        Thread client = Thread.currentThread();
        java.util.Map<String, Integer> hits = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.concurrent.atomic.AtomicBoolean on = new java.util.concurrent.atomic.AtomicBoolean(true);
        Thread sampler = new Thread(() ->
        {
            while (on.get())
            {
                StringBuilder key = new StringBuilder();
                int taken = 0;

                for (StackTraceElement frame : client.getStackTrace())
                {
                    if (frame.getClassName().startsWith("com.aell.layerlist") && ! frame.getClassName().contains(".dev.") && taken++ < 4)
                    {
                        String name = frame.getClassName();
                        key.append(name.substring(name.lastIndexOf('.') + 1)).append('.').append(frame.getMethodName()).append(':')
                                .append(frame.getLineNumber()).append(" < ");
                    }
                }

                hits.merge(key.toString(), 1, Integer::sum);
                java.util.concurrent.locks.LockSupport.parkNanos(500_000L);
            }
        }, "tickcost-sampler");
        sampler.setDaemon(true);
        sampler.start();
        work.run();
        on.set(false);
        hits.entrySet().stream().filter(e -> ! e.getKey().isEmpty()).sorted((a, b) -> b.getValue() - a.getValue()).limit(12)
                .forEach(e -> CovOut.log("[tickcost]   " + e.getValue() + " × " + e.getKey()));
    }

    /** Цена одного чанка стройки: только пересчитать клетки — и вместе с опорами, решёнными заново. */
    private void oneChunk(Minecraft mc, LayerCountManager hud, String what)
    {
        long key = ((long) (REF.getZ() + 33 >> 4) << 32) | ((REF.getX() + 40 >> 4) & 0xFFFFFFFFL);
        var tallies = (it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<?>) field(hud, "tallies");
        var known = (it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<?>) field(hud, "standKnown");

        for (int round = 0; round < 3; ++round)
        {
            for (int kind = 0; kind < 3; ++kind)
            {
                int k = kind;
                this.count(mc, hud);
                double[] t = new double[40];

                for (int i = 0; i < t.length; ++i)
                {
                    if (k > 0) { tallies.remove(key); }
                    if (k > 1) { known.remove(key); }

                    long at = System.nanoTime();
                    this.count(mc, hud);
                    t[i] = (System.nanoTime() - at) / 1e6;
                }

                Arrays.sort(t);
                CovOut.log(String.format(Locale.ROOT, "[tickcost] %s, круг %d, %s: половина %.2f мс, 90%% %.2f", what, round,
                        k == 0 ? "ничего не менялось" : k == 1 ? "клетки чанка" : "клетки и опоры чанка", t[20], t[36]));
            }
        }
    }

    private static double[] times(int calls, Runnable tick)
    {
        double[] out = new double[calls];

        for (int i = 0; i < calls; ++i)
        {
            long at = System.nanoTime();
            tick.run();
            out[i] = (System.nanoTime() - at) / 1e6;
        }

        return out;
    }

    private void report(String what, double[] times)
    {
        double sum = Arrays.stream(times).sum();
        long long5 = Arrays.stream(times).filter(t -> t > 5).count();
        double[] sorted = times.clone();
        Arrays.sort(sorted);
        CovOut.log(String.format(Locale.ROOT, "[tickcost] %s: тик в среднем %.2f мс, половина %.2f, 90%% %.2f, 99%% %.2f, дольше всего %.2f; "
                        + "тиков дольше 5 мс — %d из %d", what, sum / times.length, sorted[times.length / 2], sorted[times.length * 9 / 10],
                sorted[times.length * 99 / 100], sorted[times.length - 1], long5, times.length));
    }

    @Override
    public void close()
    {
        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }

        LayerListConfigs.GHOST_HIDE_UNSUPPORTED.setBooleanValue(false);
        LayerListConfigs.GHOST_SUPPORT_FROM_LAYERS.setBooleanValue(false);
        LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(false);
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
    }
}
