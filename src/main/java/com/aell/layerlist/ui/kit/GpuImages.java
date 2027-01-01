package com.aell.layerlist.ui.kit;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuSampler;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Свои картинки в видеопамяти под именем в {@code TextureManager} (Minecraft 26.4+: {@code DynamicTexture} больше нет).
 * Менеджер такие текстуры сам не закрывает ({@code ExternalTextureProvider.releaseTexture} пуст) — закрывает
 * владелец, поэтому выданные ресурсы помним здесь и отдаём в {@link #release}. Только клиентский поток.
 */
@Environment(EnvType.CLIENT)
public final class GpuImages
{
    private static final Map<Identifier, TextureResources> OWNED = new HashMap<>();

    private GpuImages()
    {
    }

    /**
     * Загрузить {@code image} в видеопамять и зарегистрировать как {@code id}. Картинка закрывается здесь же:
     * пиксели уже на видеокарте. {@code sampler} — {@code null}: как у игры (повтор, ближайший сосед).
     */
    public static void register(Identifier id, NativeImage image, @Nullable GpuSampler sampler)
    {
        TextureResources made;

        try (image)
        {
            made = sampler == null
                    ? TextureResources.from2dImage(id::toString, image)
                    : TextureResources.from2dImage(id::toString, image, sampler);
        }

        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(made));
        TextureResources old = OWNED.put(id, made);

        if (old != null)
        {
            old.close();
        }
    }

    /** Забыть имя и отдать видеопамять; чужое или уже отданное имя — ничего не делает. */
    public static void release(Identifier id)
    {
        TextureResources held = OWNED.remove(id);

        if (held != null)
        {
            Minecraft.getInstance().getTextureManager().release(id);
            held.close();
        }
    }
}
