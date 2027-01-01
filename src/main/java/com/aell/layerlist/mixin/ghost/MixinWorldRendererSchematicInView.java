package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostBounds;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import fi.dy.masa.malilib.util.position.LayerRange;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Сундуки, таблички и флаги схемы, которых в кадре нет, к рисованию не готовим ({@link GhostBounds}): Litematica отбирает
 * только столбцы чанков целиком. Второй перебор — блоки, видимые на любом расстоянии, — не трогаем.
 */
@Environment(EnvType.CLIENT)
@Mixin(value = WorldRendererSchematic.class, remap = false)
public abstract class MixinWorldRendererSchematicInView
{
    @WrapOperation(method = "prepareBlockEntities", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/malilib/util/position/LayerRange;isPositionWithinRange(III)Z", ordinal = 0), require = 0)
    private boolean layerlist$inView(LayerRange range, int x, int y, int z, Operation<Boolean> original,
            @Local(argsOnly = true) Frustum frustum)
    {
        return original.call(range, x, y, z) && (! GhostBounds.on() || frustum == null || frustum.isVisible(GhostBounds.around(x, y, z)));
    }
}
