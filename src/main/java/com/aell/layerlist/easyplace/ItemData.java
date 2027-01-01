package com.aell.layerlist.easyplace;

import fi.dy.masa.litematica.mixin.block.IMixinAbstractBlock;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Bees;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.PotDecorations;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Блоки, у которых предмет различается не состоянием, а компонентами: узор
 * баннера, черепки горшка, профиль головы. Состояние блока у трёх баннеров с
 * разными узорами одно и то же, поэтому подбор по состоянию их не различает.
 * И невидимый блок света: уровень у него в состоянии, но предмет «Свет» одного
 * вида на все 16 уровней — уровень лежит в компоненте {@code block_state}, и
 * Litematica, сверяя руку только по виду предмета, ставила свет 15 вместо 7.
 *
 * У Litematica требуемый предмет берётся как
 * {@code litematica_getPickStack(world, pos, state, false)} — без данных блока —
 * и кешируется в MaterialCache по одному BlockState, так что узор теряется
 * дважды. Здесь мы строим предмет с данными и сравниваем именно те компоненты,
 * которые задают его тождество.
 */
@Environment(EnvType.CLIENT)
public final class ItemData
{
    private ItemData() {}

    /** Стоит ли для этого блока смотреть на компоненты, а не только на состояние. */
    public static boolean matters(BlockState state)
    {
        return state.getBlock() instanceof AbstractBannerBlock
                || state.getBlock() instanceof DecoratedPotBlock
                || state.getBlock() instanceof AbstractSkullBlock
                || state.getBlock() instanceof LightBlock;
    }

    /**
     * Статуя медного голема (слово владельца 19.11.2026: «набираются, игнорируя позу; учитывается только окисленность
     * и воск»). Окисленность и воск — разные блоки и предметы, а поза — свойство блока, которое предмет носит в
     * компоненте {@code block_state}: статуи из разных поз не складываются в стопку и не равны при строгой сверке,
     * хотя клетке схемы годится любая — позу мод доводит кликами ({@link StateFix}).
     */
    public static boolean statue(BlockState state)
    {
        return state.getBlock() instanceof net.minecraft.world.level.block.CopperGolemStatueBlock;
    }

    public static boolean statue(ItemStack stack)
    {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem item
                && item.getBlock() instanceof net.minecraft.world.level.block.CopperGolemStatueBlock;
    }

    /**
     * Предмет статуи для клетки схемы: обычный, как из верстака (у него в игре записана поза «стоит»), а не с позой
     * клетки — годится статуя в любой позе.
     */
    public static ItemStack statueStack(BlockState state)
    {
        return state.getBlock().asItem().getDefaultInstance();
    }

    /** Требуемый предмет вместе с данными блока (узором, черепками, профилем). */
    public static ItemStack required(LevelReader schematicWorld, BlockPos pos, BlockState state)
    {
        try
        {
            ItemStack stack = ((IMixinAbstractBlock) state.getBlock())
                    .litematica_getPickStack(schematicWorld, pos, state, true);

            if (stack != null && ! stack.isEmpty())
            {
                return stack;
            }
        }
        catch (RuntimeException | LinkageError e)
        {
            // Схема без сущности блока или чужая реализация — падать нельзя
        }

        return state.getBlock().asItem().getDefaultInstance();
    }

    /**
     * Одинаковы ли предметы по тождеству: сам предмет и опознающие компоненты.
     * Отсутствующий компонент и пустой считаются одним и тем же — у баннера без
     * узора компонента может не быть вовсе, и иначе он не совпал бы сам с собой.
     * Имя, износ и прочее не сравниваем: переименованный баннер с тем же узором
     * для стройки годится.
     */
    public static boolean same(ItemStack stack, ItemStack required)
    {
        if (stack.isEmpty() || required.isEmpty() || ! stack.is(required.getItem()))
        {
            return false;
        }

        return patterns(stack).equals(patterns(required))
                && sherds(stack).equals(sherds(required))
                && java.util.Objects.equals(stack.get(DataComponents.PROFILE),
                        required.get(DataComponents.PROFILE))
                && lightLevel(stack) == lightLevel(required);
    }

    /**
     * Черепки вазы по сторонам — зад, лево, право, перёд; сторона без черепка — кирпич.
     *
     * <p>С 26.3 у «обычной» вазы два вида данных: предмет из верстака и из творческого несёт «четыре кирпича»
     * ({@code PotDecorations.allBrick}), а ваза без записи о сторонах (поставленная до 26.3, из структуры, из старой
     * схемы) — пустые стороны ({@link PotDecorations#EMPTY}). Выглядят и ставятся они одинаково, но
     * {@code PotDecorations.equals} их различает: обычная ваза не совпадала сама с собой — Easy Place её не ставил,
     * список заводил на неё две строки, а автонабор гонял вазы туда-сюда (05.12.2026). Здесь кирпич и пустая
     * сторона — одно и то же. Содержимое вазы в сравнении не участвует вовсе.
     */
    public static java.util.List<net.minecraft.world.item.Item> sherds(ItemStack stack)
    {
        return sherds(stack.getOrDefault(DataComponents.POT_DECORATIONS, PotDecorations.EMPTY));
    }

    public static java.util.List<net.minecraft.world.item.Item> sherds(PotDecorations decorations)
    {
        return java.util.List.of(side(decorations.back()), side(decorations.left()), side(decorations.right()),
                side(decorations.front()));
    }

    private static net.minecraft.world.item.Item side(java.util.Optional<net.minecraft.world.item.ItemStackTemplate> side)
    {
        return side.map(template -> template.item().value()).orElse(Items.BRICK);
    }

    /** Ваза без узора: на всех четырёх сторонах кирпич (или ничего). */
    public static boolean plainPot(java.util.List<net.minecraft.world.item.Item> sherds)
    {
        for (net.minecraft.world.item.Item sherd : sherds)
        {
            if (sherd != Items.BRICK)
            {
                return false;
            }
        }

        return true;
    }

    /** Все четыре стороны вазы одинаковы — как её ни поверни, выглядит она так же. */
    public static boolean sameSides(java.util.List<net.minecraft.world.item.Item> sherds)
    {
        net.minecraft.world.item.Item first = sherds.get(0);

        return sherds.get(1) == first && sherds.get(2) == first && sherds.get(3) == first;
    }

    /**
     * Поворот вазы в этой клетке схемы значения не имеет: узора на ней нет (слово владельца 05.12.2026: «ориентация
     * должна запрашиваться только к вазам с узором») или он со всех сторон один и тот же.
     */
    public static boolean potAnyFacing(net.minecraft.world.level.@Nullable BlockGetter schematicWorld, BlockPos pos,
            BlockState wanted)
    {
        if (! (wanted.getBlock() instanceof DecoratedPotBlock))
        {
            return false;
        }

        return sameSides(potSides(schematicWorld, pos));
    }

    /**
     * В мире стоит ваза с теми же сторонами, что в схеме. Защита копания даёт послабление поворота
     * ({@link #potFacingOf}) только такой: вазу с чужим узором в клетке обычной сломать можно. Годится лишь там,
     * где спрашивают спустя время после установки: в момент смены блока черепки с сервера ещё не пришли.
     */
    public static boolean potSameSides(net.minecraft.world.level.@Nullable BlockGetter schematicWorld,
            net.minecraft.world.level.@Nullable BlockGetter world, BlockPos pos)
    {
        return potSides(schematicWorld, pos).equals(potSides(world, pos));
    }

    /** Стороны вазы в клетке; сущности блока нет или её не прочитать — обычная ваза, как и предмет для неё. */
    private static java.util.List<net.minecraft.world.item.Item> potSides(
            net.minecraft.world.level.@Nullable BlockGetter level, BlockPos pos)
    {
        PotDecorations decorations = PotDecorations.EMPTY;

        try
        {
            if (level != null
                    && level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.DecoratedPotBlockEntity pot)
            {
                decorations = pot.getDecorations();
            }
        }
        catch (RuntimeException e)
        {
            // Чанк выгружен посреди чтения
        }

        return sherds(decorations);
    }

    /**
     * Состояние клетки схемы для сверки со стоящим блоком: у вазы, которой поворот безразличен
     * ({@code anyFacing}), он берётся у стоящей вазы — иначе верно поставленная ваза значилась бы «не тем состоянием».
     */
    public static BlockState potFacingOf(BlockState wanted, BlockState world, boolean anyFacing)
    {
        if (! anyFacing || ! (wanted.getBlock() instanceof DecoratedPotBlock) || ! world.is(wanted.getBlock()))
        {
            return wanted;
        }

        return wanted.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                world.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING));
    }

    /** Предмет «Свет» ровно того уровня, что у блока света {@code state}. */
    public static ItemStack lightStack(BlockState state)
    {
        return LightBlock.setLightOnStack(new ItemStack(Items.LIGHT), state.getValue(LightBlock.LEVEL));
    }

    /**
     * Уровень, который поставит предмет «Свет»: из компонента {@code block_state}, без него — 15 (уровень
     * блока по умолчанию). Не свет — -1.
     */
    public static int lightLevel(ItemStack stack)
    {
        if (! stack.is(Items.LIGHT))
        {
            return -1;
        }

        Integer level = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY)
                .get(LightBlock.LEVEL);

        return level != null ? level : LightBlock.MAX_LEVEL;
    }

    private static BannerPatternLayers patterns(ItemStack stack)
    {
        return stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
    }

    /**
     * Лежит ли у игрока предмет, в точности совпадающий с требуемым.
     *
     * <p>Тем же вопросом задаётся и сама Litematica: в выживании она ищет предмет через
     * {@code Inventory.findSlotMatchingItem}, а тот сверяет НАКЛАДКУ компонентов целиком.
     * Баннера с нужным узором в инвентаре нет — предмет в руку не встанет, и
     * {@code EntityUtils.getUsedHandForItem} вернёт null: клик не уйдёт вовсе.
     */
    public static boolean available(LocalPlayer player, ItemStack required)
    {
        if (required.isEmpty() || same(player.getMainHandItem(), required)
                || same(player.getOffhandItem(), required))
        {
            return true;
        }

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); ++slot)
        {
            if (same(inventory.getItem(slot), required))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Предмет игрока с теми же данными, что требует схема (узор, черепки, профиль), — копией, со всеми
     * его прочими компонентами; нет такого — сам {@code required}.
     *
     * <p>Litematica ищет предмет в инвентаре ванильным {@code findSlotMatchingItem}, а тот сверяет
     * компоненты целиком: баннер с тем же узором, но с именем или описанием (с сервера, из сундука
     * клана) не находился, в руку не вставал, и клик не уходил вовсе. Отдав ей копию предмета игрока,
     * мы сохраняем сверку по данным ({@link #same}), а поиск и выбор руки у неё срабатывают.
     */
    public static ItemStack owned(@Nullable LocalPlayer player, ItemStack required)
    {
        if (player == null || required.isEmpty())
        {
            return required;
        }

        for (ItemStack held : new ItemStack[]{player.getMainHandItem(), player.getOffhandItem()})
        {
            if (same(held, required))
            {
                return held.copyWithCount(1);
            }
        }

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); ++slot)
        {
            ItemStack stack = inventory.getItem(slot);

            if (same(stack, required))
            {
                return stack.copyWithCount(1);
            }
        }

        return required;
    }

    /**
     * Сказать вслух, что клетку не построить: нужен баннер с конкретным узором (горшок с
     * конкретными черепками), а такого в инвентаре нет.
     *
     * <p>Без этого сообщения пропажа выглядит поломкой мода: список материалов просит
     * просто «баннер» — кеш Litematica ключуется по BlockState, а узор в состояние не
     * входит, — игрок приносит баннер без узора, и клетка молча остаётся пустой. До того
     * как мод начал требовать предмет с данными, на её месте вставал баннер без узора,
     * то есть заведомо не по схеме.
     */
    public static void reportIfMissing(BlockPos pos, ItemStack required)
    {
        LocalPlayer player = Minecraft.getInstance().player;

        if (player == null || player.isCreative() || available(player, required))
        {
            return;
        }

        AutoPlaceState.countMissingItem(pos, required);
    }

    /** Внутри предмета что-то лежит: шалкер или сундук с вещами, улей с пчёлами. */
    public static boolean filled(ItemStack stack)
    {
        ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        Bees bees = stack.get(DataComponents.BEES);

        return (inside != null && inside.nonEmptyItems().iterator().hasNext()) || (bees != null && ! bees.bees().isEmpty());
    }

    /**
     * Берёт в руку предмет, совпадающий со схемой: сначала хотбар (смена слота),
     * потом остальной инвентарь через штатный pick-block Litematica.
     * Возвращает false, если такого предмета у игрока нет.
     */
    public static boolean takeInHand(LocalPlayer player, ItemStack required)
    {
        if (same(player.getMainHandItem(), required))
        {
            return true;
        }

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < Inventory.getSelectionSize(); ++slot)
        {
            if (same(inventory.getItem(slot), required))
            {
                inventory.setSelectedSlot(slot);

                return true;
            }
        }

        for (int slot = Inventory.getSelectionSize(); slot < inventory.getNonEquipmentItems().size(); ++slot)
        {
            ItemStack stack = inventory.getItem(slot);

            if (! same(stack, required))
            {
                continue;
            }

            return Hands.fromStorage(Minecraft.getInstance(), slot, stack) && same(player.getMainHandItem(), required);
        }

        return false;
    }

    /**
     * Нужный предмет для позиции, если у блока тождество в компонентах,
     * иначе null (обычным блокам эта проверка ни к чему).
     */
    public static @Nullable ItemStack requiredIfMatters(@Nullable LevelReader schematicWorld, BlockPos pos,
            BlockState state)
    {
        if (schematicWorld == null || ! matters(state))
        {
            return null;
        }

        ItemStack required = required(schematicWorld, pos, state);

        return required.isEmpty() ? null : required;
    }
}
