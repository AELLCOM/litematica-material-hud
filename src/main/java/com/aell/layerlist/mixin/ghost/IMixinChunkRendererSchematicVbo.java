package com.aell.layerlist.mixin.ghost;

import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.cache.ChunkCacheSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkMeshDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherBufferPack;
import fi.dy.masa.litematica.render.schematic.ChunkRenderTaskSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.util.position.IntBoundingBox;
import java.util.EnumSet;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRendererSchematicVbo.class, remap = false)
public interface IMixinChunkRendererSchematicVbo
{
    @Invoker("<init>")
    static ChunkRendererSchematicVbo layerlist$create(WorldSchematic world, IWorldSchematicRenderer renderer)
    {
        throw new AssertionError();
    }

    @Accessor("world")
    WorldSchematic layerlist$world();

    @Accessor("position")
    BlockPos.MutableBlockPos layerlist$position();

    @Invoker("getChunkPos")
    ChunkPos layerlist$chunkPos();

    @Accessor("boxes")
    List<IntBoundingBox> layerlist$boxes();

    @Accessor("schematicWorldView")
    ChunkCacheSchematic layerlist$schematicView();

    @Accessor("schematicWorldView")
    void layerlist$setSchematicView(ChunkCacheSchematic view);

    @Accessor("clientWorldView")
    void layerlist$setClientView(ChunkCacheSchematic view);

    /** Виды подсветки ({@link com.aell.layerlist.ghost.OverlayKinds}): имя их типа у разных Litematica разное. */
    @Accessor("existingOverlays")
    EnumSet<?> layerlist$overlays();

    @Accessor("hasOverlay")
    void layerlist$setHasOverlay(boolean value);

    @Accessor("chunkRenderData")
    ChunkRenderDataSchematic layerlist$data();

    @Accessor("chunkRenderData")
    void layerlist$setData(ChunkRenderDataSchematic data);

    @Invoker("rebuildWorldView")
    void layerlist$rebuildWorldView();

    @Invoker("rebuildChunk")
    void layerlist$rebuildChunk(ChunkRenderTaskSchematic task, ChunkRenderDispatcherBufferPack pack);

    @Invoker("addBlockEntity")
    void layerlist$addBlockEntity(BlockState state, BlockPos pos, ChunkMeshDataSchematic meshes);

    @Invoker("clear")
    void layerlist$clear();
}
