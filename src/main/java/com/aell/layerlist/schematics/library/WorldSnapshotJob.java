package com.aell.layerlist.schematics.library;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Снимок блоков из мира схем Litematica по коробке мира — для 3D «Управления зонами» Zone Focus, где участок
 * может состоять из нескольких размещений: в мире схем они уже сложены вместе, с поворотами, отражениями и
 * подрегионами, а состояния блоков повёрнуты, как у голограммы. Читается кусками на клиентском потоке
 * ({@link #step}), как сверка готовности: мир схем меняется только там же, гонок нет.
 *
 * <p>Клетки снимка идут от минимального угла коробки; у большой коробки — грубая сетка ({@link #scale()}).
 *
 * <p>Мир схем есть только там, где чанки прогружены у клиента: остального в снимке нет, и {@link #moreLoaded()}
 * говорит, когда его стоит переснять.
 */
@Environment(EnvType.CLIENT)
public final class WorldSnapshotJob
{
    private final SnapshotGrid grid;
    private final int scale;
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final long total;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** Чанки коробки с постройкой и те из них, которых при чтении в мире схем не было. */
    private final LongOpenHashSet wanted = new LongOpenHashSet();
    private final LongOpenHashSet missing = new LongOpenHashSet();
    private int loadedBefore = -1;
    private long index;
    private boolean cancelled;
    private @Nullable VoxelSnapshot result;

    /**
     * @param maxCells бюджет клеток снимка ({@link SchematicLibrary#previewCells()})
     * @throws SchematicReadException пустая коробка или не сводится даже грубой сеткой
     */
    public WorldSnapshotJob(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, long maxCells)
            throws SchematicReadException
    {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = maxX - minX + 1;
        this.sizeY = maxY - minY + 1;
        this.sizeZ = maxZ - minZ + 1;
        this.grid = SnapshotGrid.create(this.sizeX, this.sizeY, this.sizeZ, maxCells, () -> this.cancelled);
        this.scale = this.grid.scale();
        this.total = (long) this.sizeX * this.sizeY * this.sizeZ;
    }

    /** Прочитать до {@code budget} блоков; истина — снимок готов ({@link #result()}). Мира схем нет — ждём. */
    public boolean step(long budget)
    {
        if (this.result != null)
        {
            return true;
        }

        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null || this.cancelled)
        {
            return false;
        }

        long area = (long) this.sizeX * this.sizeZ;
        int chunkX = Integer.MIN_VALUE;
        int chunkZ = Integer.MIN_VALUE;
        boolean loaded = false;

        while (budget > 0 && this.index < this.total)
        {
            long i = this.index++;
            --budget;
            int x = (int) (i % this.sizeX);
            int z = (int) ((i / this.sizeX) % this.sizeZ);
            int y = (int) (i / area);
            this.pos.set(this.minX + x, this.minY + y, this.minZ + z);

            if (this.pos.getX() >> 4 != chunkX || this.pos.getZ() >> 4 != chunkZ)
            {
                chunkX = this.pos.getX() >> 4;
                chunkZ = this.pos.getZ() >> 4;
                loaded = this.visit(world, chunkX, chunkZ);
            }

            if (! loaded)
            {
                continue;
            }

            BlockState state = world.getBlockState(this.pos);

            if (! state.isAir())
            {
                this.grid.put(x, y, z, this.grid.id(state));
            }
        }

        if (this.index >= this.total)
        {
            this.result = this.grid.build();
            return true;
        }

        return false;
    }

    /** Есть ли чанк в мире схем; чанки с постройкой запоминаются. */
    private boolean visit(WorldSchematic world, int x, int z)
    {
        boolean loaded = world.getChunkSource().getChunkIfExists(x, z) != null;

        // Ждём только чанки, где у размещений что-то есть: остальные Litematica не создаёт вовсе
        if (DataManager.getSchematicPlacementManager().getPlacementPartsInChunkCount(x, z) > 0)
        {
            long key = (long) x << 32 | z & 0xFFFFFFFFL;
            this.wanted.add(key);

            if (! loaded)
            {
                this.missing.add(key);
            }
        }

        return loaded;
    }

    /**
     * Снимок вышел неполным, а теперь прогружено больше нужных чанков, чем в нём есть, и прогрузка остановилась
     * (их столько же, сколько при прошлой проверке) — пора переснять. Клиентский поток.
     */
    public boolean moreLoaded()
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null || this.missing.isEmpty())
        {
            return false;
        }

        int loaded = 0;

        for (LongIterator it = this.wanted.iterator(); it.hasNext();)
        {
            long key = it.nextLong();

            if (world.getChunkSource().getChunkIfExists((int) (key >> 32), (int) key) != null)
            {
                ++loaded;
            }
        }

        boolean settled = loaded == this.loadedBefore;
        this.loadedBefore = loaded;

        return settled && loaded > this.wanted.size() - this.missing.size();
    }

    public void cancel()
    {
        this.cancelled = true;
    }

    public @Nullable VoxelSnapshot result()
    {
        return this.result;
    }

    /** Блоков мира на клетку снимка по каждой оси. */
    public int scale()
    {
        return this.scale;
    }

    public float progress()
    {
        return this.total == 0L ? 1.0F : (float) ((double) this.index / this.total);
    }

    public BlockPos min()
    {
        return new BlockPos(this.minX, this.minY, this.minZ);
    }
}
