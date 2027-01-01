package com.aell.layerlist.mixin.ghost;

import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherBufferPack;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherLitematica;
import fi.dy.masa.litematica.render.schematic.ChunkRenderTaskSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import java.util.concurrent.PriorityBlockingQueue;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ для сборки голограмм в фоне ({@link com.aell.layerlist.ghost.GhostMeshes}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderDispatcherLitematica.class, remap = false)
public interface IMixinChunkRenderDispatcherLitematica
{
    @Accessor("queueChunkUpdates")
    PriorityBlockingQueue<ChunkRenderTaskSchematic> layerlist$queue();

    @Invoker("allocateBufferPack")
    ChunkRenderDispatcherBufferPack layerlist$takePack();

    @Invoker("freeBufferPack")
    void layerlist$freePack(ChunkRenderDispatcherBufferPack pack);

    @Invoker("updateChunkNow")
    boolean layerlist$updateNow(ChunkRendererSchematicVbo renderer);

    @Invoker("updateTransparencyLater")
    boolean layerlist$sortLater(ChunkRendererSchematicVbo renderer);

    @Invoker("updateChunkLater")
    boolean layerlist$updateLater(ChunkRendererSchematicVbo renderer);
}
