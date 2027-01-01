package com.aell.layerlist.easyplace;

import com.aell.layerlist.config.LayerListConfigs;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialCache;
import fi.dy.masa.litematica.util.EasyPlaceUtils;
import fi.dy.masa.litematica.util.RayTraceUtils;
import fi.dy.masa.litematica.util.WorldUtils;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.util.position.LayerRange;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Predicate;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import org.jetbrains.annotations.Nullable;

/**
 * «Лёд вместо воды» (24.12.2026, просьба игрока из Discord): воду там, где её просит схема, даёт обычный лёд.
 *
 * <p>Путь одной клетки: лёд встаёт в пустую клетку, сервер его подтверждает, мод лёд ломает (в выживании он становится
 * источником воды), вода приходит, и в неё встаёт сам блок схемы — сразу залитый, ведро не нужно. Чистой воде и столбу
 * пузырей последний шаг не нужен. Ломается по одной клетке за раз, и пока в налитую воду не встал её блок, следующий
 * лёд не трогаем: открытый источник успел бы растечься по стройке.
 *
 * <p>Лёд ставим и ломаем сами, а блок в готовую воду ставит обычный Easy Place Litematica: на один вызов обработчика
 * его прицел наводится на эту клетку ({@link #aim}). Так работает всё, что умеет обычная установка, — нужная половина,
 * сторона, предмет из рюкзака. Клавишу отпустили раньше — обработчик зовём сами ({@link #finish}).
 *
 * <p>Когда лёд воды не даст (правила {@code IceBlock.playerDestroy}): снизу нет ни блока, ни жидкости; вода в этом
 * измерении испаряется; инструмент с «Шёлковым касанием»; творческий режим. В последних трёх случаях опция молчит и
 * работает прежний порядок — сухой блок и ведро. Нет опоры снизу или кончился лёд: с ведром — прежний порядок, без
 * ведра клетка ждёт, а над хотбаром написано почему.
 *
 * <p>Чистая вода и водоросли ставятся, только когда вокруг достроено то, что её удержит ({@link #contained}): иначе
 * при удержании клавиши бассейн без стенок заливал бы всю стройку.
 */
@Environment(EnvType.CLIENT)
public final class IceWater
{
    private static final Predicate<ItemStack> ICE = stack -> stack.is(Items.ICE);
    private static final Predicate<ItemStack> BUCKET = stack -> stack.is(Items.WATER_BUCKET);

    private static final String NO_ICE = "layerlist.message.ice_none";
    private static final String NO_FLOOR = "layerlist.message.ice_floor";
    private static final String NO_WALLS = "layerlist.message.ice_walls";
    private static final String OCCUPIED = "layerlist.message.ice_occupied";
    private static final String NO_WATER = "layerlist.message.ice_dry";
    private static final String SILK_ONLY = "layerlist.message.ice_silk";

    /** Клеток в работе: больше за один проход взглядом не поставить. */
    private static final int LIMIT = 16;
    /** Тиков, после которых до льда так и не дошли руки: игрок отошёл. Наведётся снова — клетка вернётся. */
    private static final int ICE_IDLE = 100;
    /** Тиков на сам удар: рукой лёд ломается за 15, под водой — впятеро дольше, а на плаву — ещё впятеро. */
    private static final int DIG_LIMIT = 100;
    private static final int DIG_LIMIT_SLOW = 600;
    /** Столько раз сервер может вернуть лёд (не засчитать удар), дальше клетку не трогаем. */
    private static final int RETURN_LIMIT = 3;
    /** Тиков ждать воду от сервера после сломанного льда. */
    private static final int WATER_WAIT = 40;
    /** Тиков ждать, пока в воду встанет её блок: нет предмета, встал бы неверно — отпускаем прицел. */
    private static final int BLOCK_WAIT = 40;
    /** Свежую клетку дожимаем, даже если клавишу уже отпустили: наполовину сделанная хуже нетронутой. */
    private static final int FRESH = 40;
    /** Сколько помнить клетку, где лёд воды не дал (защита территории, плагин), чтобы не тратить лёд снова. */
    private static final long DRY_MS = 30_000L;
    private static final int DRY_CAP = 64;
    /** Насколько предмет должен быть быстрее, чтобы сменить руку. */
    private static final float LEAD = 1.0E-4F;

    private enum Stage
    {
        /** Клетка готова либо больше не наша. */
        DONE,
        /** Стоит лёд. */
        ICE,
        /** Лёд сломан, воду сервер ещё не прислал. */
        THAW,
        /** Вода налита, ждёт свой блок. */
        BLOCK
    }

    private enum Verdict
    {
        /** Обычная работа Easy Place, опция ни при чём. */
        PASS,
        /** Ставим лёд. */
        ICE,
        /** Клетка ждёт; причина — над хотбаром. */
        WAIT
    }

    private static final class Cell
    {
        final BlockPos pos;
        Stage stage = Stage.ICE;
        int ticks;
        /** Наш удар закончен, вода ожидается. */
        boolean broken;
        /** Сколько раз удар прошёл впустую. */
        int returned;

        Cell(BlockPos pos)
        {
            this.pos = pos;
        }
    }

    private static final Deque<Cell> CELLS = new ArrayDeque<>();
    private static final Map<BlockPos, Long> DRY = new HashMap<>();
    private static @Nullable Cell digging;
    private static int digTicks;
    private static @Nullable BlockPos clicking;
    private static @Nullable BlockHitResult aim;
    /** Обработчик Easy Place зовём сами ({@link #finish}): клавиша отпущена, и сделать он должен только наш блок в воду. */
    private static boolean finishing;

    private IceWater() {}

    public static boolean on()
    {
        return LayerListConfigs.EP_ICE_WATER.getBooleanValue() && LayerListConfigs.EP_FIX_WATERLOGGED.getBooleanValue()
                && EasyPlaceModule.isActive();
    }

    /** Лёд ломается прямо сейчас: рука занята, любой клик с другим предметом начал бы удар заново. */
    public static boolean busy()
    {
        return digging != null;
    }

    /** Обработчик Easy Place позвали мы сами: доводку, почву и сущности под взглядом игрока не трогаем. */
    public static boolean finishing()
    {
        return finishing;
    }

    /** Прямо сейчас уходит наш клик, ставящий лёд. */
    static boolean clicking()
    {
        return clicking != null;
    }

    /** Наш лёд ложится ровно в ту клетку, для которой взят. */
    static boolean placing(BlockPos target)
    {
        return clicking != null && clicking.equals(target);
    }

    /**
     * Клик для Easy Place Litematica вместо её собственного прицела: клетка с готовой водой ждёт свой блок. Живёт от
     * {@link #run} до выхода из того же обработчика.
     */
    public static @Nullable BlockHitResult aim()
    {
        return aim;
    }

    /** Обработчик Easy Place закончился — прицел Litematica снова её. */
    static void release()
    {
        aim = null;
    }

    public static void clear()
    {
        CELLS.clear();
        DRY.clear();
        digging = null;
        clicking = null;
        aim = null;
        OwnDig.clear();
    }

    /**
     * Начало обработчика Easy Place, после доводки состояний и почвы. {@code true} — клик израсходован: поставили лёд
     * или клетка ждёт.
     */
    public static boolean run()
    {
        aim = null;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        WorldSchematic schematic = schematicWorld();

        if (! on() || player == null || level == null || mc.gameMode == null || schematic == null || ! melting(player))
        {
            return false;
        }

        BlockHitResult ready = ready(mc, player, level);

        if (ready != null)
        {
            aim = ready;

            return false;
        }

        if (finishing)
        {
            return true;
        }

        // Под прицелом лёд там, где схема ждёт воду, — наш или оставшийся с прошлого раза: доломаем
        if (mc.hitResult instanceof BlockHitResult look && look.getType() == HitResult.Type.BLOCK
                && level.getBlockState(look.getBlockPos()).is(Blocks.ICE)
                && wet(schematic.getBlockState(look.getBlockPos())) && inLayer(look.getBlockPos()))
        {
            if (evaporates(level, look.getBlockPos()))
            {
                return false;
            }

            String why = standing(level, schematic, look.getBlockPos());

            if (why == null)
            {
                track(look.getBlockPos());

                return true;
            }

            BlockHitResult front = aimed(mc, player, level);

            // Лёд ждёт, но блок перед ним Easy Place поставить может
            if (front == null || front.getBlockPos().equals(look.getBlockPos()))
            {
                Notice.hold(why);

                return true;
            }
        }

        BlockHitResult aimed = aimed(mc, player, level);
        BlockHitResult cell = openWater(mc, player, level, schematic, aimed);

        if (cell == null && aimed != null)
        {
            BlockPos pos = aimed.getBlockPos();
            BlockPos above = pos.above();

            // Блок, на котором лёд не тает (водоросль, табличка в воде), ставим после воды над ним
            if (wet(level.getBlockState(pos)) && capsColumn(level, schematic, pos)
                    && inLayer(above) && ! AirTarget.hidden(level, schematic, above)
                    && obstacle(player, level, schematic, above) == null && near(mc, player, above))
            {
                cell = seen(mc, player, level, above);
                cell = cell != null ? cell : cube(player, above);
            }
            else if (thirsty(level, schematic, pos))
            {
                // Водоросли без воды не встать. Сюда приходят, когда лёд не поставить либо взгляд идёт мимо начала колонны
                String obstacle = obstacle(player, level, schematic, pos);

                if (obstacle != null)
                {
                    Notice.hold(obstacle);

                    return true;
                }

                cell = aimed;
            }
            else
            {
                switch (soaked(mc, player, level, schematic, pos))
                {
                    case ICE -> cell = aimed;
                    case WAIT ->
                    {
                        return true;
                    }
                    case PASS ->
                    {
                        return false;
                    }
                }
            }
        }

        if (cell == null)
        {
            return false;
        }

        // Лёд здесь уже сломан, вода в пути
        if (tracked(cell.getBlockPos()) != null)
        {
            return true;
        }

        return place(mc, player, level, cell);
    }

    /** Конец тика: ломаем лёд, ждём воду, отдаём готовые клетки обычной установке. */
    public static void onClientTick(Minecraft mc)
    {
        aim = null;

        if (CELLS.isEmpty())
        {
            return;
        }

        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        WorldSchematic schematic = schematicWorld();

        if (player == null || level == null || mc.gameMode == null || schematic == null || ! on() || ! melting(player)
                || ! DigGuard.easyPlaceOn())
        {
            stopDig(mc);
            CELLS.clear();

            return;
        }

        boolean blockExpected = false;

        for (Iterator<Cell> it = CELLS.iterator(); it.hasNext();)
        {
            Cell cell = it.next();
            Stage stage = stage(cell, level, schematic);

            if (stage != cell.stage)
            {
                cell.stage = stage;
                cell.ticks = 0;
            }

            boolean late = switch (stage)
            {
                case DONE -> true;
                case ICE -> cell != digging && ++cell.ticks > ICE_IDLE;
                case THAW -> ++cell.ticks > WATER_WAIT;
                case BLOCK -> ++cell.ticks > BLOCK_WAIT;
            };

            if (late)
            {
                if (stage == Stage.THAW || cell.returned >= RETURN_LIMIT)
                {
                    dry(cell.pos);
                }

                if (cell == digging)
                {
                    stopDig(mc);
                }

                it.remove();
                continue;
            }

            blockExpected |= stage == Stage.BLOCK || (stage == Stage.THAW && ! waterOnly(schematic.getBlockState(cell.pos)));
        }

        if (digging != null)
        {
            dig(mc, player, level);

            return;
        }

        if (paused(mc, player) || Pacing.tooSoon())
        {
            return;
        }

        if (blockExpected)
        {
            // Клавишу держат — воду закроет сам обработчик Easy Place, он идёт каждый тик
            if (! AutoPlaceState.handlerRunning() && ready(mc, player, level) != null)
            {
                finish(mc);
            }

            return;
        }

        boolean working = AutoPlaceState.isAutomated(LayerListConfigs.EP_AUTOMATION_WINDOW.getIntegerValue());

        for (Cell cell : CELLS)
        {
            if (cell.stage == Stage.ICE && (working || cell.ticks < FRESH) && startDig(mc, player, level, cell))
            {
                return;
            }
        }
    }

    /** Лёд от удара игрока становится водой: выживание. В творческом режиме от сломанного льда не остаётся ничего. */
    private static boolean melting(LocalPlayer player)
    {
        return ! player.hasInfiniteMaterials() && ! player.isSpectator();
    }

    // --- Что просит схема ---

    /** Схема ждёт в клетке источник воды: сама вода, блок в воде, водоросль, столб пузырей. */
    private static boolean wet(BlockState state)
    {
        return state.getFluidState().isSourceOfType(Fluids.WATER);
    }

    /** Вода, которую держат стенки вокруг, а не сам блок: чистая вода, столб пузырей, ламинария, морская трава. */
    private static boolean open(BlockState wanted)
    {
        return wet(wanted) && ! wanted.hasProperty(BlockStateProperties.WATERLOGGED);
    }

    /** Кроме воды в клетке ничего не нужно: столб пузырей над песком душ и магмой вода поднимает сама. */
    private static boolean waterOnly(BlockState wanted)
    {
        return wanted.getBlock() instanceof LiquidBlock || wanted.is(Blocks.BUBBLE_COLUMN);
    }

    /** Источника в клетке нет, и её ничто не занимает: воздух, трава, текущая вода. */
    private static boolean empty(ClientLevel level, BlockPos pos)
    {
        BlockState world = level.getBlockState(pos);

        return ! wet(world) && world.canBeReplaced();
    }

    /** Чистая вода или водоросль, а в клетке ещё сухо, и вода здесь не испарится. */
    private static boolean thirsty(ClientLevel level, WorldSchematic schematic, BlockPos pos)
    {
        return open(schematic.getBlockState(pos)) && empty(level, pos) && ! evaporates(level, pos);
    }

    /** Над этим блоком сломанный лёд становится водой. */
    private static boolean meltsOn(BlockState below)
    {
        return below.is(BlockTags.ICE_MELTS_WHEN_DESTROYED_ABOVE) || below.liquid();
    }

    private static boolean melts(ClientLevel level, BlockPos pos)
    {
        return meltsOn(level.getBlockState(pos.below()));
    }

    /** Блок примет воду в себя, и она здесь не испарится. */
    static boolean takesWater(net.minecraft.world.level.Level level, BlockPos pos, BlockState world)
    {
        return ! evaporates(level, pos) && world.getBlock() instanceof net.minecraft.world.level.block.LiquidBlockContainer block
                && block.canPlaceLiquid(Minecraft.getInstance().player, level, pos, world, net.minecraft.world.level.material.Fluids.WATER.getSource());
    }

    private static boolean evaporates(net.minecraft.world.level.Level level, BlockPos pos)
    {
        return level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos);
    }

    /**
     * Вода никуда не утечёт из-за недостроенного: каждый сосед сбоку и снизу, который по схеме воду держит, уже стоит.
     * Где схема и сама оставила проём (воздух, вода, то, что вода смывает), ждать нечего.
     */
    private static boolean contained(ClientLevel level, WorldSchematic schematic, BlockPos pos)
    {
        for (Direction side : Direction.values())
        {
            if (side == Direction.UP)
            {
                continue;
            }

            BlockPos next = pos.relative(side);
            BlockState wall = schematic.getBlockState(next);

            if (! wall.isAir() && ! wet(wall) && ! wall.canBeReplaced(Fluids.WATER)
                    && level.getBlockState(next).canBeReplaced())
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Блок этой клетки закрыл бы дорогу льду над ней: над ним лёд не тает, а клетка сверху ещё ждёт воду. Сначала вода
     * наверх, потом блок: иначе верх стеблей ламинарии и клетки над табличкой в воде остались бы сухими.
     */
    private static boolean capsColumn(ClientLevel level, WorldSchematic schematic, BlockPos pos)
    {
        BlockPos above = pos.above();
        BlockState wanted = schematic.getBlockState(pos);

        return ! waterOnly(wanted) && ! meltsOn(wanted) && wet(schematic.getBlockState(above)) && empty(level, above)
                && ! evaporates(level, pos);
    }

    // --- Выбор клетки ---

    /** Клетка, на которую навёлся бы сам Easy Place. */
    private static @Nullable BlockHitResult aimed(Minecraft mc, LocalPlayer player, ClientLevel level)
    {
        double range = EasyPlaceUtils.getValidBlockRange(mc);
        RayTraceUtils.RayTraceWrapper wrapper = Configs.Generic.EASY_PLACE_FIRST.getBooleanValue()
                ? RayTraceUtils.getGenericTrace(level, player, range, true,
                        Configs.InfoOverlays.INFO_OVERLAYS_TARGET_FLUIDS.getBooleanValue(), false)
                : RayTraceUtils.getFurthestSchematicWorldTraceBeforeVanilla(level, player, range);

        return wrapper != null && wrapper.getHitType() == RayTraceUtils.RayTraceWrapper.HitType.SCHEMATIC_BLOCK
                ? wrapper.getBlockHitResult()
                : null;
    }

    /**
     * Первая на луче клетка чистой воды или водорослей, куда лёд можно поставить сейчас. Прицел Litematica воду не
     * видит вовсе: у неё нет контура. Клетки без дна (верх глубокого бассейна) луч проходит насквозь, к тем, что ниже, —
     * бассейн заполняется снизу вверх. Дальше блока, который ставит сам Easy Place, не ищем.
     */
    private static @Nullable BlockHitResult openWater(Minecraft mc, LocalPlayer player, ClientLevel level,
            WorldSchematic schematic, @Nullable BlockHitResult aimed)
    {
        Vec3 eyes = player.getEyePosition(1.0F);
        Vec3 end = eyes.add(player.getViewVector(1.0F).scale(EasyPlaceUtils.getValidBlockRange(mc)));
        double limit = AirTarget.solidLimit(level, player, eyes, end);
        String reason = null;
        BlockHitResult waiting = null;

        // Наведена водоросль в сухой клетке: сам Easy Place её не поставит, и воду ищем дальше — под ней и до блока за ней
        boolean through = aimed != null && thirsty(level, schematic, aimed.getBlockPos());

        if (aimed != null && ! through)
        {
            limit = Math.min(limit, aimed.getLocation().distanceToSqr(eyes));
        }

        for (BlockPos pos : AirTarget.walk(eyes, end))
        {
            BlockHitResult cube = Shapes.block().clip(eyes, end, pos);

            if (cube == null)
            {
                continue;
            }

            if (cube.getLocation().distanceToSqr(eyes) > limit)
            {
                break;
            }

            BlockState wanted = schematic.getBlockState(pos);

            if (! inLayer(pos) || AirTarget.hidden(level, schematic, pos))
            {
                continue;
            }

            if (! thirsty(level, schematic, pos))
            {
                if (through && ! open(wanted) && level.getBlockState(pos).canBeReplaced()
                        && AirTarget.aimable(wanted, schematic, pos, eyes, end))
                {
                    break;
                }

                continue;
            }

            if (tracked(pos) != null)
            {
                waiting = waiting == null ? cube : waiting;
                continue;
            }

            String obstacle = obstacle(player, level, schematic, pos);

            if (obstacle == null)
            {
                return cube;
            }

            reason = reason == null ? obstacle : reason;
        }

        // Работы для самого Easy Place на луче нет — говорим, чего ждёт вода
        if (waiting == null && aimed == null && reason != null)
        {
            Notice.hold(reason);
        }

        return waiting;
    }

    /** Почему уже стоящий лёд сейчас не ломаем; {@code null} — можно: вода получится и никуда не утечёт. */
    private static @Nullable String standing(ClientLevel level, WorldSchematic schematic, BlockPos pos)
    {
        if (isDry(pos))
        {
            // Сервер лёд не отдаёт (защита территории): бить его снова и снова нельзя
            return NO_WATER;
        }

        if (! melts(level, pos))
        {
            return NO_FLOOR;
        }

        return open(schematic.getBlockState(pos)) && ! contained(level, schematic, pos) ? NO_WALLS : null;
    }

    /** Почему лёд сейчас не поставить; {@code null} — можно. */
    private static @Nullable String obstacle(LocalPlayer player, ClientLevel level, WorldSchematic schematic, BlockPos pos)
    {
        if (! Hands.has(player, ICE))
        {
            return NO_ICE;
        }

        if (! melts(level, pos))
        {
            return NO_FLOOR;
        }

        if (open(schematic.getBlockState(pos)) && ! contained(level, schematic, pos))
        {
            return NO_WALLS;
        }

        if (isDry(pos) || AutoPlaceState.refused(pos))
        {
            return NO_WATER;
        }

        BlockState world = level.getBlockState(pos);

        // Снег толще одного слоя блок собой не заменяет: лёд ушёл бы в соседнюю клетку
        if (world.is(Blocks.SNOW) && world.getValue(BlockStateProperties.LAYERS) > 1)
        {
            return OCCUPIED;
        }

        return level.isUnobstructed(Blocks.ICE.defaultBlockState(), pos, CollisionContext.placementContext(player))
                ? null
                : OCCUPIED;
    }

    /** Клетка блока, который по схеме стоит в воде (плита, ступень, забор, листва…). */
    private static Verdict soaked(Minecraft mc, LocalPlayer player, ClientLevel level, WorldSchematic schematic, BlockPos pos)
    {
        BlockState wanted = schematic.getBlockState(pos);

        if (! wet(wanted) || open(wanted) || ! empty(level, pos) || evaporates(level, pos))
        {
            return Verdict.PASS;
        }

        if (tracked(pos) != null)
        {
            return Verdict.WAIT;
        }

        // Сам блок сейчас не поставить (нет предмета или опоры): открытый источник остался бы лужей
        if (! placeable(player, level, schematic, pos, wanted))
        {
            return Verdict.PASS;
        }

        String obstacle = near(mc, player, pos) ? obstacle(player, level, schematic, pos) : null;

        if (obstacle == null)
        {
            return near(mc, player, pos) ? Verdict.ICE : Verdict.PASS;
        }

        // Есть ведро — прежний порядок: сухой блок, потом вода. Без ведра сухой блок так и остался бы не как в схеме
        if (Hands.has(player, BUCKET) || ! LayerListConfigs.EP_SKIP_WRONG.getBooleanValue())
        {
            return Verdict.PASS;
        }

        EpDebug.say("лёд " + EpDebug.at(pos) + ": клетка ждёт — " + obstacle);
        Notice.hold(obstacle);

        return Verdict.WAIT;
    }

    private static boolean placeable(LocalPlayer player, ClientLevel level, WorldSchematic schematic, BlockPos pos,
            BlockState wanted)
    {
        try
        {
            ItemStack required = MaterialCache.getInstance().getRequiredBuildItemForState(wanted, schematic, pos);

            return ! required.isEmpty() && Hands.has(player, stack -> ItemStack.isSameItem(stack, required))
                    && wanted.canSurvive(level, pos);
        }
        catch (RuntimeException | LinkageError e)
        {
            return false;
        }
    }

    /** Лёд, который по схеме должен стать водой: «Шёлковое касание» здесь оставило бы клетку сухой. */
    static boolean thaws(BlockPos pos)
    {
        ClientLevel level = Minecraft.getInstance().level;
        WorldSchematic schematic = schematicWorld();

        return on() && level != null && schematic != null && level.getBlockState(pos).is(Blocks.ICE)
                && wet(schematic.getBlockState(pos));
    }

    /** Этот предмет воду из льда не выпустит. */
    static boolean keepsIce(ItemStack stack)
    {
        return EnchantmentHelper.hasTag(stack, EnchantmentTags.PREVENTS_ICE_MELTING);
    }

    // --- Лёд ставим ---

    private static boolean place(Minecraft mc, LocalPlayer player, ClientLevel level, BlockHitResult cell)
    {
        BlockPos pos = cell.getBlockPos().immutable();

        if (Pacing.tooSoon() || InventorySync.placeTooSoon()
                || AutoPlaceState.isConfirmationPending(pos, level.getBlockState(pos),
                        LayerListConfigs.EP_CONFIRM_WINDOW.getIntegerValue()))
        {
            return true;
        }

        InteractionHand hand = Hands.with(player, ICE);

        if (hand == null)
        {
            // Лёд в рюкзаке, а ответ сервера на прошлую установку ещё в пути — обмен в руку подождёт (InventorySync)
            return true;
        }

        InteractionResult result;
        clicking = pos;

        try
        {
            result = mc.gameMode.useItemOn(player, hand, new BlockHitResult(cell.getLocation(), cell.getDirection(), pos, false));
        }
        finally
        {
            clicking = null;
        }

        EpDebug.say("лёд " + EpDebug.at(pos) + ": ставлю → " + result);

        if (level.getBlockState(pos).is(Blocks.ICE))
        {
            track(pos);

            if (Configs.Generic.EASY_PLACE_SWING_HAND.getBooleanValue())
            {
                player.swing(hand, SwingAnimation.DEFAULT, true);
            }
        }

        return true;
    }

    private static void track(BlockPos pos)
    {
        if (tracked(pos) != null)
        {
            return;
        }

        if (CELLS.size() >= LIMIT)
        {
            CELLS.removeIf(cell -> cell != digging && cell.stage == Stage.ICE && cell.ticks > FRESH);
        }

        if (CELLS.size() < LIMIT)
        {
            CELLS.addLast(new Cell(pos.immutable()));
        }
    }

    private static @Nullable Cell tracked(BlockPos pos)
    {
        for (Cell cell : CELLS)
        {
            if (cell.pos.equals(pos))
            {
                return cell;
            }
        }

        return null;
    }

    // --- Лёд ломаем ---

    private static Stage stage(Cell cell, ClientLevel level, WorldSchematic schematic)
    {
        BlockState wanted = schematic.getBlockState(cell.pos);
        BlockState world = level.getBlockState(cell.pos);

        if (! wet(wanted))
        {
            return Stage.DONE;
        }

        if (world.is(Blocks.ICE))
        {
            // Сервер вернул лёд: удар он не засчитал, ломаем ещё раз
            if (cell.broken)
            {
                cell.broken = false;
                ++cell.returned;
            }

            return cell.returned < RETURN_LIMIT ? Stage.ICE : Stage.DONE;
        }

        if (wet(world))
        {
            // Блок, под которым остановился бы столб воды, подождёт воду сверху — его поставит обычный Easy Place
            return waterOnly(wanted) || world.is(wanted.getBlock()) || capsColumn(level, schematic, cell.pos)
                    ? Stage.DONE
                    : Stage.BLOCK;
        }

        // Лёд не ломали — значит, он не встал (сервер отказал) или клетку занял кто-то другой
        return cell.broken ? Stage.THAW : Stage.DONE;
    }

    private static boolean startDig(Minecraft mc, LocalPlayer player, ClientLevel level, Cell cell)
    {
        BlockState ice = level.getBlockState(cell.pos);
        BlockHitResult hit = seen(mc, player, level, cell.pos);

        if (OwnDig.holding() || hit == null || ! melts(level, cell.pos)
                || AutoPlaceState.isConfirmationPending(cell.pos, ice, LayerListConfigs.EP_CONFIRM_WINDOW.getIntegerValue()))
        {
            return false;
        }

        if (! takeTool(mc, player, ice, cell.pos))
        {
            if (fastest(player.getInventory(), ice, Inventory.getSelectionSize()) < 0)
            {
                Notice.hold(SILK_ONLY);
            }

            return false;
        }

        digging = cell;
        digTicks = 0;

        if (! OwnDig.start(mc, cell.pos, hit.getDirection()))
        {
            digging = null;

            return false;
        }

        EpDebug.say("лёд " + EpDebug.at(cell.pos) + ": ломаю, в руке " + player.getMainHandItem().getItem());
        checkBroken(level);

        return true;
    }

    private static void dig(Minecraft mc, LocalPlayer player, ClientLevel level)
    {
        BlockState ice = level.getBlockState(digging.pos);

        // Лёд пропал сам: растаял или его сломал кто-то другой
        if (! ice.is(Blocks.ICE))
        {
            checkBroken(level);

            return;
        }

        if (++digTicks > digLimit(ice, player, level))
        {
            // Утомление, лаг: рукой такой лёд не сломать
            ++digging.returned;
            stopDig(mc);

            return;
        }

        if (paused(mc, player) || seen(mc, player, level, digging.pos) == null
                || (! safe(player.getMainHandItem()) && ! takeTool(mc, player, ice, digging.pos)))
        {
            stopDig(mc);

            return;
        }

        OwnDig.step(mc);
        checkBroken(level);
    }

    /** Сколько ждать этот удар: по скорости игрока сейчас, с запасом. */
    private static int digLimit(BlockState ice, LocalPlayer player, ClientLevel level)
    {
        float perTick = ice.getDestroyProgress(player, level, digging.pos);

        return perTick <= 0.0F ? DIG_LIMIT : Math.clamp((int) (1.5F / perTick) + 20, DIG_LIMIT, DIG_LIMIT_SLOW);
    }

    /** Лёд у клиента пропал — удар закончен; дальше ждём воду от сервера. */
    private static void checkBroken(ClientLevel level)
    {
        if (digging != null && ! level.getBlockState(digging.pos).is(Blocks.ICE))
        {
            digging.broken = true;
            digging = null;
            OwnDig.clear();
        }
    }

    private static void stopDig(Minecraft mc)
    {
        if (digging != null)
        {
            digging = null;
            OwnDig.stop(mc);
        }
    }

    /** Игрок занят своим: открыл экран, бьёт сам, ест или натягивает лук. */
    private static boolean paused(Minecraft mc, LocalPlayer player)
    {
        return mc.gui.screen() != null || mc.options.keyAttack.isDown() || player.isUsingItem();
    }

    /** Этим предметом лёд станет водой, а сам предмет не сломается. */
    private static boolean safe(ItemStack stack)
    {
        return ! keepsIce(stack) && ! stack.nextDamageWillBreak();
    }

    /**
     * Самый быстрый предмет без «Шёлкового касания» — в руку. Ищем в хотбаре, а с «Брать инструмент для копания» — и в
     * рюкзаке; из рюкзака взять не вышло (все ячейки обмена заняты) — лучшим из хотбара. Быстрее руки ничего нет —
     * ломаем тем, что в ней (рукой это 0,75 с).
     */
    private static boolean takeTool(Minecraft mc, LocalPlayer player, BlockState ice, BlockPos pos)
    {
        Inventory inventory = player.getInventory();
        int hotbar = Inventory.getSelectionSize();

        if (LayerListConfigs.EP_AUTO_TOOL.getBooleanValue())
        {
            int best = fastest(inventory, ice, inventory.getNonEquipmentItems().size());

            if (best >= hotbar && InventorySync.swapTooSoon())
            {
                // Ответ сервера на прошлый обмен в пути — подождём его, а не начнём бить чем попало
                return false;
            }

            if (best >= hotbar && ToolPick.takeInHand(mc, inventory, best, pos))
            {
                return safe(player.getMainHandItem());
            }
        }

        int best = fastest(inventory, ice, hotbar);

        return best >= 0 && (best == inventory.getSelectedSlot() || ToolPick.takeInHand(mc, inventory, best, pos))
                && safe(player.getMainHandItem());
    }

    /** Ячейка самого быстрого годного предмета среди первых {@code slots}; -1 — годного нет. При равенстве — то, что в руке. */
    private static int fastest(Inventory inventory, BlockState ice, int slots)
    {
        ItemStack held = inventory.getSelectedItem();
        int best = safe(held) ? inventory.getSelectedSlot() : -1;
        float toBeat = best < 0 ? 0.0F : ToolPick.speed(held, ice) + LEAD;

        for (int slot = 0; slot < slots; ++slot)
        {
            ItemStack stack = inventory.getItem(slot);

            if (safe(stack) && ToolPick.speed(stack, ice) > toBeat)
            {
                best = slot;
                toBeat = ToolPick.speed(stack, ice) + LEAD;
            }
        }

        return best;
    }

    private static void dry(BlockPos pos)
    {
        EpDebug.say("лёд " + EpDebug.at(pos) + ": сломан, а воды нет — здесь лёд больше не трачу");

        if (DRY.size() >= DRY_CAP)
        {
            DRY.clear();
        }

        DRY.put(pos.immutable(), Util.getMillis());
        Notice.hold(NO_WATER);
    }

    private static boolean isDry(BlockPos pos)
    {
        Long since = DRY.get(pos);

        if (since != null && Util.getMillis() - since > DRY_MS)
        {
            DRY.remove(pos);

            return false;
        }

        return since != null;
    }

    // --- Блок в готовую воду ---

    /** Клетка с налитой водой, которой пора ставить её блок. */
    private static @Nullable BlockHitResult ready(Minecraft mc, LocalPlayer player, ClientLevel level)
    {
        for (Cell cell : CELLS)
        {
            // Стадию клетки считает тик; между тиками мир уже мог измениться
            BlockHitResult hit = cell.stage == Stage.BLOCK && wet(level.getBlockState(cell.pos))
                    ? seen(mc, player, level, cell.pos)
                    : null;

            if (hit != null)
            {
                return hit;
            }
        }

        return null;
    }

    /** Клавишу отпустили раньше, чем пришла вода: зовём обработчик Easy Place сами, один раз за паузу темпа. */
    private static void finish(Minecraft mc)
    {
        if (InventorySync.placeTooSoon() || InventorySync.swapTooSoon())
        {
            return;
        }

        finishing = true;

        try
        {
            if (Configs.Generic.EASY_PLACE_POST_REWRITE.getBooleanValue())
            {
                EasyPlaceUtils.handleEasyPlaceWithMessage();
            }
            else
            {
                WorldUtils.handleEasyPlace(mc);
            }
        }
        catch (RuntimeException | LinkageError e)
        {
            // Обработчик Litematica сломался — вода остаётся, блок поставит следующий проход игрока
        }
        finally
        {
            finishing = false;
        }
    }

    // --- Геометрия ---

    /** Вход взгляда из глаз в середину клетки: точка и грань клика. */
    private static @Nullable BlockHitResult cube(LocalPlayer player, BlockPos pos)
    {
        return Shapes.block().clip(player.getEyePosition(1.0F), Vec3.atCenterOf(pos), pos);
    }

    /** В той же досягаемости, что у Easy Place. */
    private static boolean near(Minecraft mc, LocalPlayer player, BlockPos pos)
    {
        double range = EasyPlaceUtils.getValidBlockRange(mc);

        return new AABB(pos).distanceToSqr(player.getEyePosition(1.0F)) < range * range;
    }

    /** Где клетка видна из глаз и в досягаемости Easy Place ({@link AirTarget#seen}). */
    private static @Nullable BlockHitResult seen(Minecraft mc, LocalPlayer player, ClientLevel level, BlockPos pos)
    {
        return AirTarget.seen(level, player, pos, EasyPlaceUtils.getValidBlockRange(mc));
    }

    private static boolean inLayer(BlockPos pos)
    {
        LayerRange range = DataManager.getRenderLayerRange();

        return range.isPositionWithinRange(pos) && com.aell.layerlist.compat.ZoneClip.shown(pos);
    }

    private static @Nullable WorldSchematic schematicWorld()
    {
        try
        {
            return SchematicWorldHandler.getSchematicWorld();
        }
        catch (RuntimeException | LinkageError e)
        {
            return null;
        }
    }
}
