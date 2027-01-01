package com.aell.layerlist.ghost;

import com.aell.layerlist.config.LayerListConfigs;
import fi.dy.masa.malilib.util.position.IntBoundingBox;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * «Быстрый кадр на больших схемах»: отбор столбцов и блоков с сущностями; подсветка одним проходом — {@link GhostOverlay}.
 * Litematica проверяет, виден ли столбец чанка, по коробке на всю высоту мира:
 * глядя сверху на постройку в двадцать блоков высотой, она рисует и её дальние столбцы, которых в кадре нет. Настоящая
 * высота известна — это коробки схем в чанке; по ним и смотрим.
 */
@Environment(EnvType.CLIENT)
public final class GhostBounds
{
    /** Запас вверх и вниз: модели и сущности схемы (стойка на крайнем блоке, рамка, гаст) выходят за её коробку. */
    private static final int MARGIN = 8;

    /** Меши столбца: есть ли среди блоков с сущностями те, что видны на любом расстоянии (маяк). */
    public interface AnyDistance
    {
        boolean layerlist$anyDistance();
    }

    private GhostBounds() {}

    private static boolean broken;

    public static boolean on()
    {
        return ! broken && LayerListConfigs.GHOST_FAST_FRAME.getBooleanValue();
    }

    /** Наш способ рисовать дал сбой (другая сборка Litematica, чужой мод): дальше до перезапуска — её собственный. */
    public static void failed(Throwable why)
    {
        broken = true;
        LoggerFactory.getLogger("layerlist/holograms").error("«Быстрый кадр на больших схемах» выключен до перезапуска игры: сбой отрисовки", why);
    }

    /** Коробка столбца {@code full}, сжатая по высоте до коробок схем. {@code null} — схем нет, сжимать не по чему. */
    public static @Nullable AABB tight(AABB full, List<IntBoundingBox> boxes)
    {
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;

        for (IntBoundingBox box : boxes)
        {
            minY = Math.min(minY, box.minY());
            maxY = Math.max(maxY, box.maxY());
        }

        return minY > maxY ? null : new AABB(full.minX, Math.max(full.minY, minY - MARGIN), full.minZ,
                full.maxX, Math.min(full.maxY, maxY + 1 + MARGIN), full.maxZ);
    }

    /** Коробка блока с сущностью: крышка сундука, знамя в два блока, висячая табличка — в пределах клетки вокруг. */
    public static AABB around(int x, int y, int z)
    {
        return new AABB(x - 1.0D, y - 1.0D, z - 1.0D, x + 2.0D, y + 2.0D, z + 2.0D);
    }
}
