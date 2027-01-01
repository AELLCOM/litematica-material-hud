package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostBounds;
import com.aell.layerlist.ghost.GhostOverlay;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.ChunkRenderBatchDrawSimple;
import java.util.concurrent.LinkedBlockingQueue;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Голограммы и подсветка одним проходом ({@link GhostOverlay}) — опция «Быстрый кадр на больших схемах» (26.4). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderBatchDrawSimple.class, remap = false)
public abstract class MixinChunkRenderBatchDrawSimple
{
    @Shadow
    @Final
    private LinkedBlockingQueue<ChunkRenderBatchDrawSimple.Entry> opaqueQueue;

    @Shadow
    @Final
    private LinkedBlockingQueue<ChunkRenderBatchDrawSimple.Entry> translucentQueue;

    @Shadow
    @Final
    private LinkedBlockingQueue<ChunkRenderBatchDrawSimple.OverlayEntry> overlayQueue;

    @Inject(method = "drainQueue", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$blocksInOnePass(IWorldSchematicRenderer renderer, RenderTarget target, ChunkSectionLayerGroup group, CallbackInfo ci)
    {
        LinkedBlockingQueue<ChunkRenderBatchDrawSimple.Entry> queue = group == ChunkSectionLayerGroup.OPAQUE ? this.opaqueQueue
                : group == ChunkSectionLayerGroup.TRANSLUCENT ? this.translucentQueue : null;

        if (queue == null || ! GhostBounds.on() || ! RenderSystem.isOnRenderThread())
        {
            return;
        }

        try
        {
            GhostOverlay.blocks(queue, renderer, target);
        }
        catch (RuntimeException | LinkageError e)
        {
            // Очередь этого кадра уже разобрана; со следующего рисует сама Litematica
            GhostBounds.failed(e);
        }

        ci.cancel();
    }

    @Inject(method = "drainOverlayQueue", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$overlayInOnePass(IWorldSchematicRenderer renderer, RenderTarget target, CallbackInfo ci)
    {
        if (! GhostBounds.on() || ! RenderSystem.isOnRenderThread())
        {
            return;
        }

        try
        {
            GhostOverlay.overlay(this.overlayQueue, renderer, target);
        }
        catch (RuntimeException | LinkageError e)
        {
            GhostBounds.failed(e);
        }

        ci.cancel();
    }
}
