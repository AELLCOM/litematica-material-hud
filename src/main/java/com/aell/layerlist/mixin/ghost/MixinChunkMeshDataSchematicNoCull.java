package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostBounds;
import fi.dy.masa.litematica.render.schematic.ChunkMeshDataSchematic;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * В столбце есть блок, видимый на любом расстоянии ({@link GhostBounds}). Список таких блоков у Litematica спрашивать
 * нельзя: метод в одних её сборках отдаёт {@code List}, в других {@code CopyOnWriteArrayList}, и вызов роняет игру.
 */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkMeshDataSchematic.class, remap = false)
public abstract class MixinChunkMeshDataSchematicNoCull implements GhostBounds.AnyDistance
{
    @Unique
    private boolean layerlist$anyDistance;

    @Inject(method = "addNoCullBlockEntity", at = @At("HEAD"), require = 0)
    private void layerlist$note(BlockEntity entity, CallbackInfo ci)
    {
        this.layerlist$anyDistance = true;
    }

    @Override
    public boolean layerlist$anyDistance()
    {
        return this.layerlist$anyDistance;
    }
}
