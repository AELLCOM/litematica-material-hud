package com.aell.layerlist.storage;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.DataItems;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.hud.TransferButton;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Что из нужного по списку HUD лежит внутри шалкера или мешочка (вложенные тоже). Подсветка ячеек и подсказка
 * берут ответ отсюда. «Нужно» — строка счёта HUD (он уже учитывает слой, зону и Party; «С учётом склада» строк
 * не убирает — берётся {@link LayerCountManager#getAllEntries}), по которой ещё не хватает хотя бы одного
 * предмета; предмет внутри сверяется со строкой теми же правилами, что и кнопка переноса
 * ({@link TransferButton#matches}).
 *
 * <p>Разбор содержимого дорогой (стеки копируются), а ячейки рисуются каждый кадр, поэтому результат помнится:
 * по самому компоненту содержимого (при любом изменении внутри он заменяется) и по списку счёта — пока сам список
 * тот же (тот же объект), ответы остаются верными, а новый список сбрасывает всё. Только клиентский поток.
 */
@Environment(EnvType.CLIENT)
public final class NeededInside
{
    /** Сколько строк подсказки занимают нужные предметы, остальное сворачивается в «…и ещё N». */
    private static final int TOOLTIP_LINES = 3;
    private static final int CACHE_LIMIT = 512;
    private static final Result NONE = new Result(List.of());

    private static List<MaterialListEntry> revision;
    private static List<MaterialListEntry> needs = List.of();
    private static final Map<Object, Result> CACHE = new HashMap<>();

    /** Одна нужная строка списка и сколько её предметов лежит внутри. */
    public record Hit(MaterialListEntry entry, int inside)
    {
    }

    public record Result(List<Hit> hits)
    {
    }

    private NeededInside()
    {
    }

    /** Один раз из {@code onInitializeClient}: строки подсказки к шалкеру или мешочку в открытом окне. */
    public static void register()
    {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            // Подсказки строит и фоновый поток (поиск креатива собирает их для всех предметов) — туда не лезем:
            // кэш и список HUD живут в клиентском потоке
            Minecraft mc = Minecraft.getInstance();

            if (mc.isSameThread() && mc.gui.screen() instanceof AbstractContainerScreen<?>)
            {
                addTooltip(stack, lines);
            }
        });
    }

    /** Нужное внутри этого предмета; {@code null} — предмет не хранилище, настройка выключена или нужного нет. */
    public static @Nullable Result of(ItemStack stack)
    {
        if (! LayerListConfigs.HIGHLIGHT_SHULKERS_NEEDED.getBooleanValue() || stack.isEmpty())
        {
            return null;
        }

        Object key;

        if (TransferButton.shulker(stack))
        {
            key = stack.get(DataComponents.CONTAINER);
        }
        else if (stack.getItem() instanceof BundleItem)
        {
            key = stack.get(DataComponents.BUNDLE_CONTENTS);
        }
        else
        {
            return null;
        }

        if (key == null)
        {
            return null;
        }

        try
        {
            // Полный счёт, без «С учётом склада»: тот прячет из HUD строки, которых хватает в инвентаре и
            // сундуках, а шалкер с нужным — как раз то место, где оно лежит; его и надо показать
            List<MaterialListEntry> list = LayerCountManager.getInstance().getAllEntries();

            if (list != revision)
            {
                rebuild(list);
            }

            if (needs.isEmpty())
            {
                return null;
            }

            Result result = CACHE.get(key);

            if (result == null)
            {
                if (CACHE.size() >= CACHE_LIMIT)
                {
                    CACHE.clear();
                }

                result = scan(stack);
                CACHE.put(key, result);
            }

            return result.hits.isEmpty() ? null : result;
        }
        catch (RuntimeException | LinkageError e)
        {
            return null;
        }
    }

    public static void clear()
    {
        revision = null;
        needs = List.of();
        CACHE.clear();
    }

    private static void rebuild(List<MaterialListEntry> list)
    {
        List<MaterialListEntry> missing = new ArrayList<>();

        for (MaterialListEntry entry : list)
        {
            if (entry.getCountMissing() > 0)
            {
                missing.add(entry);
            }
        }

        needs = missing;
        revision = list;
        CACHE.clear();
    }

    private static Result scan(ItemStack box)
    {
        int[] counts = new int[needs.size()];

        StorageIndex.forEachInside(box, inner -> {
            for (int i = 0; i < counts.length; ++i)
            {
                if (TransferButton.matches(inner, needs.get(i).getStack()))
                {
                    counts[i] += inner.getCount();
                    break;
                }
            }
        });

        List<Hit> hits = new ArrayList<>();

        for (int i = 0; i < counts.length; ++i)
        {
            if (counts[i] > 0)
            {
                hits.add(new Hit(needs.get(i), counts[i]));
            }
        }

        return hits.isEmpty() ? NONE : new Result(hits);
    }

    private static void addTooltip(ItemStack stack, List<Component> lines)
    {
        Result result = of(stack);

        if (result == null)
        {
            return;
        }

        int shown = Math.min(TOOLTIP_LINES, result.hits.size());

        for (int i = 0; i < shown; ++i)
        {
            Hit hit = result.hits.get(i);
            lines.add(Component.translatable("layerlist.tooltip.needed_inside", DataItems.label(hit.entry.getStack()),
                    hit.inside, hit.entry.getCountMissing()).withStyle(ChatFormatting.GOLD));
        }

        if (result.hits.size() > shown)
        {
            lines.add(Component.translatable("layerlist.tooltip.needed_inside.more", result.hits.size() - shown)
                    .withStyle(ChatFormatting.GOLD));
        }
    }
}
