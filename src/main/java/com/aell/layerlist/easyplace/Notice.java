package com.aell.layerlist.easyplace;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/**
 * Пояснение над хотбаром, почему Easy Place не трогает клетку под прицелом.
 *
 * <p>Litematica при зажатой клавише пишет в ту же строку своё общее «действие заблокировано» — и на наш отказ, и в
 * тиках, когда клика не было вовсе (её собственный темп). Поэтому пояснение держится {@link #HOLD_MS} и после каждого
 * её сообщения ставится заново: {@link #flush} зовут с выхода обработчиков Easy Place и в конце каждого тика.
 */
@Environment(EnvType.CLIENT)
public final class Notice
{
    private static final long HOLD_MS = 600L;

    private static @Nullable String key;
    private static long until;

    private Notice() {}

    /** Показывать это пояснение ближайшие полсекунды; сама строка ставится в {@link #flush}. */
    static void hold(String message)
    {
        key = message;
        until = Util.getMillis() + HOLD_MS;
    }

    /** Клик ушёл — пояснение больше не к месту. */
    static void clear()
    {
        key = null;
    }

    public static void flush()
    {
        if (key == null)
        {
            return;
        }

        if (Util.getMillis() > until || Minecraft.getInstance().player == null)
        {
            key = null;

            return;
        }

        Minecraft.getInstance().gui.hud.setOverlayMessage(Component.translatable(key).withColor(0xE0902E), false);
    }
}
