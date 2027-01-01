package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.ghost.GhostMeshes;
import com.aell.layerlist.mixin.ghost.IMixinChunkMeshDataSchematic;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderDispatcherLitematica;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderTaskSchematic;
import com.aell.layerlist.mixin.ghost.IMixinChunkRendererSchematicVbo;
import com.mojang.blaze3d.vertex.MeshData;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.render.LitematicaRenderer;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherBuffers;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherLitematica;
import fi.dy.masa.litematica.render.schematic.ChunkRenderLayers;
import fi.dy.masa.litematica.render.schematic.ChunkRenderTaskSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.SchematicWorldRefresher;
import fi.dy.masa.malilib.util.LayerMode;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

/**
 * Режим {@code ghostmesh}: «Собирать голограммы в фоне» (вопрос владельца 24.12.2026). Большая схема из разных блоков в
 * памяти ({@code LL_GHOST_SIZE=96x64x96}), прозрачные блоки и подсветка включены, как у владельца.
 * <ol>
 *   <li>Кадры: полная пересборка по-старому и в фоне — самый долгий кадр, сколько длилось, замер в покое. Стенд рисует
 *       процессором, поэтому важны не кадры в секунду, а пауза на пересборке.</li>
 *   <li>Один сломанный блок в готовой схеме — самый долгий кадр обоих способов.</li>
 *   <li>Сверка: каждая колонка собрана на потоке рендера с живых чанков и в фоне с копий — вершины, порядок граней,
 *       число сущностей блоков совпадают до байта.</li>
 *   <li>Нагрузка: 8 секунд блоки меняются, камера ходит, слои переключаются, опция щёлкает — без сбоев, и в конце на
 *       экране то же, что собрала бы Litematica сама (снимки совпадают).</li>
 * </ol>
 */
@Environment(EnvType.CLIENT)
public final class GhostMeshTest implements CovJob
{
    /** Вокруг чанка (0, 0): у пустышек вместо незагруженных чанков то же место, и копии не должны их путать. */
    private static final BlockPos AT = new BlockPos(-48, 90, -48);
    /** Виды для сверки «Не рисовать голограммы вне экрана»: сдвиг от угла схемы (доли её размеров и блоки сверху), взгляд. */
    private static final double[][] VIEWS = {{0.5, 1.0, 20, 0.5, 0, 90}, {0.5, 1.0, 20, 0.5, 45, 60}, {-0.2, 0.0, 2, 0.5, -90, 0},
            {-0.2, 0.0, 2, 0.5, -90, -45}, {0.45, 0.0, 10, 0.45, 30, 10}, {0.5, 1.0, 60, -0.4, 0, 35}, {0.5, 1.0, 6, 0.1, 0, 20}};

    private enum Stage { PLACE, WARM, IDLE, OLD, OLD_BLOCK, SWITCH, NEW, NEW_BLOCK, SHOT_NEW, SHOT_OLD, COMPARE, STRESS, SETTLE, FINAL_NEW, FINAL_OLD, VIEW, VIEW_ON, VIEW_OFF, VIEW_AGAIN, DONE }

    private static final List<Long> FRAMES = new ArrayList<>();
    private static boolean hooked;
    private static long lastFrame;
    /** Кадров с запуска: список видимых столбцов Litematica обновляет только новый кадр, часы на медленном стенде врут. */
    private static int framesSeen;
    private int framesAt;

    private Stage stage = Stage.PLACE;
    private long nextAt;
    private long began;
    private long quietSince;
    private int sizeX = 96;
    private int sizeY = 64;
    private int sizeZ = 96;
    private long blocks;
    private int ok;
    private int fails;
    private int beat;
    private long oldWorst;
    private long newWorst;
    private long oldBlock;
    private long newBlock;
    private SchematicPlacement placement;
    private int view;
    private int columnsOn;
    private int statesOn;
    private int columnsSaved;

    @Override
    public String name()
    {
        return "ghostmesh (голограммы в фоновых потоках)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        MinecraftServer server = mc.getSingleplayerServer();

        if (server == null || mc.player == null)
        {
            return false;
        }

        String size = System.getenv("LL_GHOST_SIZE");

        if (size != null && size.matches("\\d+x\\d+x\\d+"))
        {
            String[] p = size.split("x");
            this.sizeX = Integer.parseInt(p[0]);
            this.sizeY = Integer.parseInt(p[1]);
            this.sizeZ = Integer.parseInt(p[2]);
        }

        if (! hooked)
        {
            hooked = true;
            WorldRenderEvents.BEFORE_DEBUG_RENDER.register(context -> {
                long now = System.nanoTime();

                if (lastFrame != 0L)
                {
                    FRAMES.add(now - lastFrame);
                }

                lastFrame = now;
                ++framesSeen;
            });
        }

        for (SchematicPlacement old : new ArrayList<>(DataManager.getSchematicPlacementManager().getAllSchematicsPlacements()))
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(old);
        }

        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(false);
        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);
        Configs.Visuals.RENDER_BLOCKS_AS_TRANSLUCENT.setBooleanValue(true);
        Configs.Visuals.ENABLE_SCHEMATIC_OVERLAY.setBooleanValue(true);
        // Облака плывут, а снимки сверяются по точкам
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "gamerule random_tick_speed 0");
            command(server, "gamerule advance_time false");
            command(server, "time set noon");
            command(server, "gamerule spawn_mobs false");
            command(server, String.format(Locale.ROOT, "tp @a %d %d %d -45 25", AT.getX() - 14, AT.getY() + this.sizeY + 4, AT.getZ() - 14));
            fly(server);
        });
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
        long now = Util.getMillis();

        if (now < this.nextAt || mc.level == null || mc.player == null)
        {
            return false;
        }

        // После станций в выживании полёт сам не включается: игрок упал бы, и схема ушла бы из кадра
        if (! mc.player.getAbilities().flying)
        {
            MinecraftServer server = mc.getSingleplayerServer();
            server.execute(() -> fly(server));
            this.nextAt = now + 500L;

            return false;
        }

        try
        {
            return this.run(mc, mc.getSingleplayerServer(), now);
        }
        catch (Exception | LinkageError e)
        {
            CovOut.log("[ghostmesh] FAIL сбой на шаге " + this.stage + ": " + e);
            LoggerHolder.LOGGER.error("ghostmesh", e);
            return true;
        }
    }

    private static final class LoggerHolder
    {
        private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("layerlist/ghostmesh");
    }

    private boolean run(Minecraft mc, MinecraftServer server, long now) throws Exception
    {
        this.nextAt = now + 50L;

        switch (this.stage)
        {
            case PLACE ->
            {
                this.place();
                this.quietSince = 0L;
                this.stage = Stage.WARM;
                this.nextAt = now + 4000L;
            }
            case WARM ->
            {
                if (this.settled(now, 2500L))
                {
                    CovOut.log("[ghostmesh] схема " + this.sizeX + "×" + this.sizeY + "×" + this.sizeZ + ", блоков " + this.blocks + ", колонок "
                            + this.columns().size() + ", потоков будет " + threads() + ", ядер " + Runtime.getRuntime().availableProcessors());
                    this.frames(now);
                    this.stage = Stage.IDLE;
                    this.nextAt = now + 3000L;
                }
            }
            case IDLE ->
            {
                CovOut.log("[ghostmesh] покой, по-старому: " + summary());
                this.rebuildAll(now);
                this.stage = Stage.OLD;
            }
            case OLD ->
            {
                if (this.settled(now, 700L))
                {
                    this.oldWorst = worst();
                    CovOut.log("[ghostmesh] вся схема, по-старому: самый долгий кадр " + ms(this.oldWorst) + ", до готовности " + (this.quietSince - this.began) + " мс, " + summary());
                    this.breakBlock(server, now, 0);
                    this.stage = Stage.OLD_BLOCK;
                }
            }
            case OLD_BLOCK ->
            {
                if (now - this.began > 1500L && this.settled(now, 400L))
                {
                    this.oldBlock = worst();
                    CovOut.log("[ghostmesh] один блок, по-старому: самый долгий кадр " + ms(this.oldBlock) + ", " + summary());
                    LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(true);
                    GhostMeshes.worstPumpNanos = 0L;
                    this.stage = Stage.SWITCH;
                    this.nextAt = now + 1500L;
                }
            }
            case SWITCH ->
            {
                this.rebuildAll(now);
                this.stage = Stage.NEW;
            }
            case NEW ->
            {
                if (this.settled(now, 700L))
                {
                    this.newWorst = worst();
                    long built = Math.max(1L, GhostMeshes.builtColumns);
                    CovOut.log("[ghostmesh] вся схема, в фоне: самый долгий кадр " + ms(this.newWorst) + ", до готовности " + (this.quietSince - this.began)
                            + " мс, " + summary() + "; колонок " + built + ", на колонку в потоке " + ms(GhostMeshes.WORKER_NANOS.get() / built)
                            + ", самый долгий вызов на потоке рендера " + ms(GhostMeshes.worstPumpNanos));
                    this.check("в фоне пауза на пересборке всей схемы короче", this.newWorst < this.oldWorst, ms(this.oldWorst) + " → " + ms(this.newWorst));
                    this.breakBlock(server, now, 1);
                    this.stage = Stage.NEW_BLOCK;
                }
            }
            case NEW_BLOCK ->
            {
                if (now - this.began > 1500L && this.settled(now, 400L))
                {
                    this.newBlock = worst();
                    CovOut.log("[ghostmesh] один блок, в фоне: самый долгий кадр " + ms(this.newBlock) + ", " + summary());
                    this.stage = Stage.SHOT_NEW;
                    this.nextAt = now + 500L;
                }
            }
            case SHOT_NEW ->
            {
                Screenshot.grab(mc.gameDirectory, "ghostmesh-new.png", mc.getMainRenderTarget(), 1, c -> { });
                this.stage = Stage.SHOT_OLD;
                this.nextAt = now + 800L;
                LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(false);
                this.rebuildAll(now);
            }
            case SHOT_OLD ->
            {
                if (this.settled(now, 700L))
                {
                    Screenshot.grab(mc.gameDirectory, "ghostmesh-old.png", mc.getMainRenderTarget(), 1, c -> { });
                    this.stage = Stage.COMPARE;
                    this.nextAt = now + 800L;
                }
            }
            case COMPARE ->
            {
                this.compare();
                LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(true);
                this.began = now;
                this.stage = Stage.STRESS;
            }
            case STRESS ->
            {
                this.stress(mc, server);

                if (now - this.began > 8000L)
                {
                    LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(true);
                    DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
                    server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %d %d %d -45 25", AT.getX() - 14, AT.getY() + this.sizeY + 4, AT.getZ() - 14)));
                    this.stage = Stage.SETTLE;
                    this.nextAt = now + 2500L;
                }
            }
            case SETTLE ->
            {
                if (this.settled(now, 2000L))
                {
                    this.stage = Stage.FINAL_NEW;
                }
            }
            case FINAL_NEW ->
            {
                Screenshot.grab(mc.gameDirectory, "ghostmesh-stress-new.png", mc.getMainRenderTarget(), 1, c -> { });
                this.check("после нагрузки фон работает", GhostMeshes.on(), "");
                LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(false);
                this.nextAt = now + 800L;
                this.rebuildAll(now);
                this.stage = Stage.FINAL_OLD;
            }
            case FINAL_OLD ->
            {
                if (this.settled(now, 1500L))
                {
                    Screenshot.grab(mc.gameDirectory, "ghostmesh-stress-old.png", mc.getMainRenderTarget(), 1, c -> { });
                    this.compare();
                    this.lists();
                    this.stage = Stage.VIEW;
                    this.nextAt = now + 1500L;
                }
            }
            case VIEW ->
            {
                double[] v = VIEWS[this.view];
                double x = AT.getX() + v[0] * this.sizeX;
                double y = AT.getY() + v[1] * this.sizeY + v[2];
                double z = AT.getZ() + v[3] * this.sizeZ;
                LayerListConfigs.GHOST_FAST_FRAME.setBooleanValue(true);
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, y, z, v[4], v[5])));
                this.framesAt = framesSeen;
                this.stage = Stage.VIEW_ON;
                this.nextAt = now + 1800L;
            }
            case VIEW_ON ->
            {
                if (framesSeen - this.framesAt >= 4 && this.settled(now, 700L))
                {
                    this.columnsOn = this.columns().size();
                    this.statesOn = this.states().size();
                    Screenshot.grab(mc.gameDirectory, "ghostcull-" + this.view + "-on.png", mc.getMainRenderTarget(), 1, c -> { });
                    LayerListConfigs.GHOST_FAST_FRAME.setBooleanValue(false);
                    // Видимые столбцы Litematica пересчитывает, только когда камера двигается
                    field(WorldRendererSchematic.class, "displayListEntitiesDirty").setBoolean(this.renderer(), true);
                    this.framesAt = framesSeen;
                    this.stage = Stage.VIEW_OFF;
                    this.nextAt = now + 1200L;
                }
            }
            case VIEW_OFF ->
            {
                if (framesSeen - this.framesAt >= 4 && this.settled(now, 700L))
                {
                    int columns = this.columns().size();
                    int states = this.states().size();
                    Screenshot.grab(mc.gameDirectory, "ghostcull-" + this.view + "-off.png", mc.getMainRenderTarget(), 1, c -> { });
                    this.columnsSaved += columns - this.columnsOn;
                    this.check("вид " + this.view + ": лишнего не рисуем", this.columnsOn <= columns && this.statesOn <= states,
                            "взгляд с " + mc.player.blockPosition().toShortString() + ", столбцов " + columns + " → " + this.columnsOn + ", блоков с сущностями " + states + " → " + this.statesOn);
                    // Ещё раз с опцией: что меняется просто со временем (земля, порядок граней), то не её рук дело
                    LayerListConfigs.GHOST_FAST_FRAME.setBooleanValue(true);
                    field(WorldRendererSchematic.class, "displayListEntitiesDirty").setBoolean(this.renderer(), true);
                    this.framesAt = framesSeen;
                    this.stage = Stage.VIEW_AGAIN;
                    this.nextAt = now + 1200L;
                }
            }
            case VIEW_AGAIN ->
            {
                if (framesSeen - this.framesAt >= 4 && this.settled(now, 700L))
                {
                    Screenshot.grab(mc.gameDirectory, "ghostcull-" + this.view + "-again.png", mc.getMainRenderTarget(), 1, c -> { });
                    this.stage = ++this.view < VIEWS.length ? Stage.VIEW : Stage.DONE;
                    this.nextAt = now + 700L;
                }
            }
            default ->
            {
                this.check("на каких-то видах столбцов стало меньше", this.columnsSaved > 0, "всего меньше на " + this.columnsSaved);
                CovOut.log("[ghostmesh] итог: " + (this.fails == 0 ? "OK" : "FAIL") + ", проверок " + this.ok + ", провалов " + this.fails);
                return true;
            }
        }

        return false;
    }

    private void place()
    {
        AreaSelection area = new AreaSelection();
        area.setName("ghostmesh");
        area.addSubRegionBox(new Box(BlockPos.ZERO, new BlockPos(this.sizeX - 1, this.sizeY - 1, this.sizeZ - 1), "main"), false);
        area.setExplicitOrigin(BlockPos.ZERO);
        LitematicaSchematic schematic = LitematicaSchematic.createEmptySchematic(area, "Material HUD harness");
        LitematicaBlockStateContainer container = schematic.getSubRegionContainer("main");

        for (int y = 0; y < this.sizeY; ++y)
        {
            for (int z = 0; z < this.sizeZ; ++z)
            {
                for (int x = 0; x < this.sizeX; ++x)
                {
                    BlockState state = block(x, y, z);

                    if (! state.isAir())
                    {
                        container.set(x, y, z, state);
                        ++this.blocks;
                    }
                }
            }
        }

        schematic.getMetadata().setName("ghostmesh");
        schematic.getMetadata().setTotalBlocks((int) this.blocks);
        this.placement = SchematicPlacement.createFor(schematic, AT, "ghostmesh", true, true);
        DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
        DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
    }

    /** «Дом»: этажи через шесть, стены через восемь, внутри плиты, ступени, стекло, листва, сундуки, вода. */
    private static BlockState block(int x, int y, int z)
    {
        int h = (x * 73856093 ^ y * 19349663 ^ z * 83492791) >>> 3;

        if (y % 6 == 0)
        {
            return pick(h, Blocks.OAK_PLANKS, Blocks.STONE, Blocks.GRASS_BLOCK, Blocks.POLISHED_ANDESITE, Blocks.DIRT, Blocks.SAND);
        }

        if (x % 8 == 0 || z % 8 == 0)
        {
            return y % 6 == 3 && h % 3 == 0 ? Blocks.GLASS.defaultBlockState()
                    : pick(h, Blocks.BRICKS, Blocks.STONE, Blocks.NETHERRACK, Blocks.SPRUCE_LOG);
        }

        return switch (h % 23)
        {
            case 0 -> Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.from2DDataValue(h / 23 & 3));
            case 1 -> Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, (h / 23 & 1) == 0 ? SlabType.TOP : SlabType.BOTTOM);
            case 2 -> h / 23 % 8 == 0 ? Blocks.CHEST.defaultBlockState() : Blocks.BOOKSHELF.defaultBlockState();
            case 3 -> Blocks.OAK_LEAVES.defaultBlockState();
            case 4 -> Blocks.OAK_FENCE.defaultBlockState();
            case 5 -> Blocks.REDSTONE_LAMP.defaultBlockState();
            case 6 -> h % 5 == 0 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState pick(int h, Block... of)
    {
        return of[h % of.length].defaultBlockState();
    }

    private void rebuildAll(long now)
    {
        this.frames(now);
        SchematicWorldRefresher.INSTANCE.updateAll();
    }

    /** Поставить один блок схемы: «игрок поставил блок», и колонка пересобирается. */
    private void breakBlock(MinecraftServer server, long now, int n)
    {
        this.frames(now);
        BlockPos pos = AT.offset(8 + n, 0, 9);
        server.execute(() -> command(server, String.format(Locale.ROOT, "setblock %d %d %d minecraft:oak_planks", pos.getX(), pos.getY(), pos.getZ())));
    }

    private void frames(long now)
    {
        FRAMES.clear();
        this.began = now;
        this.quietSince = 0L;
    }

    /** Все колонки собраны и столько миллисекунд ничего не просится. */
    private boolean settled(long now, long ms) throws ReflectiveOperationException
    {
        boolean quiet = GhostMeshes.idle() && ((IMixinChunkRenderDispatcherLitematica) this.dispatcher()).layerlist$queue().isEmpty()
                && ((java.util.Collection<?>) field(WorldRendererSchematic.class, "chunksToUpdate").get(this.renderer())).isEmpty();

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

    /** Каждая колонка — на потоке рендера и в потоках, по восемь сразу: потоки не должны мешать друг другу. */
    private void compare() throws Exception
    {
        int same = 0;
        int columns = 0;
        long vertices = 0L;
        List<String> wrong = new ArrayList<>();
        List<ChunkRendererSchematicVbo> all = this.columns();
        IMixinChunkRenderDispatcherLitematica packs = (IMixinChunkRenderDispatcherLitematica) this.dispatcher();

        for (int from = 0; from < all.size(); from += 8)
        {
            List<ChunkRendererSchematicVbo> part = all.subList(from, Math.min(all.size(), from + 8));
            List<ChunkRendererSchematicVbo> lives = new ArrayList<>();
            List<ChunkRendererSchematicVbo> twins = new ArrayList<>();
            List<ChunkRenderDispatcherBuffers> taken = new ArrayList<>();
            List<java.util.concurrent.CompletableFuture<Void>> jobs = new ArrayList<>();

            for (ChunkRendererSchematicVbo real : part)
            {
                ChunkRendererSchematicVbo live = IMixinChunkRendererSchematicVbo.layerlist$create(((IMixinChunkRendererSchematicVbo) real).layerlist$world(), this.renderer());
                ((IMixinChunkRendererSchematicVbo) live).layerlist$position().set(real.getOrigin());
                ((IMixinChunkRendererSchematicVbo) live).layerlist$chunkPos();
                ((IMixinChunkRendererSchematicVbo) live).layerlist$rebuildWorldView();
                ChunkRenderDispatcherBuffers pack = packs.layerlist$takePack();
                build(live, pack);
                lives.add(live);
                taken.add(pack);
            }

            // Копии чанков на всю раздачу общие, как в игре
            twins.addAll(GhostMeshes.twinsForTest(part));

            for (ChunkRendererSchematicVbo twin : twins)
            {
                ChunkRenderDispatcherBuffers pack = packs.layerlist$takePack();
                taken.add(pack);
                jobs.add(GhostMeshes.runForTest(() -> build(twin, pack)));
            }

            for (java.util.concurrent.CompletableFuture<Void> job : jobs)
            {
                job.get(60L, TimeUnit.SECONDS);
            }

            for (int i = 0; i < part.size(); ++i)
            {
                ++columns;
                ChunkRenderDataSchematic a = ((IMixinChunkRendererSchematicVbo) lives.get(i)).layerlist$data();
                ChunkRenderDataSchematic b = ((IMixinChunkRendererSchematicVbo) twins.get(i)).layerlist$data();
                StringBuilder diff = new StringBuilder();

                for (ChunkSectionLayer layer : ChunkRenderLayers.BLOCK_RENDER_LAYERS)
                {
                    vertices += same(layer.label(), ((IMixinChunkMeshDataSchematic) a.getMeshDataCache()).layerlist$mesh(layer),
                            ((IMixinChunkMeshDataSchematic) b.getMeshDataCache()).layerlist$mesh(layer), diff);
                }

                for (OverlayRenderType type : ChunkRenderLayers.TYPES)
                {
                    vertices += same(type.name(), ((IMixinChunkMeshDataSchematic) a.getMeshDataCache()).layerlist$mesh(type),
                            ((IMixinChunkMeshDataSchematic) b.getMeshDataCache()).layerlist$mesh(type), diff);
                }

                if (diff.isEmpty())
                {
                    ++same;
                }
                else if (wrong.size() < 4)
                {
                    wrong.add(part.get(i).getOrigin().toShortString() + ":" + diff);
                }

                ((IMixinChunkRendererSchematicVbo) lives.get(i)).layerlist$clear();
                ((IMixinChunkRendererSchematicVbo) twins.get(i)).layerlist$clear();
            }

            taken.forEach(packs::layerlist$freePack);
        }

        this.check("меши из потоков и с потока рендера совпадают (контуры — набором отрезков)", same == columns && columns > 0 && vertices > 0,
                "колонок " + same + " из " + columns + ", вершин " + vertices + (wrong.isEmpty() ? "" : "; " + String.join("; ", wrong)));
    }

    /** Блоки с сущностями, готовые к рисованию в этом кадре. */
    private List<?> states() throws ReflectiveOperationException
    {
        Object state = null;

        for (Field field : WorldRendererSchematic.class.getDeclaredFields())
        {
            if (field.getType().getSimpleName().equals("SchematicRenderState"))
            {
                field.setAccessible(true);
                state = field.get(this.renderer());
            }
        }

        return (List<?>) field(state.getClass(), "blockEntityStates").get(state);
    }

    /** Список кадра: чей он и сколько стоило бы наполнять его прежним способом. */
    private void lists() throws ReflectiveOperationException
    {
        List<?> list = this.states();
        this.check("список блоков с сущностями — без копирования", ! (list instanceof java.util.concurrent.CopyOnWriteArrayList<?>)
                || list instanceof com.aell.layerlist.ghost.FrameList<?>, list.getClass().getSimpleName() + ", в кадре " + list.size());

        for (int n : new int[] {500, 2000, 5000})
        {
            long copying = fill(new java.util.concurrent.CopyOnWriteArrayList<>(), n);
            long plain = fill(new com.aell.layerlist.ghost.FrameList<>(), n);
            CovOut.log("[ghostmesh] наполнить список из " + n + ": с копированием " + ms(copying) + ", без него " + ms(plain));
        }
    }

    private static long fill(List<Object> list, int n)
    {
        long best = Long.MAX_VALUE;

        for (int round = 0; round < 20; ++round)
        {
            list.clear();
            long began = System.nanoTime();

            for (int i = 0; i < n; ++i)
            {
                list.add(list);
            }

            best = Math.min(best, System.nanoTime() - began);
        }

        list.clear();
        return best;
    }

    private static void build(ChunkRendererSchematicVbo own, ChunkRenderDispatcherBuffers pack)
    {
        ChunkRenderTaskSchematic task = new ChunkRenderTaskSchematic(own, ChunkRenderTaskSchematic.Type.REBUILD_CHUNK,
                () -> new Vec3(AT.getX() - 14, AT.getY() + 60, AT.getZ() - 14), 0.0D);
        ((IMixinChunkRenderTaskSchematic) task).layerlist$setStatus(ChunkRenderTaskSchematic.Status.COMPILING);
        ((IMixinChunkRendererSchematicVbo) own).layerlist$rebuildChunk(task, pack);
    }

    /** Сумма отпечатков отрезков: место обоих концов (без порядка) и цвет. От порядка самих отрезков не зависит. */
    private static long segments(ByteBuffer data, int stride)
    {
        long sum = 0L;

        for (int i = data.position(); i + 2 * stride <= data.limit(); i += 2 * stride)
        {
            long from = point(data, i);
            long to = point(data, i + stride);
            long h = (from + to) * 0x9E3779B97F4A7C15L ^ (from ^ to) * 0xC2B2AE3D27D4EB4FL ^ data.getInt(i + 12);
            h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
            sum += h ^ h >>> 29;
        }

        return sum;
    }

    private static long point(ByteBuffer data, int at)
    {
        long h = 17L;

        for (int k = 0; k < 3; ++k)
        {
            h = h * 1_000_003L + Math.round(data.getFloat(at + 4 * k) * 4096.0F);
        }

        return (h ^ h >>> 27) * 0x94D049BB133111EBL;
    }

    /** 1.21.11: последний байт вершины блока (32 байта) — выравнивание, игра его не пишет, и лежит там что попало. */
    private static boolean sameButPadding(ByteBuffer x, ByteBuffer y, int stride)
    {
        if (stride != 32 || x.remaining() != y.remaining())
        {
            return false;
        }

        for (int i = 0; i < x.remaining(); ++i)
        {
            if (i % stride != stride - 1 && x.get(x.position() + i) != y.get(y.position() + i))
            {
                return false;
            }
        }

        return true;
    }

    private static long same(String what, MeshData a, MeshData b, StringBuilder diff)
    {
        if (a == null || b == null)
        {
            if (a != b)
            {
                diff.append(' ').append(what).append(a == null ? " лишний" : " пропал");
            }

            return 0L;
        }

        ByteBuffer x = a.vertexBuffer();
        ByteBuffer y = b.vertexBuffer();

        // Вариант модели для контуров Litematica берёт наугад (её rand ни к чему не привязан): порядок линий свой при каждой
        // сборке, даже у неё самой. Поэтому контуры сверяем как набор отрезков, остальное — до байта
        if (! x.equals(y) && ! sameButPadding(x, y, x.remaining() / a.drawState().vertexCount()) && ! (what.contains("OUTLINE") && x.remaining() == y.remaining()
                && segments(x, x.remaining() / a.drawState().vertexCount()) == segments(y, y.remaining() / b.drawState().vertexCount())))
        {
            diff.append(' ').append(what).append(" вершины ").append(x.remaining()).append('/').append(y.remaining()).append(" с ").append(x.mismatch(y));
        }

        if (a.indexBuffer() != null && b.indexBuffer() != null && ! a.indexBuffer().equals(b.indexBuffer()))
        {
            diff.append(' ').append(what).append(" порядок граней");
        }

        return a.drawState().vertexCount();
    }

    /** Блоки меняются, камера ходит, слои и опция щёлкают — всё вперемешку. */
    private void stress(Minecraft mc, MinecraftServer server)
    {
        int n = this.beat++;
        BlockPos pos = AT.offset(Math.floorMod(n * 31, this.sizeX), Math.floorMod(n * 7, this.sizeY), Math.floorMod(n * 17, this.sizeZ));
        server.execute(() -> command(server, String.format(Locale.ROOT, "setblock %d %d %d %s", pos.getX(), pos.getY(), pos.getZ(),
                n % 3 == 0 ? "minecraft:air" : n % 3 == 1 ? "minecraft:stone" : "minecraft:oak_planks")));
        mc.player.setPos(AT.getX() - 14 + Math.sin(n / 9.0D) * 30.0D, AT.getY() + this.sizeY + 4, AT.getZ() - 14 + Math.cos(n / 9.0D) * 30.0D);

        if (n % 20 == 7)
        {
            DataManager.getRenderLayerRange().setLayerMode(n % 40 == 7 ? LayerMode.SINGLE_LAYER : LayerMode.ALL);
            DataManager.getRenderLayerRange().setLayerSingle(AT.getY() + n % this.sizeY);
        }

        if (n % 33 == 11)
        {
            LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(! LayerListConfigs.GHOST_BACKGROUND.getBooleanValue());
        }

        if (n == 90)
        {
            this.placement.toggleEnabled();
        }
        else if (n == 100)
        {
            this.placement.toggleEnabled();
        }
    }

    private WorldRendererSchematic renderer()
    {
        return (WorldRendererSchematic) LitematicaRenderer.getInstance().getWorldRenderer();
    }

    private ChunkRenderDispatcherLitematica dispatcher() throws ReflectiveOperationException
    {
        return (ChunkRenderDispatcherLitematica) field(WorldRendererSchematic.class, "renderDispatcher").get(this.renderer());
    }

    @SuppressWarnings("unchecked")
    private List<ChunkRendererSchematicVbo> columns() throws ReflectiveOperationException
    {
        return new ArrayList<>((List<ChunkRendererSchematicVbo>) field(WorldRendererSchematic.class, "renderInfos").get(this.renderer()));
    }

    private static int threads() throws ReflectiveOperationException
    {
        return field(GhostMeshes.class, "THREADS").getInt(null);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException
    {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static long worst()
    {
        return FRAMES.stream().mapToLong(Long::longValue).max().orElse(0L);
    }

    private static String summary()
    {
        List<Long> sorted = new ArrayList<>(FRAMES);
        sorted.sort(null);
        return "кадров " + sorted.size() + (sorted.isEmpty() ? "" : ", обычный " + ms(sorted.get(sorted.size() / 2)));
    }

    private static String ms(long nanos)
    {
        return String.format(Locale.ROOT, "%.1f мс", nanos / 1.0E6D);
    }

    private void check(String what, boolean pass, String detail)
    {
        CovOut.log("[ghostmesh] " + (pass ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
        this.ok += pass ? 1 : 0;
        this.fails += pass ? 0 : 1;
    }

    private static void fly(MinecraftServer server)
    {
        for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers())
        {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
    }

    private static void command(MinecraftServer server, String command)
    {
        try
        {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
        }
        catch (RuntimeException e)
        {
            CovOut.log("[ghostmesh] команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        LayerListConfigs.GHOST_BACKGROUND.setBooleanValue(false);
        LayerListConfigs.GHOST_FAST_FRAME.setBooleanValue(true);
        Configs.Visuals.RENDER_BLOCKS_AS_TRANSLUCENT.setBooleanValue(false);
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);

        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }
    }
}
