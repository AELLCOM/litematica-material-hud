package com.aell.layerlist.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Обрезка голограммы зоной Zone Focus: сосед прячет блоки, рамки и стойки вне выбранной зоны, а слои Litematica об этом не
 * знают ({@code isPositionWithinRange} отвечает только про слои). Свои прицел и подсветка спрашивают здесь, иначе
 * Easy Place ставил бы невидимое, а у спрятанных рамок оставались контуры (25.12.2026). Без Zone Focus видно всё.
 */
@Environment(EnvType.CLIENT)
public final class ZoneClip
{
    private static final @Nullable MethodHandle CONTAINS = find();

    private ZoneClip() {}

    private static @Nullable MethodHandle find()
    {
        if (! FabricLoader.getInstance().isModLoaded("zonefocus"))
        {
            return null;
        }

        try
        {
            return MethodHandles.publicLookup().findStatic(Class.forName("com.aell.zonefocus.zone.ZoneRenderClip"), "contains",
                    MethodType.methodType(boolean.class, int.class, int.class, int.class));
        }
        catch (ReflectiveOperationException | LinkageError e)
        {
            return null;
        }
    }

    /** Голограмма этой клетки не спрятана зоной. */
    public static boolean shown(BlockPos pos)
    {
        if (CONTAINS == null)
        {
            return true;
        }

        try
        {
            return (boolean) CONTAINS.invokeExact(pos.getX(), pos.getY(), pos.getZ());
        }
        catch (Throwable e)
        {
            return true;
        }
    }
}
