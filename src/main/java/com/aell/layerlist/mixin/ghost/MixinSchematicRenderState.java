package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.FrameList;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fi.dy.masa.litematica.render.schematic.SchematicRenderState;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Списки кадра без копирования на каждое добавление ({@link FrameList}). В старых сборках Litematica списки обычные — там врезка не нужна. */
@Environment(EnvType.CLIENT)
@Mixin(value = SchematicRenderState.class, remap = false)
public abstract class MixinSchematicRenderState
{
    // Не @Redirect: собранный на загрузчике 0.19.5, он роняет игру на более старых (память о Zone Focus 0.0.8)
    @ModifyExpressionValue(method = "<init>", at = @At(value = "NEW", target = "()Ljava/util/concurrent/CopyOnWriteArrayList;"), require = 0)
    private CopyOnWriteArrayList<?> layerlist$frameList(CopyOnWriteArrayList<?> copying)
    {
        return new FrameList<>();
    }
}
