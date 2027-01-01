package com.aell.layerlist.mixin.schematics;

import com.aell.layerlist.schematics.place.TopViewCamera;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.state.OptionsRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Вид сверху: облака (опция {@code schematicsTopHideClouds}) выключаются в снимке настроек кадра,
 * а не в самих настройках игрока — ничего не нужно возвращать и ничего не попадёт в
 * {@code options.txt}. Косметика — {@code require = 0}.
 */
@Environment(EnvType.CLIENT)
@Mixin(Options.class)
public abstract class MixinTopViewClouds
{
    // 26.4: снимок настроек кадра заполняют сами настройки (Options.extractRenderState), а не GameRenderer
    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void layerlist$hideClouds(OptionsRenderState state, CallbackInfo ci)
    {
        if (! TopViewCamera.hideClouds())
        {
            return;
        }

        // Только снимок кадра. Этим же методом игра заполняет снимок для предсборки шейдеров при перезагрузке
        // ресурсов (ShaderManager): выключи облака и там — их шейдеры не соберутся заранее
        Minecraft mc = Minecraft.getInstance();

        if (mc != null && mc.gameRenderer != null && state == mc.gameRenderer.gameRenderState().optionsRenderState)
        {
            state.cloudStatus = CloudStatus.OFF;
        }
    }
}
