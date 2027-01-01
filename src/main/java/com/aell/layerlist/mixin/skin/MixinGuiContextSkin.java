package com.aell.layerlist.mixin.skin;

import com.aell.layerlist.skin.LitematicaSkin;
import com.aell.layerlist.skin.SkinColors;
import com.aell.layerlist.skin.SkinPaint;
import fi.dy.masa.malilib.render.GuiContext;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Примитивы malilib 0.31 в перекрашенном экране. С 0.31 экраны malilib и Litematica рисуют методами самого
 * {@code GuiContext} ({@code ctx.drawRect}, {@code ctx.drawOutlinedBox}); прежние статические
 * {@code RenderUtils.drawRect(ctx, …)} остались отдельной веткой и почти не вызываются (их по-прежнему держит
 * {@link MixinRenderUtilsSkin}). Все заливки и рамки сходятся в {@code drawRect(x, y, w, h, color, scale)} — там цвет
 * malilib меняется на токен aell-ui ({@link SkinColors}); окна и панели ({@code drawOutlinedBox} с тёмным фоном) —
 * скруглённой карточкой. {@code require = 0}: переименуют — останется вид malilib.
 */
@Environment(EnvType.CLIENT)
@Mixin(value = GuiContext.class, remap = false)
public abstract class MixinGuiContextSkin
{
    @ModifyVariable(method = "drawRect(IIIIIF)V", at = @At("HEAD"), argsOnly = true, ordinal = 4, require = 0)
    private int layerlist$skinColor(int color)
    {
        return LitematicaSkin.skinning() ? SkinColors.map(color) : color;
    }

    @Inject(method = "drawOutlinedBox(IIIIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$skinPanel(int x, int y, int width, int height, int colorBg, int colorBorder, CallbackInfo ci)
    {
        if (LitematicaSkin.skinning() && SkinColors.isPanel(colorBg))
        {
            SkinPaint.panel((GuiContext) (Object) this, x, y, width, height, colorBg);
            ci.cancel();
        }
    }
}
