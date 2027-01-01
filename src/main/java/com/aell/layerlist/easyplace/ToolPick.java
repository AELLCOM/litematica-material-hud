package com.aell.layerlist.easyplace;

import com.aell.layerlist.config.LayerListConfigs;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * «Брать инструмент для копания». Перед тем как блок начнёт ломаться, в руку берётся самый
 * быстрый подходящий инструмент из инвентаря — так же, как Easy Place берёт нужный блок для
 * установки: хотбар сменой слота, остальной инвентарь через штатный pick-block Litematica.
 *
 * <p>Инструмент, с которым блок не выпадет (камень без кирки), не выигрывает даже у пустой
 * руки. Только в выживании: в креативе блок ломается мгновенно чем угодно.
 *
 * <p>Выбор — «гонка с форой»: рука держит лидерство, пока какой-нибудь слот не окажется быстрее
 * лидера больше чем на {@link #LEAD}; при равенстве остаётся то, что раньше (рука, затем меньший
 * номер слота). Слоты экипировки (броня, вторая рука) в гонке не участвуют.
 */
@Environment(EnvType.CLIENT)
public final class ToolPick
{
    // Чем блок не добыть, тот ставим ниже любой настоящей скорости копания — даже ниже пустой руки
    private static final float NO_DROPS = -1.0F;
    // Насколько слот должен обогнать лидера, чтобы рука сменилась: равные по скорости руку не меняют
    private static final float LEAD = 1.0E-4F;

    private ToolPick() {}

    /** Вызывается в начале копания; сама решает, включена ли она. */
    public static void before(BlockPos pos)
    {
        // Инструмент для своего льда уже выбран: самый быстрый мог бы оказаться с «Шёлковым касанием»
        if (! LayerListConfigs.EP_AUTO_TOOL.getBooleanValue() || ! EasyPlaceModule.isActive()
                || ! DigGuard.easyPlaceOn() || IceWater.busy())
        {
            return;
        }

        pick(pos);
    }

    /** Взять лучший инструмент для блока в этой клетке. false — сменить руку не вышло. */
    static boolean pick(BlockPos pos)
    {
        Minecraft mc = Minecraft.getInstance();
        BlockState target = digTarget(mc, pos);

        if (target == null)
        {
            return false;
        }

        Inventory inventory = mc.player.getInventory();
        // Игрок сам ломает лёд, который должен стать водой («Лёд вместо воды»)
        boolean thaw = IceWater.thaws(pos);
        int slot = fasterSlot(inventory.getNonEquipmentItems(), target, rate(mc.player.getMainHandItem(), target, thaw), thaw);

        // Рука и так не хуже любого слота — менять нечего, но и неудачей это не считается
        return slot < 0 || takeInHand(mc, inventory, slot, pos);
    }

    /** Что будет копаться, или null — подбирать не для чего (нет игрока или мира, креатив, воздух). */
    private static @Nullable BlockState digTarget(Minecraft mc, BlockPos pos)
    {
        if (mc.player == null || mc.level == null || mc.player.isCreative())
        {
            return null;
        }

        BlockState state = mc.level.getBlockState(pos);

        return state.isAir() ? null : state;
    }

    /** Номер слота, который обгоняет руку (и всех, кто обогнал её раньше); -1 — никто не обогнал. */
    private static int fasterSlot(List<ItemStack> items, BlockState target, float handRate, boolean thaw)
    {
        int leader = -1;
        float toBeat = handRate + LEAD;

        for (int slot = 0; slot < items.size(); ++slot)
        {
            ItemStack stack = items.get(slot);
            float rate = stack.isEmpty() ? Float.NaN : rate(stack, target, thaw);

            // NaN не больше ничего: пустой слот гонку не выигрывает
            if (rate > toBeat)
            {
                leader = slot;
                toBeat = rate + LEAD;
            }
        }

        return leader;
    }

    /** Скорость копания этим предметом с учётом того, выпадет ли блок вообще (а лёд — станет ли водой). */
    private static float rate(ItemStack stack, BlockState target, boolean thaw)
    {
        boolean drops = ! target.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(target);

        return drops && ! (thaw && IceWater.keepsIce(stack)) ? speed(stack, target) : NO_DROPS;
    }

    /**
     * Скорость копания вместе с «Эффективностью». У предмета её нет: игра прибавляет её отдельно, свойством игрока
     * ({@code Player.getDestroySpeed}), и только когда сам предмет копает этот блок быстрее руки.
     */
    static float speed(ItemStack stack, BlockState target)
    {
        float speed = stack.getDestroySpeed(target);

        if (speed <= 1.0F)
        {
            return speed;
        }

        float[] bonus = { 0.0F };
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) ->
        {
            if (attribute.equals(Attributes.MINING_EFFICIENCY))
            {
                bonus[0] += (float) modifier.amount();
            }
        });

        return speed + bonus[0];
    }

    /** Хотбар — сменой выбранного слота; остальное — штатным pick-block Litematica. */
    static boolean takeInHand(Minecraft mc, Inventory inventory, int slot, BlockPos pos)
    {
        ItemStack tool = inventory.getItem(slot);

        if (Inventory.isHotbarSlot(slot))
        {
            inventory.setSelectedSlot(slot);
        }
        else if (! pickFromStorage(mc, inventory, slot, tool))
        {
            return false;
        }

        Hands.sendSelectedSlot(mc);
        EpDebug.say("инструмент для " + EpDebug.at(pos) + ": " + tool.getItem());

        return true;
    }

    /**
     * Litematica сначала переключает ячейку, потом меняет предметы местами, и обмен может не состояться: сразу после
     * установки его придерживает {@link InventorySync}. Тогда рука остаётся прежней — иначе в ней оказывалась бы
     * пустая ячейка, и камень игрок долбил бы кулаком.
     */
    private static boolean pickFromStorage(Minecraft mc, Inventory inventory, int slot, ItemStack tool)
    {
        int before = inventory.getSelectedSlot();
        ItemStack wanted = tool.copy();

        if (Hands.fromStorage(mc, slot, tool) && ItemStack.isSameItemSameComponents(inventory.getSelectedItem(), wanted))
        {
            return true;
        }

        inventory.setSelectedSlot(before);

        return false;
    }
}
