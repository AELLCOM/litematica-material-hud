package com.aell.layerlist.easyplace;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * Поиск нужного предмета у игрока: рука, вторая рука, хотбар (сменой слота) и
 * остальной инвентарь (через штатный pick-block Litematica). В творческом режиме инструмента доводки
 * может не быть вовсе — тогда он берётся «из ничего», как блоки берёт pick-block Litematica (жалоба
 * 09.10.2026: в креативе не доводились книги в полке, ягоды на лозах, свечи и прочее с инструментом).
 */
@Environment(EnvType.CLIENT)
public final class Hands
{
    /** Образцы инструментов доводки для творческого режима — первый подходящий под условие. */
    private static final List<Supplier<ItemStack>> CREATIVE_SAMPLES = List.of(
            () -> new ItemStack(Items.SHEARS), () -> new ItemStack(Items.IRON_AXE), () -> new ItemStack(Items.IRON_SHOVEL),
            () -> new ItemStack(Items.IRON_HOE), () -> new ItemStack(Items.FLINT_AND_STEEL), () -> new ItemStack(Items.FIRE_CHARGE),
            () -> new ItemStack(Items.WATER_BUCKET), () -> new ItemStack(Items.BUCKET), () -> new ItemStack(Items.HONEYCOMB),
            () -> new ItemStack(Items.BONE_MEAL), () -> new ItemStack(Items.BOOK), () -> new ItemStack(Items.GLOWSTONE),
            () -> new ItemStack(Items.ENDER_EYE), () -> new ItemStack(Items.GLASS_BOTTLE),
            () -> net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,
                    net.minecraft.world.item.alchemy.Potions.WATER),
            () -> new ItemStack(Items.LAVA_BUCKET), () -> new ItemStack(Items.POWDER_SNOW_BUCKET));

    private Hands() {}

    /** Инструмент «из ничего» для творческого режима; null — не творческий режим или образца под условие нет. */
    private static @Nullable ItemStack creativeSample(Player player, Predicate<ItemStack> tool)
    {
        if (! player.hasInfiniteMaterials())
        {
            return null;
        }

        for (Supplier<ItemStack> sample : CREATIVE_SAMPLES)
        {
            ItemStack stack = sample.get();

            if (tool.test(stack))
            {
                return stack;
            }
        }

        return null;
    }

    /** Рука, в которой предмет уже лежит или оказался после смены слота; null — предмета нет. */
    public static @Nullable InteractionHand with(LocalPlayer player, @Nullable Predicate<ItemStack> tool)
    {
        if (tool == null)
        {
            return InteractionHand.MAIN_HAND;
        }

        if (tool.test(player.getOffhandItem()))
        {
            return InteractionHand.OFF_HAND;
        }

        if (tool.test(player.getMainHandItem()))
        {
            return InteractionHand.MAIN_HAND;
        }

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < Inventory.getSelectionSize(); ++slot)
        {
            if (tool.test(inventory.getItem(slot)))
            {
                inventory.setSelectedSlot(slot);

                return InteractionHand.MAIN_HAND;
            }
        }

        for (int slot = Inventory.getSelectionSize(); slot < inventory.getNonEquipmentItems().size(); ++slot)
        {
            ItemStack stack = inventory.getItem(slot);

            if (! tool.test(stack))
            {
                continue;
            }

            int before = inventory.getSelectedSlot();

            if (fromStorage(Minecraft.getInstance(), slot, stack) && tool.test(player.getMainHandItem()))
            {
                return InteractionHand.MAIN_HAND;
            }

            // Обмен придержали (ответ сервера ещё в пути), а ячейку Litematica уже переключила — вернём прежнюю
            inventory.setSelectedSlot(before);

            return null;
        }

        ItemStack sample = creativeSample(player, tool);

        return sample != null && give(Minecraft.getInstance(), player, sample) ? InteractionHand.MAIN_HAND : null;
    }

    /**
     * Творческий режим: предмет «из ничего» в руку, ничего не затирая. Пустая ячейка хотбара, а если таких нет — вещь из
     * выбранной сначала уезжает в рюкзак. {@code false} — места не нашлось.
     */
    static boolean give(Minecraft mc, LocalPlayer player, ItemStack stack)
    {
        if (mc.gameMode == null)
        {
            return false;
        }

        Inventory inventory = player.getInventory();
        int hand = inventory.getSelectedSlot();

        // Сначала пустые ячейки (рука — первой), потом те, что можно освободить. Запертые не трогаем
        for (boolean empty : new boolean[] { true, false })
        {
            for (int i = 0; i < Inventory.getSelectionSize(); ++i)
            {
                int slot = (hand + i) % Inventory.getSelectionSize();

                if (com.aell.layerlist.core.HotbarLocks.locked(slot)
                        || (empty && ! inventory.getItem(slot).isEmpty()) || ! stash(mc, player, slot))
                {
                    continue;
                }

                putCreative(mc, player, slot, stack);
                inventory.setSelectedSlot(slot);

                return true;
            }
        }

        EpDebug.say("творческий режим: в инвентаре нет места под " + stack.getItem() + ", вещи в хотбаре не трогаю");

        return false;
    }

    /**
     * Творческий режим: освободить ячейку хотбара — вещь уезжает в свободную ячейку рюкзака. Рюкзак полон — ячейкой
     * можно пожертвовать, только если в ней обычный предмет без своих данных: такой берётся из меню заново.
     */
    static boolean stash(Minecraft mc, LocalPlayer player, int hotbar)
    {
        Inventory inventory = player.getInventory();
        ItemStack have = inventory.getItem(hotbar);

        if (have.isEmpty())
        {
            return true;
        }

        for (int slot = Inventory.getSelectionSize(); slot < inventory.getNonEquipmentItems().size(); ++slot)
        {
            if (inventory.getItem(slot).isEmpty())
            {
                ItemStack moved = have.copy();
                inventory.setItem(slot, moved);
                mc.gameMode.handleCreativeModeItemAdd(moved, slot);

                return true;
            }
        }

        return have.getComponentsPatch().isEmpty();
    }

    static void putCreative(Minecraft mc, LocalPlayer player, int hotbar, ItemStack stack)
    {
        player.getInventory().setItem(hotbar, stack);
        mc.gameMode.handleCreativeModeItemAdd(stack, 36 + hotbar);
    }

    /**
     * Предмет из инвентаря (не из хотбара) в руку штатным pick-block Litematica; {@code false} — Litematica не смогла.
     *
     * <p>В творческом режиме Litematica кладёт копию в хотбар только у клиента: серверу о ней говорит тот, кто её
     * позвал (сама она шлёт пакет следом, в {@code schematicWorldPickBlock}). Без пакета сервер кликал тем, что
     * лежало в ячейке раньше, — вместо подушки на сундук вставал второй сундук (06.12.2026).
     */
    public static boolean fromStorage(Minecraft mc, int slot, ItemStack stack)
    {
        try
        {
            fi.dy.masa.litematica.util.InventoryUtils.setPickedItemToHand(slot, stack.copy(), mc);
        }
        catch (RuntimeException | LinkageError e)
        {
            return false;
        }

        LocalPlayer player = mc.player;

        if (player != null && player.hasInfiniteMaterials() && mc.gameMode != null)
        {
            mc.gameMode.handleCreativeModeItemAdd(player.getMainHandItem(), 36 + player.getInventory().getSelectedSlot());
        }

        return true;
    }

    /**
     * Сказать серверу о выбранной ячейке сейчас же. Клик правой кнопкой делает это сам, а удар
     * ({@code startDestroyBlock}) — нет: сервер счёл бы его сделанным прежним предметом, и то, что ломается с одного
     * удара, вернулось бы на место.
     */
    static void sendSelectedSlot(Minecraft mc)
    {
        if (mc.gameMode != null)
        {
            ((com.aell.layerlist.mixin.easyplace.IMixinMultiPlayerGameMode) mc.gameMode).layerlist$sendCarriedItem();
        }
    }

    /** Есть ли предмет где-нибудь у игрока — без смены слота и без pick-block. */
    public static boolean has(Player player, Predicate<ItemStack> tool)
    {
        if (tool.test(player.getOffhandItem()) || tool.test(player.getMainHandItem()))
        {
            return true;
        }

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); ++slot)
        {
            if (tool.test(inventory.getItem(slot)))
            {
                return true;
            }
        }

        return creativeSample(player, tool) != null;
    }
}
