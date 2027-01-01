package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.DigClear;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * «Показывать только лишнее»: пока режим действует, Litematica не рисует схему — ни блоки, ни сущности, ни
 * сущности блоков (сундуки, таблички), ни свой оверлей «пропущено / лишнее / не то», ни рамки сущностей схемы
 * (F3+B и опция Litematica). Каждый из этих шагов кадра
 * Litematica сама пропускает, когда её внутренний признак рисования выключен; здесь он выключается отменой самого
 * шага, а не правкой её настроек: сохранённые настройки игрока остаются как были, чанки не перестраиваются,
 * смена режима действует со следующего кадра.
 *
 * <p>Класс и методы берутся по имени, без привязки при сборке: у другого устройства класса (например, у
 * Litematica Plus LTS) миксин просто не сработает, а {@link DigClear} через полминуты включит запасной путь
 * через сборку чанков. {@code remap = false} и {@code require = 0}, как у остальных миксинов на классы Litematica.
 */
@Environment(EnvType.CLIENT)
@Pseudo
@Mixin(targets = "fi.dy.masa.litematica.render.LitematicaRenderer", remap = false)
public abstract class MixinLitematicaRendererDigClear
{
    @Inject(method = {"renderSchematicOverlays", "piecewisePrepareBlockLayers", "piecewiseDrawBlockLayerGroup",
            "capturePreMainValues", "scheduleTranslucentSorting", "piecewisePrepareEntities",
            "piecewiseRenderEntities", "piecewisePrepareBlockEntities", "piecewiseRenderBlockEntities",
            "renderEntityDebugHitboxes"},
            at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$digClearHidesSchematic(CallbackInfo ci)
    {
        if (DigClear.hide())
        {
            ci.cancel();
        }
    }
}
