package com.aell.layerlist.mixin.ghost;

import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderDataSchematic.class, remap = false)
public interface IMixinChunkRenderDataSchematic
{
    @Invoker("clearAll")
    void layerlist$clearAll();

    @Invoker("setBlockLayerUnused")
    void layerlist$unused(ChunkSectionLayer layer);

    @Invoker("setOverlayTypeUnused")
    void layerlist$unused(OverlayRenderType type);
}
