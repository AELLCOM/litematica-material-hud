package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostMeshes;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fi.dy.masa.litematica.render.schematic.BlockModelRendererSchematic;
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

    /**
     * Сборщик моделей у Litematica для 1.21.11 тоже один, а внутри него — счётчик случайных поворотов: два потока сбивали
     * бы его друг другу, и трава или камень на голограмме поворачивались бы не так, как на самом деле. Потоку — свой.
     */
    @ModifyExpressionValue(method = "renderBlock", at = @At(value = "FIELD",
            target = "Lfi/dy/masa/litematica/render/schematic/WorldRendererSchematic;blockModelRenderer:Lfi/dy/masa/litematica/render/schematic/BlockModelRendererSchematic;"))
    private BlockModelRendererSchematic layerlist$workerModels(BlockModelRendererSchematic shared)
    {
        return GhostMeshes.onWorker() ? GhostMeshes.workerModels() : shared;
    }
}
