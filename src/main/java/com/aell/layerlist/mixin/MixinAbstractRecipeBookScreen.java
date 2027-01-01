package com.aell.layerlist.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Экраны с книгой рецептов (инвентарь игрока, верстак, печи) рисуются своим {@code extractRenderState}, без
 * {@code AbstractContainerScreen.extractRenderState}, — панель материалов ставится здесь в то же место:
 * перед предметом на курсоре и подсказкой предмета, чтобы подсказка ложилась поверх панели.
 */
@Environment(EnvType.CLIENT)
@Mixin(AbstractRecipeBookScreen.class)
public abstract class MixinAbstractRecipeBookScreen
{
    @Inject(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/inventory/AbstractRecipeBookScreen;extractCarriedItem(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
            require = 0)
    private void layerlist_hudUnderTooltip(GuiGraphicsExtractor graphics, CallbackInfo ci)
    {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        com.aell.layerlist.hud.LayerHudRenderer.renderUnderTooltip(graphics, mouseX, mouseY);
        // Карточка узорного флага — как в остальных окнах с ячейками (MixinAbstractContainerScreen)
        com.aell.layerlist.hud.BannerCard.render(graphics, (net.minecraft.client.gui.screens.Screen) (Object) this, mouseX, mouseY);
    }
}
