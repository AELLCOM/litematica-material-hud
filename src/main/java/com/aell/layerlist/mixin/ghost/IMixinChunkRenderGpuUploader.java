package com.aell.layerlist.mixin.ghost;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuUploader;
import fi.dy.masa.litematica.render.schematic.buffers.MeshDataSchematic;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderGpuUploader.class, remap = false)
public interface IMixinChunkRenderGpuUploader
{
    @Invoker("isEmpty")
    boolean layerlist$isEmpty();

    @Invoker("clear")
    void layerlist$clear();

    @Invoker("uploadBuffersByLayer")
    void layerlist$upload(ChunkSectionLayer layer, MeshDataSchematic mesh, boolean sorted);

    @Invoker("uploadIndexByBlockLayer")
    void layerlist$uploadOrder(ChunkSectionLayer layer, ByteBufferBuilder.Result order);
}
