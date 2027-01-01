package com.aell.layerlist.mixin.ghost;

import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuDispatcher;
import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuUploader;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderGpuDispatcher.class, remap = false)
public interface IMixinChunkRenderGpuDispatcher
{
    @Invoker("addOrGetUploader")
    @Nullable ChunkRenderGpuUploader layerlist$uploader(int chunkX, int chunkZ);
}
