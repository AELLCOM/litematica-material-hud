package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostMeshes;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherLitematica;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * «Собирать голограммы в фоне»: очередь колонок разбирает {@link GhostMeshes}, а не поток рендера. Очередь, порядок
 * (ближние первыми) и правила, какую колонку пересобирать, — по-прежнему Litematica.
 */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRenderDispatcherLitematica.class, remap = false)
public abstract class MixinChunkRenderDispatcherLitematica
{
    @Shadow
    protected abstract boolean updateChunkLater(ChunkRendererSchematicVbo renderer);

    @Inject(method = "runChunkUploads", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$backgroundMeshes(long finishTimeNano, CallbackInfoReturnable<Boolean> cir)
    {
        if (GhostMeshes.on())
        {
            cir.setReturnValue(GhostMeshes.pump((ChunkRenderDispatcherLitematica) (Object) this));
        }
        else
        {
            // Опцию выключили, пока что-то собиралось: начатое надо показать
            GhostMeshes.drain();
        }
    }

    /** «Сейчас же» — тоже в фон: своя колонка и колонка со сломанным блоком ближе всех и пойдут первыми. */
    @Inject(method = "updateChunkNow", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$notNow(ChunkRendererSchematicVbo renderer, CallbackInfoReturnable<Boolean> cir)
    {
        if (GhostMeshes.on() && ! GhostMeshes.direct())
        {
            cir.setReturnValue(this.updateChunkLater(renderer));
        }
    }

    /** Колонка в работе: просьба о сортировке сняла бы сборку — отсортируем, когда покажем собранное. */
    @Inject(method = "updateTransparencyLater", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$sortAfterBuild(ChunkRendererSchematicVbo renderer, CallbackInfoReturnable<Boolean> cir)
    {
        if (GhostMeshes.sortLater(renderer))
        {
            cir.setReturnValue(true);
        }
    }
}
