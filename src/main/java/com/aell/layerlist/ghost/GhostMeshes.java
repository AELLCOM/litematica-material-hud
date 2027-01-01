package com.aell.layerlist.ghost;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.mixin.ghost.IMixinChunkMeshDataSchematic;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderDataSchematic;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderDispatcherLitematica;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderGpuDispatcher;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderGpuUploader;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderTaskSchematic;
import com.aell.layerlist.mixin.ghost.IMixinChunkRendererSchematicVbo;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.render.LitematicaRenderer;
import fi.dy.masa.litematica.render.schematic.BlockModelRendererSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherBuffers;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherLitematica;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuDispatcher;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuUploader;
import fi.dy.masa.litematica.render.schematic.ChunkRenderLayers;
import fi.dy.masa.litematica.render.schematic.ChunkRenderTaskSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.util.IntBoundingBox;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * «Собирать голограммы в фоне» (вопрос владельца 24.12.2026: можно ли разложить отрисовку больших схем по ядрам).
 *
 * <p>Litematica собирает голограммы на потоке рендера целыми колонками чанка: загрузили схему, сменили слой, сломали
 * блок — и кадр ждёт, пока переберутся все клетки. Здесь перебор уходит в свои потоки, а поток рендера делает только то,
 * что вне его нельзя: снимает копию нужных чанков ({@link FrozenChunks}), отдаёт готовое видеокарте и заводит сущности
 * блоков. Пока новая голограмма колонки не готова, видна прежняя. Сортировка прозрачных граней при движении — там же.
 *
 * <p>Собирает тот же код Litematica (и все наши поправки к нему) — на отдельном экземпляре сборщика колонки, поэтому
 * картинка та же до байта; стенд {@code ghostmesh} это сверяет. Ничего не урезается.
 *
 * <p>Сбой в потоке: колонка собирается по-старому на месте, а после {@link #MAX_FAILURES} сбоев фон выключается до
 * перезапуска игры.
 */
@Environment(EnvType.CLIENT)
public final class GhostMeshes
{
    private static final Logger LOGGER = LoggerFactory.getLogger("layerlist/holograms");

    /** Четверть ядер, но не больше четырёх: остальные нужны игре, её чанкам и серверу одиночной игры. */
    static final int THREADS = Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 4);
    /** Больше в работу не отдаём: у каждой колонки в работе свои буферы, а ближние колонки должны успевать вперёд. */
    private static final int LIMIT = THREADS * 2;
    /** Сколько поток рендера за кадр тратит на готовое и на копии чанков; хотя бы одну колонку берёт всегда. */
    private static final long APPLY_NANOS = 3_000_000L;
    private static final long FREEZE_NANOS = 2_000_000L;
    private static final int MAX_FAILURES = 5;

    private static final BlockingQueue<Work> WORK = new LinkedBlockingQueue<>();
    private static final Queue<Work> DONE = new ConcurrentLinkedQueue<>();
    /** Колонки в работе — только поток рендера. */
    private static final Map<ChunkRendererSchematicVbo, Work> BUSY = new IdentityHashMap<>();
    private static final ArrayDeque<ByteBufferBuilder> INDEX_BUFFERS = new ArrayDeque<>();
    /**
     * Свои буферы сборки, не больше {@link #LIMIT}. У Litematica запас живёт в раздатчике колонок, а тот при каждом выходе
     * из мира выбрасывается вместе с буферами, не освобождая их память.
     */
    private static final ArrayDeque<ChunkRenderDispatcherBuffers> PACKS = new ArrayDeque<>();

    private static boolean started;
    private static int failures;
    private static boolean direct;

    /** Для стенда: колонок собрано в фоне, время сборки в потоках, самый долгий вызов на потоке рендера, нс. */
    public static volatile long builtColumns;
    public static final AtomicLong WORKER_NANOS = new AtomicLong();
    public static long worstPumpNanos;

    private GhostMeshes() {}

    /** Мы в фоновом потоке: трогать мир, профайлер и сущности блоков нельзя. */
    public static boolean onWorker()
    {
        return Thread.currentThread() instanceof Worker;
    }

    public static boolean on()
    {
        return LayerListConfigs.GHOST_BACKGROUND.getBooleanValue() && failures < MAX_FAILURES;
    }

    /** Колонку сейчас собирают или сортируют в фоне. */
    public static boolean busy(ChunkRendererSchematicVbo renderer)
    {
        return BUSY.containsKey(renderer);
    }

    /** Идёт сборка по-старому после сбоя: перехватывать её нельзя. */
    public static boolean direct()
    {
        return direct;
    }

    /** Клетка внутри схемы или вплотную к ней: блок снаружи может быть опорой крайнему блоку схемы. */
    public static boolean nearSchematic(BlockPos pos)
    {
        for (SchematicPlacementManager.PlacementPart part : DataManager.getSchematicPlacementManager()
                .getPlacementPartsInChunk(pos.getX() >> 4, pos.getZ() >> 4))
        {
            IntBoundingBox box = part.getBox();

            if (pos.getX() >= box.minX() - 1 && pos.getX() <= box.maxX() + 1 && pos.getY() >= box.minY() - 1
                    && pos.getY() <= box.maxY() + 1 && pos.getZ() >= box.minZ() - 1 && pos.getZ() <= box.maxZ() + 1)
            {
                return true;
            }
        }

        return false;
    }

    /** Кадр: забрать готовое и раздать новое. Поток рендера. {@code true} — что-то изменилось на экране. */
    public static boolean pump(ChunkRenderDispatcherLitematica dispatcher)
    {
        long began = System.nanoTime();
        boolean changed = drain();

        submit(dispatcher);
        worstPumpNanos = Math.max(worstPumpNanos, System.nanoTime() - began);

        return changed;
    }

    /** Забрать готовое. Нужно и после выключения опции: начатое надо показать. */
    public static boolean drain()
    {
        long deadline = System.nanoTime() + APPLY_NANOS;
        boolean changed = false;

        for (Work work = DONE.poll(); work != null; work = System.nanoTime() < deadline ? DONE.poll() : null)
        {
            BUSY.remove(work.real, work);
            work.finish();
            work.sortAgain();
            changed = true;
        }

        return changed;
    }

    /**
     * Вышли из мира: раздатчика колонок у Litematica больше нет, и готовое забрать некому — а оно держит прошлый мир.
     * Зовётся каждый тик в меню.
     */
    public static void outOfWorld()
    {
        while (! DONE.isEmpty())
        {
            drain();
        }
    }

    /** Камера сдвинулась, а колонка в работе: порядок прозрачных граней уточним, как только покажем начатое. */
    public static boolean sortLater(ChunkRendererSchematicVbo renderer)
    {
        Work work = BUSY.get(renderer);

        if (work != null)
        {
            work.sort = true;
        }

        return work != null;
    }

    private static void submit(ChunkRenderDispatcherLitematica dispatcher)
    {
        Queue<ChunkRenderTaskSchematic> queue = ((IMixinChunkRenderDispatcherLitematica) dispatcher).layerlist$queue();
        FrozenChunks.Copies schematic = new FrozenChunks.Copies();
        FrozenChunks.Copies client = new FrozenChunks.Copies();
        List<ChunkRenderTaskSchematic> later = new ArrayList<>();
        long deadline = System.nanoTime() + FREEZE_NANOS;

        while (BUSY.size() < LIMIT)
        {
            ChunkRenderTaskSchematic task = queue.poll();

            if (task == null)
            {
                break;
            }

            IMixinChunkRenderTaskSchematic access = (IMixinChunkRenderTaskSchematic) task;
            ChunkRendererSchematicVbo real = access.layerlist$renderer();

            if (task.getStatus() != ChunkRenderTaskSchematic.Status.PENDING)
            {
                continue;
            }

            // Колонка уже в работе: новая просьба подождёт, пока покажется начатое. Иначе у того, кто быстро строит,
            // каждая сборка отменяла бы прошлую, и голограмма не менялась бы вовсе
            if (BUSY.containsKey(real))
            {
                later.add(task);
                continue;
            }

            access.layerlist$setStatus(ChunkRenderTaskSchematic.Status.COMPILING);
            Work work = access.layerlist$type() == ChunkRenderTaskSchematic.Type.REBUILD_CHUNK
                    ? Rebuild.of(dispatcher, task, real, schematic, client)
                    : Resort.of(dispatcher, task, real);

            if (work == null)
            {
                done(task);
                continue;
            }

            start();
            BUSY.put(real, work);
            WORK.add(work);

            if (System.nanoTime() >= deadline)
            {
                break;
            }
        }

        queue.addAll(later);
    }

    /** Свой сборщик той же колонки: те же коробки схемы, вместо живых чанков — копии. {@code null} — мира уже нет. */
    private static @Nullable ChunkRendererSchematicVbo twin(ChunkRendererSchematicVbo real, FrozenChunks.Copies schematic,
            FrozenChunks.Copies client)
    {
        ClientLevel level = Minecraft.getInstance().level;
        WorldSchematic world = ((IMixinChunkRendererSchematicVbo) real).layerlist$world();

        if (level == null || world == null)
        {
            return null;
        }

        ChunkRendererSchematicVbo own = IMixinChunkRendererSchematicVbo.layerlist$create(world, LitematicaRenderer.getInstance().getWorldRenderer());
        IMixinChunkRendererSchematicVbo access = (IMixinChunkRendererSchematicVbo) own;
        BlockPos origin = real.getOrigin().immutable();
        access.layerlist$position().set(origin);
        // До 26.3 сборка читает поле напрямую, а заполняет его только этот вызов
        access.layerlist$chunkPos();
        access.layerlist$rebuildWorldView();
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;

        for (IntBoundingBox box : access.layerlist$boxes())
        {
            minY = Math.min(minY, box.minY());
            maxY = Math.max(maxY, box.maxY());
        }

        // Две клетки запаса: за край смотрят отсечение граней и мягкие тени
        access.layerlist$setSchematicView(new FrozenChunks(world, level, origin, minY - 2, maxY + 2, schematic));
        access.layerlist$setClientView(new FrozenChunks(level, level, origin, minY - 2, maxY + 2, client));

        return own;
    }

    /** Для стенда: сборщики колонок с общими копиями чанков, как в одной раздаче работы. */
    public static List<ChunkRendererSchematicVbo> twinsForTest(List<ChunkRendererSchematicVbo> columns)
    {
        FrozenChunks.Copies schematic = new FrozenChunks.Copies();
        FrozenChunks.Copies client = new FrozenChunks.Copies();
        List<ChunkRendererSchematicVbo> out = new ArrayList<>();

        for (ChunkRendererSchematicVbo real : columns)
        {
            out.add(twin(real, schematic, client));
        }

        return out;
    }

    /** Для стенда: выполнить в фоновом потоке. */
    public static java.util.concurrent.CompletableFuture<Void> runForTest(Runnable job)
    {
        start();
        java.util.concurrent.CompletableFuture<Void> done = new java.util.concurrent.CompletableFuture<>();
        WORK.add(new Work()
        {
            @Override
            void compute()
            {
                try
                {
                    job.run();
                    done.complete(null);
                }
                catch (Throwable e)
                {
                    done.completeExceptionally(e);
                }
            }

            @Override
            void finish() {}
        });

        return done;
    }

    /** Для стенда: в фоне ничего не осталось. */
    public static boolean idle()
    {
        return BUSY.isEmpty() && DONE.isEmpty();
    }

    private static void start()
    {
        if (! started)
        {
            started = true;

            for (int i = 1; i <= THREADS; ++i)
            {
                new Worker(i).start();
            }
        }
    }

    /** Задание Litematica выполнено (если его не сняли новым, пока мы работали). */
    private static void done(ChunkRenderTaskSchematic task)
    {
        if (! ((IMixinChunkRenderTaskSchematic) task).layerlist$finished())
        {
            ((IMixinChunkRenderTaskSchematic) task).layerlist$setStatus(ChunkRenderTaskSchematic.Status.DONE);
        }
    }

    private static @Nullable ChunkRenderGpuUploader uploader(ChunkRendererSchematicVbo real)
    {
        ChunkRenderGpuDispatcher gpu = LitematicaRenderer.getInstance().getWorldRenderer().getChunkRendererGpuDispatcher();
        ChunkPos pos = new ChunkPos(real.getOrigin());

        return gpu == null ? null : ((IMixinChunkRenderGpuDispatcher) gpu).layerlist$uploader(pos.x, pos.z);
    }

    /**
     * Iris расширяет вершины по общему признаку «рисуется мир», а в фоновом потоке он бывает каким угодно. Litematica
     * собирает голограммы до отрисовки мира, без расширения, — так же и здесь.
     */
    @SuppressWarnings("unchecked")
    private static void plainFormat()
    {
        if (! FabricLoader.getInstance().isModLoaded("iris"))
        {
            return;
        }

        try
        {
            ((ThreadLocal<Boolean>) Class.forName("net.irisshaders.iris.vertices.ImmediateState").getField("skipExtension").get(null)).set(true);
        }
        catch (ReflectiveOperationException | ClassCastException | LinkageError e)
        {
            LOGGER.warn("Iris: признак формата вершин не найден, голограммы с шейдерами могут рисоваться неверно", e);
        }
    }

    private static final class Worker extends Thread
    {
        private Worker(int number)
        {
            super("Material HUD hologram " + number);
            this.setDaemon(true);
            this.setPriority(Thread.NORM_PRIORITY - 2);
        }

        @Override
        public void run()
        {
            plainFormat();

            while (true)
            {
                Work work;

                try
                {
                    work = WORK.take();
                }
                catch (InterruptedException e)
                {
                    return;
                }

                long began = System.nanoTime();

                try
                {
                    work.compute();
                }
                catch (Throwable e)
                {
                    work.error = e;
                }

                WORKER_NANOS.addAndGet(System.nanoTime() - began);
                DONE.add(work);
            }
        }
    }

    /** Работа с одной колонкой: {@link #compute} — в фоне, {@link #finish} — на потоке рендера. */
    private abstract static class Work
    {
        final ChunkRendererSchematicVbo real;
        final ChunkRenderTaskSchematic task;
        final ChunkRenderDispatcherLitematica dispatcher;
        /** Что было у колонки, когда работу отдали. Стало другим — колонку очистили (выгрузка, другой мир): не нужна. */
        final ChunkRenderDataSchematic shown;
        volatile @Nullable Throwable error;
        /** Пока работали, камера ушла: только поток рендера. */
        boolean sort;

        /** Работа не для колонки: только стенд. */
        Work()
        {
            this.dispatcher = null;
            this.task = null;
            this.real = null;
            this.shown = null;
        }

        Work(ChunkRenderDispatcherLitematica dispatcher, ChunkRenderTaskSchematic task, ChunkRendererSchematicVbo real)
        {
            this.dispatcher = dispatcher;
            this.task = task;
            this.real = real;
            this.shown = ((IMixinChunkRendererSchematicVbo) real).layerlist$data();
        }

        abstract void compute();

        abstract void finish();

        final boolean wanted()
        {
            return ((IMixinChunkRendererSchematicVbo) this.real).layerlist$data() == this.shown;
        }

        /** После {@link #finish}: отложенная просьба о порядке прозрачных граней. */
        final void sortAgain()
        {
            if (this.sort && Minecraft.getInstance().level != null && uploader(this.real) != null)
            {
                ((IMixinChunkRenderDispatcherLitematica) this.dispatcher).layerlist$sortLater(this.real);
            }
        }

        /** Сбой: сказать в журнал и собрать колонку по-старому. */
        final void fail()
        {
            LOGGER.error("Голограмма в фоне не собралась (сбой {} из {}), собираю по-старому", ++failures, MAX_FAILURES, this.error);

            if (this.wanted() && Minecraft.getInstance().level != null)
            {
                direct = true;

                try
                {
                    ((IMixinChunkRenderDispatcherLitematica) this.dispatcher).layerlist$updateNow(this.real);
                }
                finally
                {
                    direct = false;
                }
            }
        }
    }

    /** Сборка колонки заново. */
    private static final class Rebuild extends Work
    {
        /** Свой экземпляр сборщика: настоящий в это время рисуется и меняется на потоке рендера. */
        private final ChunkRendererSchematicVbo own;
        private final ChunkRenderTaskSchematic ownTask;
        private final ChunkRenderDispatcherBuffers pack;
        /** Клетки с сущностями блоков (сундуки, таблички): заводим их потом, на потоке рендера. */
        private final List<BlockPos> entities = new ArrayList<>();

        private Rebuild(ChunkRenderDispatcherLitematica dispatcher, ChunkRenderTaskSchematic task, ChunkRendererSchematicVbo real,
                ChunkRendererSchematicVbo own)
        {
            super(dispatcher, task, real);
            this.own = own;
            Vec3 camera = dispatcher.getCameraPos();
            this.ownTask = new ChunkRenderTaskSchematic(own, ChunkRenderTaskSchematic.Type.REBUILD_CHUNK, () -> camera, 0.0D);
            ((IMixinChunkRenderTaskSchematic) this.ownTask).layerlist$setStatus(ChunkRenderTaskSchematic.Status.COMPILING);
            ChunkRenderDispatcherBuffers spare = PACKS.poll();
            this.pack = spare != null ? spare : ((IMixinChunkRenderDispatcherLitematica) dispatcher).layerlist$takePack();
        }

        static @Nullable Work of(ChunkRenderDispatcherLitematica dispatcher, ChunkRenderTaskSchematic task,
                ChunkRendererSchematicVbo real, FrozenChunks.Copies schematic, FrozenChunks.Copies client)
        {
            ChunkRendererSchematicVbo own = twin(real, schematic, client);

            return own == null ? null : new Rebuild(dispatcher, task, real, own);
        }

        @Override
        void compute()
        {
            ENTITIES.set(this.entities);

            try
            {
                ((IMixinChunkRendererSchematicVbo) this.own).layerlist$rebuildChunk(this.ownTask, this.pack);
            }
            finally
            {
                ENTITIES.remove();
                MODELS.remove();
            }
        }

        @Override
        void finish()
        {
            IMixinChunkRendererSchematicVbo built = (IMixinChunkRendererSchematicVbo) this.own;
            ChunkRenderGpuUploader uploader = this.error == null && this.wanted() ? uploader(this.real) : null;

            if (uploader == null)
            {
                built.layerlist$clear();
                this.freePack();

                if (this.error != null)
                {
                    this.fail();
                }

                done(this.task);
                return;
            }

            IMixinChunkRendererSchematicVbo shownIn = (IMixinChunkRendererSchematicVbo) this.real;
            ChunkRenderDataSchematic data = built.layerlist$data();
            EnumSet<OverlayRenderType> overlays = shownIn.layerlist$overlays();
            ((IMixinChunkRenderDataSchematic) this.shown).layerlist$clearAll();
            shownIn.layerlist$setData(data);
            overlays.clear();
            overlays.addAll(built.layerlist$overlays());
            shownIn.layerlist$setHasOverlay(this.own.hasOverlay());
            this.upload(uploader, data);
            this.freePack();

            for (BlockPos pos : this.entities)
            {
                BlockState state = shownIn.layerlist$schematicView().getBlockState(pos);

                if (state.hasBlockEntity())
                {
                    shownIn.layerlist$addBlockEntity(state, pos, data.getMeshDataCache());
                }
            }

            done(this.task);
            ++builtColumns;
        }

        private void upload(ChunkRenderGpuUploader uploader, ChunkRenderDataSchematic data)
        {
            IMixinChunkRenderGpuUploader gpu = (IMixinChunkRenderGpuUploader) uploader;
            IMixinChunkRenderDataSchematic access = (IMixinChunkRenderDataSchematic) data;
            IMixinChunkMeshDataSchematic meshes = (IMixinChunkMeshDataSchematic) data.getMeshDataCache();
            boolean sorted = Configs.Visuals.RENDER_ENABLE_TRANSLUCENT_RESORTING.getBooleanValue();

            if (! gpu.layerlist$isEmpty())
            {
                gpu.layerlist$clear();
            }

            for (ChunkSectionLayer layer : ChunkRenderLayers.BLOCK_RENDER_LAYERS)
            {
                MeshData mesh = data.isBlockLayerEmpty(layer) ? null : meshes.layerlist$mesh(layer);

                if (mesh != null)
                {
                    // Порядок прозрачных граней поток уже посчитал — он внутри меша; второй раз, как Litematica, не считаем
                    gpu.layerlist$upload(layer, mesh, sorted);
                }
                else
                {
                    access.layerlist$unused(layer);
                }
            }

            for (OverlayRenderType type : ChunkRenderLayers.TYPES)
            {
                MeshData mesh = data.isOverlayTypeEmpty(type) ? null : meshes.layerlist$mesh(type);

                if (mesh != null)
                {
                    gpu.layerlist$upload(type, mesh, false);
                }
                else
                {
                    access.layerlist$unused(type);
                }
            }
        }

        private void freePack()
        {
            IMixinChunkRenderDispatcherLitematica own = (IMixinChunkRenderDispatcherLitematica) this.dispatcher;
            // Очищает буферы сама Litematica; обратно берём любые — пригодятся и в следующем мире
            own.layerlist$freePack(this.pack);
            PACKS.add(own.layerlist$takePack());
        }
    }

    /** Сборщик моделей этого потока (1.21.11): живёт одну колонку, поэтому после смены ресурсов старым не бывает. */
    private static final ThreadLocal<BlockModelRendererSchematic> MODELS = ThreadLocal.withInitial(() ->
    {
        Minecraft mc = Minecraft.getInstance();
        BlockModelRendererSchematic models = new BlockModelRendererSchematic(mc.getBlockColors(), mc.getBlockRenderer());
        models.setBakedManager(mc.getModelManager());

        return models;
    });

    public static BlockModelRendererSchematic workerModels()
    {
        return MODELS.get();
    }

    /** Сущности блоков, встреченные сборкой в этом потоке. */
    private static final ThreadLocal<List<BlockPos>> ENTITIES = new ThreadLocal<>();

    /** Сборка в потоке дошла до блока с сущностью: запомнить, завести потом. */
    public static void laterEntity(BlockPos pos)
    {
        List<BlockPos> entities = ENTITIES.get();

        if (entities != null)
        {
            entities.add(pos.immutable());
        }
    }

    /** Новый порядок прозрачных граней: камера сдвинулась, сами грани те же. */
    private static final class Resort extends Work
    {
        private final MeshData.SortState faces;
        private final VertexSorting camera;
        private final ByteBufferBuilder buffer;
        private @Nullable ByteBufferBuilder.Result order;

        private Resort(ChunkRenderDispatcherLitematica dispatcher, ChunkRenderTaskSchematic task, ChunkRendererSchematicVbo real,
                MeshData.SortState faces, VertexSorting camera)
        {
            super(dispatcher, task, real);
            this.faces = faces;
            this.camera = camera;
            ByteBufferBuilder spare = INDEX_BUFFERS.poll();
            this.buffer = spare != null ? spare : new ByteBufferBuilder(1 << 18);
        }

        static @Nullable Work of(ChunkRenderDispatcherLitematica dispatcher, ChunkRenderTaskSchematic task, ChunkRendererSchematicVbo real)
        {
            ChunkRenderDataSchematic data = ((IMixinChunkRendererSchematicVbo) real).layerlist$data();
            ChunkRenderGpuUploader uploader = uploader(real);
            MeshData.SortState faces = ((IMixinChunkMeshDataSchematic) data.getMeshDataCache()).layerlist$faces(ChunkSectionLayer.TRANSLUCENT);

            if (uploader == null || faces == null || data.isBlockLayerEmpty(ChunkSectionLayer.TRANSLUCENT)
                    || ! Configs.Visuals.RENDER_ENABLE_TRANSLUCENT_RESORTING.getBooleanValue())
            {
                return null;
            }

            Vec3 camera = dispatcher.getCameraPos();
            BlockPos origin = real.getOrigin();

            return new Resort(dispatcher, task, real, faces, VertexSorting.byDistance((float) (camera.x - origin.getX()),
                    (float) (camera.y - origin.getY()), (float) (camera.z - origin.getZ())));
        }

        @Override
        void compute()
        {
            this.order = this.faces.buildSortedIndexBuffer(this.buffer, this.camera);
        }

        @Override
        void finish()
        {
            ChunkRenderGpuUploader uploader = this.error == null && this.wanted() ? uploader(this.real) : null;

            if (this.order != null)
            {
                if (uploader != null)
                {
                    ((IMixinChunkRenderGpuUploader) uploader).layerlist$uploadOrder(ChunkSectionLayer.TRANSLUCENT, this.order);
                }
                else
                {
                    this.order.close();
                }
            }

            INDEX_BUFFERS.add(this.buffer);
            done(this.task);

            if (this.error != null)
            {
                this.fail();
            }
        }
    }
}
