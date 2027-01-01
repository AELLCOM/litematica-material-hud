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
 * В 0.30.0 добавились ещё три карты блок-сущностей (MaterialListBlockEntityInfo), вариант на семь аргументов убран.
 * Ищем любой из трёх один раз; в лишние передаём пустые карты: сущности HUD считает сам
 * ({@link SchematicEntities}) — по всей схеме и со сверкой цвета, содержимого и поворота, а блоки с
 * блок-сущностями идут, как и раньше, через карты состояний.
 */
@Environment(EnvType.CLIENT)
final class MaterialListCompat
{
    /** Сколько карт подряд принимает найденный вариант: 3 (блоки), 6 (+ сущности) или 9 (+ блок-сущности). */
    private static final int[] MAP_COUNTS = { 9, 6, 3 };
    private static final Found FOUND = resolve();

    private MaterialListCompat()
    {
    }

    private record Found(MethodHandle handle, int maps)
    {
    }

    private static Found resolve()
    {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        Class<?> map = Object2IntOpenHashMap.class;
        ReflectiveOperationException last = null;

        // 0.30.0+: девять карт; 0.29.1–0.29.2: шесть; до 0.29.0 включительно: три. Последний параметр — игрок
        for (int maps : MAP_COUNTS)
        {
            Class<?>[] params = new Class<?>[maps + 1];
            java.util.Arrays.fill(params, map);
            params[maps] = Player.class;

            try
            {
                return new Found(lookup.findStatic(MaterialListUtils.class, "getMaterialList",
                        MethodType.methodType(List.class, params)), maps);
            }
            catch (NoSuchMethodException | IllegalAccessException e)
            {
                last = e;
            }
        }

        throw new IllegalStateException("Litematica: не найден MaterialListUtils.getMaterialList", last);
    }

    @SuppressWarnings("unchecked")
    static List<MaterialListEntry> getMaterialList(Object2IntOpenHashMap<BlockState> total,
            Object2IntOpenHashMap<BlockState> missing, Object2IntOpenHashMap<BlockState> mismatch, Player player)
    {
        // Каждый раз новые пустые карты: общую Litematica могла бы изменить
        Object[] args = new Object[FOUND.maps() + 1];
        args[0] = total;
        args[1] = missing;
        args[2] = mismatch;

        for (int i = 3; i < FOUND.maps(); ++i)
        {
            args[i] = new Object2IntOpenHashMap<>();
        }

        args[FOUND.maps()] = player;

        try
        {
            return (List<MaterialListEntry>) FOUND.handle().invokeWithArguments(args);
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
     * «Есть с собой» каждой строки — заново по инвентарю, по виду предмета. Числам Litematica верить нельзя: с 0.30.1
     * она кладёт инвентарь в карту вместе с компонентами предмета, а строки блоков ищет в ней без них — ключи не
     * сходятся, и у каждой строки «есть 0» (22.12.2026: в HUD все числа красные, хотя предметов хватает). Её же
     * {@code updateAvailableCounts} там сверяет и компоненты: переименованный блок — «нет», перенос берёт лишний.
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

        if (Configs.Generic.MATERIAL_LIST_COUNT_ENDER_CACHE.getBooleanValue())
        {
            NbtInventory ender = Registry.ENTITY_DATA_REGISTRY.chestTracker().getEnderCache();
            addByItem(have, ender == null ? null : ender.toInventory(27));
        }

        for (MaterialListEntry entry : list)
        {
            entry.setCountAvailable(have.getInt(entry.getStack().getItem()));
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
