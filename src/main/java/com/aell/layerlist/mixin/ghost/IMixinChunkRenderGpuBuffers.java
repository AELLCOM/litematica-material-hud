package com.aell.layerlist.mixin.ghost;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.IndexType;
import fi.dy.masa.litematica.render.schematic.buffers.ChunkRenderGpuBuffers;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для отрисовки подсветки голограмм одним проходом ({@link com.aell.layerlist.ghost.GhostOverlay}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderGpuBuffers.class, remap = false)
public interface IMixinChunkRenderGpuBuffers
{
    @Invoker("getVertexBuffer")
    GpuBuffer layerlist$vertices();

    @Invoker("getIndexBuffer")
    @Nullable GpuBuffer layerlist$indices();

    @Invoker("getIndexCount")
    int layerlist$count();

    @Invoker("getIndexType")
    IndexType layerlist$type();
}
