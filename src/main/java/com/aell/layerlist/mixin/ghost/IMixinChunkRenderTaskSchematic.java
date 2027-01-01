package com.aell.layerlist.mixin.ghost;

import fi.dy.masa.litematica.render.schematic.ChunkRenderTaskSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderTaskSchematic.class, remap = false)
public interface IMixinChunkRenderTaskSchematic
{
    @Invoker("getRenderChunk")
    ChunkRendererSchematicVbo layerlist$renderer();

    @Invoker("getType")
    ChunkRenderTaskSchematic.Type layerlist$type();

    @Invoker("setStatus")
    void layerlist$setStatus(ChunkRenderTaskSchematic.Status status);

    @Invoker("isFinished")
    boolean layerlist$finished();
}
