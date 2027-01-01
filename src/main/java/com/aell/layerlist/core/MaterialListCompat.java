package com.aell.layerlist.core;

import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.materials.MaterialListUtils;
import fi.dy.masa.malilib.registry.Registry;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.malilib.util.nbt.NbtInventory;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * {@link MaterialListUtils#getMaterialList} без привязки к версии Litematica.
 * В 0.29.1 к нему добавились три карты сущностей (MaterialListEntityInfo), а вариант
 * на четыре аргумента убрали — jar, собранный против 0.29.0, падал с NoSuchMethodError.
 * Ищем любой из двух один раз; в новый передаём пустые карты: сущности HUD считает сам
 * ({@link SchematicEntities}) — по всей схеме и со сверкой цвета, содержимого и поворота.
 */
@Environment(EnvType.CLIENT)
final class MaterialListCompat
{
    private static final MethodHandle GET_MATERIAL_LIST = resolve();
    /** Ложь — в этой Litematica нет счёта эндер-сундука ({@link #addEnderCache}). */
    private static boolean enderCache = true;

    private MaterialListCompat()
    {
    }

    private static MethodHandle resolve()
    {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        Class<?> map = Object2IntOpenHashMap.class;

        try
        {
            // 0.29.1+: блоки total/missing/mismatch, сущности total/missing/mismatch, игрок
            return lookup.findStatic(MaterialListUtils.class, "getMaterialList",
                    MethodType.methodType(List.class, map, map, map, map, map, map, Player.class));
        }
        catch (NoSuchMethodException | IllegalAccessException ignored)
        {
        }

        try
        {
            // до 0.29.0 включительно — только блоки; дописываем пустые карты сущностей
            MethodHandle h = lookup.findStatic(MaterialListUtils.class, "getMaterialList",
                    MethodType.methodType(List.class, map, map, map, Player.class));
            return MethodHandles.dropArguments(h, 3, map, map, map);
        }
        catch (NoSuchMethodException | IllegalAccessException e)
        {
            throw new IllegalStateException("Litematica: не найден MaterialListUtils.getMaterialList", e);
        }
    }

    @SuppressWarnings("unchecked")
    static List<MaterialListEntry> getMaterialList(Object2IntOpenHashMap<BlockState> total,
            Object2IntOpenHashMap<BlockState> missing, Object2IntOpenHashMap<BlockState> mismatch, Player player)
    {
        try
        {
            return (List<MaterialListEntry>) GET_MATERIAL_LIST.invoke(total, missing, mismatch,
                    new Object2IntOpenHashMap<>(), new Object2IntOpenHashMap<>(), new Object2IntOpenHashMap<>(),
                    player);
        }
        catch (RuntimeException | Error e)
        {
            throw e;
        }
        catch (Throwable t)
        {
            throw new IllegalStateException(t);
        }
    }

    /**
     * «Есть с собой» каждой строки — заново по инвентарю, по виду предмета, а не числами Litematica. С 0.30.1 (Minecraft
     * 26.4) она кладёт инвентарь в карту вместе с компонентами предмета, а строки блоков ищет в ней без них — ключи не
     * сходятся, и у каждой строки «есть 0»: все числа в HUD красные. В 26.2 Litematica пока считает по-старому, и числа
     * те же; так они не сломаются, если новая сверка придёт и сюда.
     *
     * <p>Что входит в счёт, решает по-прежнему Litematica ({@code getInventoryItemCounts}): содержимое шалкеров и
     * мешков, а с её настройкой — и эндер-сундук. Сводим её же карту по предмету — от правил сверки счёт не зависит.
     */
    static void recountAvailable(List<MaterialListEntry> list, @Nullable Player player)
    {
        if (player == null)
        {
            return;
        }

        Object2IntOpenHashMap<Item> have = new Object2IntOpenHashMap<>();
        addByItem(have, player.getInventory());
        addEnderCache(have);

        for (MaterialListEntry entry : list)
        {
            entry.setCountAvailable(have.getInt(entry.getStack().getItem()));
        }
    }

    /**
     * Эндер-сундук — по настройке Litematica. Опция и кеш появились в Litematica 0.28.6 и malilib 0.29.5; в более старых
     * их нет, и сама Litematica там считает только инвентарь — прямое обращение роняло бы игру.
     */
    private static void addEnderCache(Object2IntOpenHashMap<Item> have)
    {
        if (! enderCache)
        {
            return;
        }

        try
        {
            if (Configs.Generic.MATERIAL_LIST_COUNT_ENDER_CACHE.getBooleanValue())
            {
                NbtInventory ender = Registry.ENTITY_DATA_REGISTRY.chestTracker().getEnderCache();
                addByItem(have, ender == null ? null : ender.toInventory(27));
            }
        }
        catch (LinkageError e)
        {
            enderCache = false;
        }
    }

    private static void addByItem(Object2IntOpenHashMap<Item> have, @Nullable Container inventory)
    {
        if (inventory == null)
        {
            return;
        }

        Object2IntOpenHashMap<ItemType> counts = MaterialListUtils.getInventoryItemCounts(inventory);

        for (ItemType type : counts.keySet())
        {
            have.addTo(type.getStack().getItem(), counts.getInt(type));
        }
    }
}
