package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostMeshes;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Профайлер у Litematica один, потока рендера: запись из фонового потока ({@link GhostMeshes}) испортила бы его. */
@Environment(EnvType.CLIENT)
@Mixin(value = WorldRendererSchematic.class, remap = false)
public abstract class MixinWorldRendererSchematicWorker
{
    @Inject(method = "getProfiler", at = @At("HEAD"), cancellable = true)
    private void layerlist$workerProfiler(CallbackInfoReturnable<ProfilerFiller> cir)
    {
        if (GhostMeshes.onWorker())
        {
            cir.setReturnValue(InactiveProfiler.INSTANCE);
        }
    }
}
