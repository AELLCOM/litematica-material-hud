package com.aell.layerlist.ghost;

import fi.dy.masa.litematica.render.schematic.cache.ChunkCacheSchematic;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.jetbrains.annotations.Nullable;

/**
 * Снимок чанков для сборки голограмм в фоновом потоке ({@link GhostMeshes}). Обычный вид Litematica читает живые чанки:
 * пока фоновый поток перебирает блоки, игра их меняет. Здесь — копии секций, сделанные на потоке рендера; дальше они не
 * меняются, и читать их можно откуда угодно.
 */
@Environment(EnvType.CLIENT)
final class FrozenChunks extends ChunkCacheSchematic
{
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Копии одной раздачи работы: соседние колонки берут одни и те же чанки, копировать их по девять раз незачем. */
    static final class Copies
    {
        private final Long2ObjectOpenHashMap<Chunk> chunks = new Long2ObjectOpenHashMap<>();

        /** Место — то, что спросили, а не {@code chunk.getPos()}: у пустышек вместо незагруженных чанков оно всегда (0, 0). */
        private Chunk of(LevelChunk chunk, int chunkX, int chunkZ)
        {
            return this.chunks.computeIfAbsent(ChunkPos.pack(chunkX, chunkZ), key -> new Chunk(chunk));
        }
    }

    private static final class Chunk
    {
        private final LevelChunk source;
        private final @Nullable PalettedContainer<BlockState>[] sections;
        private final boolean[] copied;
        private final Map<BlockPos, BlockEntity> entities;

        @SuppressWarnings("unchecked")
        private Chunk(LevelChunk chunk)
        {
            this.source = chunk;
            this.sections = new PalettedContainer[chunk.getSections().length];
            this.copied = new boolean[this.sections.length];
            this.entities = chunk.getBlockEntities().isEmpty() ? Map.of() : new HashMap<>(chunk.getBlockEntities());
        }

        private void copy(int from, int to)
        {
            LevelChunkSection[] live = this.source.getSections();

            for (int i = Math.max(0, from); i <= to && i < live.length; ++i)
            {
                if (! this.copied[i])
                {
                    this.copied[i] = true;
                    this.sections[i] = live[i].hasOnlyAir() ? null : live[i].getStates().copy();
                }
            }
        }
    }

    /** Запас вокруг колонки в блоках — как у {@code ChunkRendererSchematicVbo}: соседние чанки нужны для граней и подсветки. */
    private static final int EXPAND = 2;

    private final Chunk[][] frozen;
    private final int startX;
    private final int startZ;
    private final int minY;

    /** {@code minY … maxY} — высоты, которые понадобятся сборке; остальное читается как воздух. */
    FrozenChunks(Level level, ClientLevel client, BlockPos origin, int minY, int maxY, Copies copies)
    {
        super(level, client, origin, EXPAND);
        this.minY = level.getMinY();
        // 26.4: массив чанков у Litematica закрыт, поэтому окно считаем сами — по той же формуле
        this.startX = origin.getX() - EXPAND >> 4;
        this.startZ = origin.getZ() - EXPAND >> 4;
        this.frozen = new Chunk[(origin.getX() + EXPAND + 15 >> 4) - this.startX + 1][(origin.getZ() + EXPAND + 15 >> 4) - this.startZ + 1];

        for (int x = 0; x < this.frozen.length; ++x)
        {
            for (int z = 0; z < this.frozen[x].length; ++z)
            {
                LevelChunk chunk = level.getChunk(this.startX + x, this.startZ + z);

                if (chunk != null)
                {
                    this.frozen[x][z] = copies.of(chunk, this.startX + x, this.startZ + z);
                    this.frozen[x][z].copy(minY - this.minY >> 4, maxY - this.minY >> 4);
                }
            }
        }
    }

    private @Nullable Chunk at(BlockPos pos)
    {
        int x = (pos.getX() >> 4) - this.startX;
        int z = (pos.getZ() >> 4) - this.startZ;

        return x < 0 || x >= this.frozen.length || z < 0 || z >= this.frozen[x].length ? null : this.frozen[x][z];
    }

    @Override
    public BlockState getBlockState(BlockPos pos)
    {
        Chunk chunk = this.at(pos);
        int section = pos.getY() - this.minY >> 4;

        if (chunk == null || section < 0 || section >= chunk.sections.length || chunk.sections[section] == null)
        {
            return AIR;
        }

        return chunk.sections[section].get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos, LevelChunk.EntityCreationType type)
    {
        Chunk chunk = this.at(pos);

        return chunk == null ? null : chunk.entities.get(pos);
    }
}
