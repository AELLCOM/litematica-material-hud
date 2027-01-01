package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostMeshes;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fi.dy.masa.litematica.render.schematic.block.BlockModelCacheSchematic;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Фоновому потоку сборки голограмм — свой генератор случайных поворотов ({@link GhostMeshes#workerRandom}). */
@Environment(EnvType.CLIENT)
@Mixin(value = BlockModelCacheSchematic.class, remap = false)
public abstract class MixinBlockModelCacheSchematic
{
    @Inject(method = "rand", at = @At("HEAD"), cancellable = true)
    private void layerlist$workerRandom(CallbackInfoReturnable<RandomSource> cir)
    {
        if (GhostMeshes.onWorker())
        {
            cir.setReturnValue(GhostMeshes.workerRandom());
        }
    }

    /** Проверка «есть ли у модели грани» берёт общий генератор напрямую, мимо {@code rand()}. */
    @ModifyExpressionValue(method = "getBlockStateModelParts", at = @At(value = "FIELD",
            target = "Lfi/dy/masa/litematica/render/schematic/block/BlockModelCacheSchematic;RAND:Lnet/minecraft/world/level/levelgen/SingleThreadedRandomSource;"), require = 0)
    private SingleThreadedRandomSource layerlist$workerRandomInCheck(SingleThreadedRandomSource shared)
    {
        return GhostMeshes.onWorker() ? GhostMeshes.workerRandom() : shared;
    }
}
