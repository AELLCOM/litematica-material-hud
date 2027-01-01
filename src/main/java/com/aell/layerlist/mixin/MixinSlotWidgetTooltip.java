package com.aell.layerlist.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Карточка узорного флага заменяет подсказку предмета: под открытой карточкой игра её не рисует. С 26.4 подсказку
 * ставит сама ячейка-виджет ({@code SlotWidget}), а не экран контейнера, — гасим её здесь. Наследники ячейки
 * (крафтер, творческий инвентарь) идут через этот же метод. {@code require = 0}.
 */
@Environment(EnvType.CLIENT)
@Mixin(SlotWidget.class)
public abstract class MixinSlotWidgetTooltip
{
    @Inject(method = "extractTooltipForNextRenderPass", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist_bannerCardInsteadOfTooltip(GuiGraphicsExtractor graphics, CallbackInfo ci)
    {
        if (com.aell.layerlist.hud.BannerCard.hidesTooltip(Minecraft.getInstance().gui.screen()))
        {
            ci.cancel();
        }
    }
}
