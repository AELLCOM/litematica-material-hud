package com.aell.layerlist.mixin.ghost;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuBuffers;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuUploader;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderGpuUploader.class, remap = false)
public interface IMixinChunkRenderGpuUploader
{
    @Invoker("isEmpty")
    boolean layerlist$isEmpty();

    @Invoker("buffersOrNull")
    @Nullable ChunkRenderGpuBuffers layerlist$buffers(OverlayRenderType type);

    @Invoker("clear")
    void layerlist$clear();

    @Invoker("uploadBuffersByLayer")
    void layerlist$upload(ChunkSectionLayer layer, MeshData mesh, boolean sorted);

    @Invoker("uploadBuffersByType")
    void layerlist$upload(OverlayRenderType type, MeshData mesh, boolean sorted);

    @Invoker("uploadIndexByBlockLayer")
    void layerlist$uploadOrder(ChunkSectionLayer layer, ByteBufferBuilder.Result order);
}
