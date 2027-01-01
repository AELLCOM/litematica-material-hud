package com.aell.layerlist.mixin.ghost;

import com.mojang.blaze3d.vertex.MeshData;
import fi.dy.masa.litematica.render.schematic.ChunkMeshDataSchematic;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkMeshDataSchematic.class, remap = false)
public interface IMixinChunkMeshDataSchematic
{
    @Invoker("getMeshDataOrNull")
    @Nullable MeshData layerlist$mesh(ChunkSectionLayer layer);

    @Invoker("getMeshDataOrNull")
    @Nullable MeshData layerlist$mesh(OverlayRenderType type);

    @Invoker("hasMeshData")
    boolean layerlist$has(OverlayRenderType type);

    @Invoker("getTransparentSortingDataForBlockLayer")
    MeshData.@Nullable SortState layerlist$faces(ChunkSectionLayer layer);
}
