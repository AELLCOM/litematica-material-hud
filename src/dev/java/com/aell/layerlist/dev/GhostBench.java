package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.render.LitematicaRenderer;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.SchematicWorldRefresher;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.util.LayerMode;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Режим {@code ghostbench}: замер FPS с большой схемой на настоящей видеокарте (просьба владельца 24.12.2026). Настройки
 * голограмм — как у владельца: прозрачные блоки с внутренними гранями, подсветка с контурами моделей, без лимита времени.
 *
 * <p>Опции Material HUD — отражением: тот же стенд гоняется и с выложенной версией, где новых опций ещё нет. На каждом
 * виде режимы идут подряд, чтобы прогрев и нагрев доставались всем поровну. Первым — тот же вид без схемы.
 */
@Environment(EnvType.CLIENT)
public final class GhostBench implements CovJob
{
    private record Scene(String name, int x, int y, int z, double[][] views, String[] titles) {}

    /** Вид: доли размеров схемы и блоки сверху для глаз, поворот и наклон. */
    private static final Scene[] SCENES = {
            new Scene("низкая широкая 192×20×192", 192, 20, 192, new double[][] {{0.5, 1.0, 25, 0.5, 0, 70}, {0.5, 1.0, 25, 0.1, 0, 35},
                    {0.5, 0.0, 3, -0.08, 0, 0}, {0.5, 0.0, 9, 0.5, 30, 10}},
                    new String[] {"сверху вниз", "сверху вперёд", "с земли сбоку", "внутри"}),
            new Scene("высокая 64×120×64", 64, 120, 64, new double[][] {{0.5, 0.5, 0, -0.6, 0, 0}, {0.5, 1.0, 10, 0.5, 0, 60}},
                    new String[] {"сбоку на середине", "сверху вниз"})};
    private static final BlockPos AT = new BlockPos(400, 80, 400);
    private static final long SETTLE_MS = 1300L;
    private static final long MEASURE_MS = 3500L;

    private enum Stage { EMPTY_MOVE, EMPTY_MEASURE, PLACE, WARM, MOVE, SET, MEASURE, REBUILD, REBUILT, BLOCK, BLOCKED, LAYER, LAYERED, NEXT_MODE, NEXT_SCENE, DONE }

    private static final List<Long> FRAMES = new ArrayList<>();
    private static boolean hooked;
    private static long lastFrame;

    private final List<String> modes = new ArrayList<>();
    private Stage stage = Stage.EMPTY_MOVE;
    private int scene;
    private int view;
    private int mode;
    private long nextAt;
    private long began;
    private long quietSince;
    private int placed;
    private SchematicPlacement placement;

    @Override
    public String name()
    {
        return "ghostbench (замер кадров с большой схемой)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        MinecraftServer server = mc.getSingleplayerServer();

        if (server == null || mc.player == null)
        {
            return false;
        }

        if (! hooked)
        {
            hooked = true;
            LevelRenderEvents.BEFORE_GIZMOS.register(context -> {
                long now = System.nanoTime();

                if (lastFrame != 0L)
                {
                    FRAMES.add(now - lastFrame);
                }

                lastFrame = now;
            });
        }

        this.modes.add("как есть");

        if (option("GHOST_FAST_FRAME") != null)
        {
            this.modes.add("быстрый кадр");
            this.modes.add("и сборка в фоне");
        }

        for (SchematicPlacement old : new ArrayList<>(DataManager.getSchematicPlacementManager().getAllSchematicsPlacements()))
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(old);
        }

        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        Configs.Visuals.RENDER_BLOCKS_AS_TRANSLUCENT.setBooleanValue(true);
        Configs.Visuals.RENDER_TRANSLUCENT_INNER_SIDES.setBooleanValue(true);
        Configs.Visuals.RENDER_ENABLE_TRANSLUCENT_RESORTING.setBooleanValue(true);
        Configs.Visuals.GHOST_BLOCK_ALPHA.setDoubleValue(0.4D);
        Configs.Visuals.ENABLE_SCHEMATIC_OVERLAY.setBooleanValue(true);
        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);
        this.apply();
        server.execute(() -> {
            command(server, "gamemode spectator @a");
            command(server, "gamerule random_tick_speed 0");
            command(server, "gamerule advance_time false");
            command(server, "gamerule advance_weather false");
            command(server, "gamerule spawn_mobs false");
            command(server, "time set noon");
        });
        CovOut.log("[bench] Material HUD " + version("layerlist") + version("litematica-material-hud") + ", Litematica " + version("litematica") + ", Sodium "
                + version("sodium") + ", Iris " + version("iris") + ", окно " + mc.getWindow().getWidth() + "×" + mc.getWindow().getHeight()
                + ", прорисовка " + mc.options.renderDistance().get() + ", видеокарта " + gpu() + ", ядер " + Runtime.getRuntime().availableProcessors());
        this.nextAt = Util.getMillis() + 6000L;
        return true;
    }

    private static String version(String id)
    {
        return FabricLoader.getInstance().getModContainer(id).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
    }

    private static String gpu()
    {
        try
        {
            return com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().name();
        }
        catch (RuntimeException | LinkageError e)
        {
            return "?";
        }
    }

    private static ConfigBoolean option(String field)
    {
        try
        {
            return (ConfigBoolean) LayerListConfigs.class.getField(field).get(null);
        }
        catch (ReflectiveOperationException | LinkageError e)
        {
            return null;
        }
    }

    private void apply()
    {
        ConfigBoolean culling = option("GHOST_FAST_FRAME");
        ConfigBoolean background = option("GHOST_BACKGROUND");

        if (culling != null)
        {
            culling.setBooleanValue(this.mode >= 1);
        }

        if (background != null)
        {
            background.setBooleanValue(this.mode >= 2);
        }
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

        if (now < this.nextAt || mc.level == null || mc.player == null)
        {
            return false;
        }

        try
        {
            return this.run(mc, mc.getSingleplayerServer(), now);
        }
        catch (Exception | LinkageError e)
        {
            CovOut.log("[bench] FAIL сбой на шаге " + this.stage + ": " + e);
            return true;
        }
    }

    private boolean run(Minecraft mc, MinecraftServer server, long now) throws Exception
    {
        this.nextAt = now + 20L;
        Scene s = this.scene < SCENES.length ? SCENES[this.scene] : null;

        switch (this.stage)
        {
            case EMPTY_MOVE ->
            {
                this.look(server, s);
                this.stage = Stage.EMPTY_MEASURE;
                this.nextAt = now + SETTLE_MS + 700L;
                this.began = 0L;
            }
            case EMPTY_MEASURE ->
            {
                if (this.measured(now))
                {
                    this.report(s, "без схемы", 0);

                    if (++this.view < s.views.length)
                    {
                        this.stage = Stage.EMPTY_MOVE;
                    }
                    else
                    {
                        this.view = 0;
                        this.stage = Stage.PLACE;
                    }
                }
            }
            case PLACE ->
            {
                this.mode = 0;
                this.apply();
                long count = this.place(s);
                CovOut.log("[bench] сцена «" + s.name + "», блоков " + count);
                this.quietSince = 0L;
                this.stage = Stage.WARM;
                this.nextAt = now + 3000L;
            }
            case WARM ->
            {
                if (this.settled(now, 1500L))
                {
                    this.stage = Stage.MOVE;
                }
            }
            case MOVE ->
            {
                this.look(server, s);
                this.mode = 0;
                this.stage = Stage.SET;
                this.nextAt = now + 700L;
            }
            case SET ->
            {
                this.apply();
                // Видимые столбцы Litematica пересчитывает, только когда камера двигается
                field(WorldRendererSchematic.class, "needsUpdate").setBoolean(renderer(), true);
                this.quietSince = 0L;
                this.began = 0L;
                this.stage = Stage.MEASURE;
                this.nextAt = now + SETTLE_MS;
            }
            case MEASURE ->
            {
                if (this.began == 0L && ! this.settled(now, 500L))
                {
                    return false;
                }

                if (this.measured(now))
                {
                    this.report(s, this.modes.get(this.mode), ((Collection<?>) field(WorldRendererSchematic.class, "renderInfos").get(renderer())).size());

                    if (++this.mode < this.modes.size())
                    {
                        this.stage = Stage.SET;
                    }
                    else if (++this.view < s.views.length)
                    {
                        this.stage = Stage.MOVE;
                    }
                    else
                    {
                        this.view = 1;
                        this.look(server, s);
                        this.mode = 0;
                        this.apply();
                        this.stage = Stage.REBUILD;
                        this.nextAt = now + 1500L;
                    }
                }
            }
            case REBUILD ->
            {
                if (this.settled(now, 700L))
                {
                    this.start(now);
                    SchematicWorldRefresher.INSTANCE.updateAll();
                    this.stage = Stage.REBUILT;
                }
            }
            case REBUILT ->
            {
                if (this.settled(now, 500L))
                {
                    this.pause(s, "вся схема пересобрана");
                    this.stage = Stage.BLOCK;
                }
            }
            case BLOCK ->
            {
                this.start(now);
                BlockPos pos = AT.offset(s.x / 2 + this.placed, 0, s.z / 2);
                ++this.placed;
                server.execute(() -> command(server, String.format(Locale.ROOT, "setblock %d %d %d minecraft:oak_planks", pos.getX(), pos.getY(), pos.getZ())));
                this.stage = Stage.BLOCKED;
                this.nextAt = now + 900L;
            }
            case BLOCKED ->
            {
                if (this.settled(now, 400L))
                {
                    this.pause(s, "поставлен один блок");
                    this.stage = Stage.LAYER;
                }
            }
            case LAYER ->
            {
                DataManager.getRenderLayerRange().setLayerMode(LayerMode.SINGLE_LAYER);
                DataManager.getRenderLayerRange().setLayerSingle(AT.getY() + 6);
                this.stage = Stage.LAYERED;
                this.quietSince = 0L;
                this.began = 0L;
                this.nextAt = now + 1200L;
            }
            case LAYERED ->
            {
                if (this.began == 0L)
                {
                    if (this.settled(now, 400L))
                    {
                        this.start(now);
                        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
                    }
                }
                else if (this.settled(now, 500L))
                {
                    this.pause(s, "слой → вся схема");
                    this.stage = Stage.NEXT_MODE;
                }
            }
            case NEXT_MODE ->
            {
                if (++this.mode < this.modes.size())
                {
                    this.apply();
                    this.quietSince = 0L;
                    this.stage = Stage.REBUILD;
                    this.nextAt = now + 1000L;
                }
                else
                {
                    this.stage = Stage.NEXT_SCENE;
                }
            }
            case NEXT_SCENE ->
            {
                DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
                this.mode = 0;
                this.apply();
                this.view = 0;
                this.placed = 0;
                this.stage = ++this.scene < SCENES.length ? Stage.EMPTY_MOVE : Stage.DONE;
                this.nextAt = now + 1500L;
            }
            default ->
            {
                CovOut.log("[bench] итог: OK");
                return true;
            }
        }

        return false;
    }

    private void look(MinecraftServer server, Scene s)
    {
        double[] v = s.views[this.view];
        server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", AT.getX() + v[0] * s.x, AT.getY() + v[1] * s.y + v[2],
                AT.getZ() + v[3] * s.z, v[4], v[5])));
    }

    /** Кадры копятся с этого места; {@code true} — набралось. */
    private boolean measured(long now)
    {
        if (this.began == 0L)
        {
            this.start(now);
            return false;
        }

        return now - this.began >= MEASURE_MS;
    }

    private void start(long now)
    {
        FRAMES.clear();
        this.began = now;
        this.quietSince = 0L;
    }

    private void report(Scene s, String what, int columns)
    {
        List<Long> sorted = new ArrayList<>(FRAMES);

        if (sorted.isEmpty())
        {
            return;
        }

        double total = sorted.stream().mapToLong(Long::longValue).sum() / 1.0E9D;
        sorted.sort(null);
        CovOut.log(String.format(Locale.ROOT, "[bench] вид|%s|%s|%s|FPS %.0f|обычный кадр %.2f мс|1%% худших %.2f мс|столбцов %d", s.name, s.titles[this.view], what,
                sorted.size() / total, sorted.get(sorted.size() / 2) / 1.0E6D, sorted.get(Math.min(sorted.size() - 1, sorted.size() * 99 / 100)) / 1.0E6D, columns));
    }

    private void pause(Scene s, String what)
    {
        long worst = FRAMES.stream().mapToLong(Long::longValue).max().orElse(0L);
        CovOut.log(String.format(Locale.ROOT, "[bench] пауза|%s|%s|%s|самый долгий кадр %.1f мс|до готовности %d мс", s.name, what, this.modes.get(this.mode),
                worst / 1.0E6D, this.quietSince - this.began));
    }

    /** «Дом»: этажи через шесть, стены через восемь, внутри — мебель; сундуков — около одного на сотню блоков. */
    private static BlockState block(int x, int y, int z)
    {
        int h = (x * 73856093 ^ y * 19349663 ^ z * 83492791) >>> 3;

        if (y % 6 == 0)
        {
            return (h % 3 == 0 ? Blocks.STONE : h % 3 == 1 ? Blocks.OAK_PLANKS : Blocks.GRASS_BLOCK).defaultBlockState();
        }

        if (x % 8 == 0 || z % 8 == 0)
        {
            return (y % 6 == 3 && h % 3 == 0 ? Blocks.GLASS : h % 2 == 0 ? Blocks.BRICKS : Blocks.CALCITE).defaultBlockState();
        }

        return switch (h % 40)
        {
            case 0 -> Blocks.CHEST.defaultBlockState();
            case 1, 2 -> Blocks.OAK_STAIRS.defaultBlockState();
            case 3, 4 -> Blocks.OAK_FENCE.defaultBlockState();
            case 5, 6 -> Blocks.OAK_LEAVES.defaultBlockState();
            case 7 -> Blocks.BOOKSHELF.defaultBlockState();
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    private long place(Scene s)
    {
        AreaSelection area = new AreaSelection();
        area.setName("ghostbench");
        area.addSubRegionBox(new Box(BlockPos.ZERO, new BlockPos(s.x - 1, s.y - 1, s.z - 1), "main"), false);
        area.setExplicitOrigin(BlockPos.ZERO);
        LitematicaSchematic schematic = LitematicaSchematic.createEmptySchematic(area, "Material HUD harness");
        LitematicaBlockStateContainer container = schematic.getSubRegionContainer("main");
        long count = 0L;

        for (int y = 0; y < s.y; ++y)
        {
            for (int z = 0; z < s.z; ++z)
            {
                for (int x = 0; x < s.x; ++x)
                {
                    BlockState state = block(x, y, z);

                    if (! state.isAir())
                    {
                        container.set(x, y, z, state);
                        ++count;
                    }
                }
            }
        }

        schematic.getMetadata().setName("ghostbench");
        schematic.getMetadata().setTotalBlocks((int) count);
        this.placement = SchematicPlacement.createFor(schematic, AT, "ghostbench", true, true);
        DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
        DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
        return count;
    }

    /** Все столбцы собраны и столько миллисекунд ничего не просится. */
    private boolean settled(long now, long ms) throws ReflectiveOperationException
    {
        Object dispatcher = field(WorldRendererSchematic.class, "renderDispatcher").get(renderer());
        boolean quiet = ((Collection<?>) field(dispatcher.getClass(), "queueChunkUpdates").get(dispatcher)).isEmpty()
                && ((Collection<?>) field(WorldRendererSchematic.class, "chunksToUpdate").get(renderer())).isEmpty() && idle();

        if (! quiet)
        {
            this.quietSince = 0L;
            return false;
        }

        if (this.quietSince == 0L)
        {
            this.quietSince = now;
        }

        return now - this.quietSince >= ms && ! FRAMES.isEmpty();
    }

    /** В фоне ничего не собирается (в выложенной версии фона нет). */
    private static boolean idle()
    {
        try
        {
            return (boolean) Class.forName("com.aell.layerlist.ghost.GhostMeshes").getMethod("idle").invoke(null);
        }
        catch (ReflectiveOperationException | LinkageError e)
        {
            return true;
        }
    }

    private static WorldRendererSchematic renderer()
    {
        return (WorldRendererSchematic) LitematicaRenderer.getInstance().getWorldRenderer();
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException
    {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void command(MinecraftServer server, String command)
    {
        try
        {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
        }
        catch (RuntimeException e)
        {
            CovOut.log("[bench] команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        this.mode = 0;
        this.apply();
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
    }
}
