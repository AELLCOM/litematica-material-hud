package com.aell.layerlist.ghost;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.easyplace.DigGuard;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;

/**
 * «Показывать только лишнее». Пока игрок включил эту опцию и «Не копать лишнего» сейчас работает, голограмма
 * схемы не рисуется вовсе, а в мире подсвечиваются только блоки, которые нужно убрать
 * ({@link com.aell.layerlist.verify.LayerVerifier}). Здесь — только состояние режима и счётчики для проверки;
 * сами правки живут в местах, где что-то рисуется или выбирается.
 *
 * <p>Картинку прячет миксин на {@code LitematicaRenderer}: он отменяет рисование блоков, сущностей, сущностей
 * блоков и оверлея, ничего не перестраивая и не трогая сохранённые настройки Litematica. Если за полминуты
 * после включения режима этот миксин ни разу не сработал, хотя Litematica рисует схему (другое устройство класса),
 * включается запасной путь: сборка чанков схемы пропускает все клетки ({@code MixinChunkRendererSchematicVbo}),
 * и чанки один раз перестраиваются. Клиентский поток; признак {@link #on()} читается и из потоков сборки чанков.
 */
@Environment(EnvType.CLIENT)
public final class DigClear
{
    /** Сколько тиков с нарисованным кадром ждать срабатывания миксина, прежде чем включить запасной путь. */
    private static final int HOOK_WAIT_TICKS = 600;

    private static volatile boolean on;
    private static volatile boolean fallback;
    private static int version;
    private static int hooks;
    private static int hooksAtStart;
    private static int waited;
    private static int frames;
    private static int framesAtTick;

    private DigClear() {}

    /** Режим действует сейчас. */
    public static boolean on()
    {
        return on;
    }

    /** Растёт при каждом включении и выключении режима. */
    public static int version()
    {
        return version;
    }

    /** Голограмму прячет запасной путь (сборка чанков), а не миксин на рендерер. */
    public static boolean fallback()
    {
        return fallback;
    }

    /** Сколько раз миксин на рендерер отменил рисование за всё время (для проверки). */
    public static int hooks()
    {
        return hooks;
    }

    /**
     * Опция включена, «Не копать лишнего» работает (с учётом «только с Easy Place») и схема загружена.
     * Общие опции читаются через мост, поэтому верно и тогда, когда Easy Place ведёт отдельный мод.
     */
    public static boolean wanted()
    {
        return LayerListConfigs.EP_DIG_CLEAR.getBooleanValue() && DigGuard.active()
                && SchematicWorldHandler.getSchematicWorld() != null;
    }

    /** Миксин на рендерер Litematica отменил очередной вызов: спросить, прятать ли. */
    public static boolean hide()
    {
        if (! on)
        {
            return false;
        }

        ++hooks;

        return true;
    }

    /** Кадр мира нарисован (из {@code BEFORE_GIZMOS}): без кадров миксин на рендерер и не должен срабатывать. */
    public static void onFrame()
    {
        ++frames;
    }

    public static void onClientTick(Minecraft mc)
    {
        boolean drawn = frames != framesAtTick;
        framesAtTick = frames;
        boolean now = mc.level != null && mc.player != null && wanted();

        if (now != on)
        {
            on = now;
            ++version;
            waited = 0;
            hooksAtStart = hooks;

            if (fallback)
            {
                fallback = false;
                InventoryGhosts.refreshRenderers();
            }
        }

        if (! on || fallback)
        {
            return;
        }

        if (hooks != hooksAtStart || ! litematicaDraws())
        {
            waited = 0;
            hooksAtStart = hooks;

            return;
        }

        // Окно свёрнуто или мир не рисуется: кадров нет — ждать нечего, это не «миксин не встал»
        if (! drawn)
        {
            return;
        }

        if (++waited >= HOOK_WAIT_TICKS)
        {
            fallback = true;
            InventoryGhosts.refreshRenderers();
        }
    }

    private static boolean litematicaDraws()
    {
        try
        {
            return Configs.Visuals.ENABLE_RENDERING.getBooleanValue()
                    && Configs.Visuals.ENABLE_SCHEMATIC_RENDERING.getBooleanValue();
        }
        catch (RuntimeException | LinkageError e)
        {
            return false;
        }
    }
}
