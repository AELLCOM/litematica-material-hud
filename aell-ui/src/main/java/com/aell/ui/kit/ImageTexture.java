package com.aell.ui.kit;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Objects;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Картинка из массива ARGB в видеопамяти (встроенное превью Litematica в карточке и т. п.).
 * Держит одну текстуру на ключ: новый ключ — старая освобождается. Освобождать обязательно
 * ({@link #release()} при закрытии экрана): {@code TextureManager} сам не забывает
 * зарегистрированное, а с Minecraft 26.4 и не закрывает его — видеопамять отдаём сами.
 */
@Environment(EnvType.CLIENT)
public final class ImageTexture
{
    private final Identifier id;
    private @Nullable Object key;
    private @Nullable TextureResources resources;

    /** {@code id} — своё имя в пространстве мода, например {@code mod:path}. */
    public ImageTexture(Identifier id)
    {
        this.id = id;
    }

    /**
     * Текстура для ключа {@code key}; пиксели ({@code side}² ARGB построчно) загружаются только
     * при смене ключа. Битые данные — {@code null}.
     */
    public @Nullable Identifier get(Object key, int @Nullable [] argb, int side)
    {
        if (this.resources != null && Objects.equals(this.key, key))
        {
            return this.id;
        }

        this.release();

        if (argb == null || side <= 0 || argb.length != side * side)
        {
            return null;
        }

        TextureResources made;

        // Картинка нужна только на время загрузки: пиксели сразу уходят в видеопамять
        try (NativeImage image = new NativeImage(side, side, false))
        {
            for (int y = 0; y < side; ++y)
            {
                for (int x = 0; x < side; ++x)
                {
                    image.setPixel(x, y, argb[y * side + x]);
                }
            }

            made = TextureResources.from2dImage(this.id::toString, image);
        }

        Minecraft.getInstance().getTextureManager().registerProvider(this.id, new ExternalTextureProvider(made));
        this.resources = made;
        this.key = key;

        return this.id;
    }

    public void release()
    {
        TextureResources held = this.resources;

        if (held != null)
        {
            this.resources = null;
            Minecraft.getInstance().getTextureManager().release(this.id);
            held.close();
        }

        this.key = null;
    }
}
