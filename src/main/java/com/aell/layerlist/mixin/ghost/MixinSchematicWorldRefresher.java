package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostMeshes;
import fi.dy.masa.litematica.util.SchematicWorldRefresher;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Блок сменился в чанке со схемой, но мимо неё (рядом копают, растёт трава, течёт вода): Litematica пересобирает всю
 * колонку и тогда, хотя голограмма от этого не меняется. Вместе с «Собирать голограммы в фоне».
 */
@Environment(EnvType.CLIENT)
@Mixin(value = SchematicWorldRefresher.class, remap = false)
public abstract class MixinSchematicWorldRefresher
{
    @Inject(method = "markSchematicChunkForRenderUpdate", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$onlyNearSchematic(BlockPos pos, CallbackInfo ci)
    {
        if (GhostMeshes.on() && ! GhostMeshes.nearSchematic(pos))
        {
            ci.cancel();
        }
    }
}
