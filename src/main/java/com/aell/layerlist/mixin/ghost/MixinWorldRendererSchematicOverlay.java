package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostBounds;
import com.aell.layerlist.ghost.GhostOverlay;
import com.llamalad7.mixinextras.sugar.Local;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuDispatcher;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Подсветка голограмм одним проходом ({@link GhostOverlay}) — опция «Быстрый кадр на больших схемах». */
@Environment(EnvType.CLIENT)
@Mixin(value = WorldRendererSchematic.class, remap = false)
public abstract class MixinWorldRendererSchematicOverlay
{
    @Shadow
    @Final
    private List<ChunkRendererSchematicVbo> renderInfos;

    @Shadow
    private ChunkRenderGpuDispatcher chunkRendererGpuDispatcher;

    // Аргументы берём по типу, а не по порядку: в одних сборках Litematica у метода есть ещё толщина линии, в других нет
    @Inject(method = "renderBlockOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$singlePass(CallbackInfo ci, @Local(argsOnly = true) OverlayRenderType type, @Local(argsOnly = true) Camera camera,
            @Local(argsOnly = true) ProfilerFiller profiler)
    {
        if (GhostBounds.on() && this.chunkRendererGpuDispatcher != null)
        {
            profiler.push("layerlist_overlay");

            try
            {
                GhostOverlay.draw(type, this.renderInfos, this.chunkRendererGpuDispatcher, camera.position());
                ci.cancel();
            }
            catch (RuntimeException | LinkageError e)
            {
                GhostBounds.failed(e);
            }

            profiler.pop();
        }
    }
}
