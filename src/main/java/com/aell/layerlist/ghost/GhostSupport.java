package com.aell.layerlist.ghost;

import com.aell.layerlist.config.LayerListConfigs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.util.LayerMode;
import fi.dy.masa.malilib.util.position.IntBoundingBox;
import fi.dy.masa.malilib.util.position.LayerRange;
import it.unimi.dsi.fastutil.longs.Long2ObjectArrayMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.BigDripleafStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

/**
 * Голограммы и опора.
 *
 * <ul>
 *   <li><b>«Скрывать блоки без опоры»</b> ({@code ghostHideUnsupported}): клетка, где блок схемы ещё не стоит и
 *       держаться ему в мире не на чем — подвесная табличка без потолка, светящиеся ягоды и бледный мох без
 *       блока сверху, лиана в воздухе, — голограммой не рисуется. Решает ванильный {@code canSurvive} блока по
 *       миру игрока. Цепочка одного рода (лиана под лианой, верх двери над низом) держится, если держится
 *       её начало: остальные звенья ставятся следом за ним.</li>
 *   <li><b>«Опора с соседнего слоя»</b> ({@code ghostSupportFromLayers}): если блоку видимого слоя не на чем
 *       держаться, а опора — блок схемы на соседнем слое (табличка на слое N, потолок над ней на N+1), эта
 *       клетка показывается и ставится Easy Place, хотя лежит вне слоя: для прицела Litematica она считается
 *       «внутри слоя» ({@code MixinLayerRange}), голограмму дорисовывает сборка чанка.</li>
 *   <li><b>Рамка опоры</b> (запрос 09.10.2026): пока «без опоры» прячет блок, клетка его опоры из схемы, которую
 *       можно поставить прямо сейчас, обводится рамкой — видно, что строить первым (потолок над табличкой, пол
 *       под сталагмитом). Считается вокруг игрока, рисуется в {@link #renderFrames}.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class GhostSupport
{
    private static final int RECOMPUTE_GAP_TICKS = 10;
    private static final int PERIODIC_TICKS = 40;
    /** На сколько клеток за коробкой подобласти блок мира ещё может держать блок схемы. */
    private static final int AREA_MARGIN = 2;
    /** Слой меньше этого пересчитывается и сам по себе раз в пару секунд (сдвиг схемы, зона Zone Focus). */
    private static final long PERIODIC_SCAN_LIMIT = 300_000L;
    /**
     * Сколько тик поиска опор может занять поток рендера, нс (28.12.2026). Тик идёт в кадре: раньше диапазон слоёв большой схемы
     * перебирался целиком за один тик после каждого поставленного блока, и игра с мышью вставала. Проверяется между чанками.
     */
    private static final long TICK_NANOS = 1_500_000L;
    /** Большой диапазон целиком перепроверяется сам раз в столько тиков: сдвиг схемы, чужие правки. Идёт по чуть-чуть. */
    private static final int FULL_TICKS = 1200;
    private static final int MAX_CHAIN = 64;
    /** Сколько {@code canSurvive} можно потратить на одну клетку; не хватило — клетку показываем. */
    private static final int CHECK_BUDGET = 256;

    /** Опоры вне слоя: все клетки и по колоннам чанков; после публикации не меняются. */
    private record Snapshot(LongOpenHashSet cells, Long2ObjectOpenHashMap<long[]> byChunk)
    {
        static final Snapshot EMPTY = new Snapshot(new LongOpenHashSet(), new Long2ObjectOpenHashMap<>());
    }

    private static volatile Snapshot snapshot = Snapshot.EMPTY;

    /** Рамки опор: клетки, которые держат спрятанные «без опоры» блоки и ставятся сейчас. */
    private static volatile LongOpenHashSet frames = new LongOpenHashSet();
    private static volatile boolean framesDirty = true;
    private static long lastFrames = Long.MIN_VALUE / 2;
    /** Рамки ищутся вокруг игрока: по горизонтали и по высоте, блоков. */
    private static final int FRAME_RADIUS = 24;
    private static final int FRAME_HEIGHT = 16;
    private static final int FRAME_COLOR = 0xFFFFC23D;
    /** Для самопроверки: убрано голограмм «без опоры» и дорисовано опор с последнего {@link #takeStats()}. */
    private static final java.util.concurrent.atomic.AtomicInteger CULLED = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger DRAWN = new java.util.concurrent.atomic.AtomicInteger();
    private static final ThreadLocal<Boolean> BYPASS = ThreadLocal.withInitial(() -> false);
    private static long tick;
    private static long lastCompute = Long.MIN_VALUE / 2;
    private static long lastScanned;
    private static String lastSignature = "";
    /** Сменились слой, размещения или настройка: пересчитать без увеличенной паузы большого слоя. */
    private static boolean urgent;
    /** Коробки подобластей на прошлом пересчёте (с запасом): блоки мира вне их на опоры не влияют. */
    private static List<IntBoundingBox> areas = List.of();
    /** Опоры, найденные от блоков каждого чанка: меняется чанк — перебирается только он. */
    private static final Long2ObjectOpenHashMap<LongOpenHashSet> FOUND = new Long2ObjectOpenHashMap<>();
    /** Чанки, которые надо перебрать: ближние к игроку раньше. */
    private static final it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet PENDING = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet();
    /** Чанки, где схема ещё не загружена Litematica: заглядываем, пока не появится. */
    private static final LongOpenHashSet WAITING = new LongOpenHashSet();
    private static boolean changed;
    private static long lastPublish = Long.MIN_VALUE / 2;
    private static long lastFull = Long.MIN_VALUE / 2;
    private static @org.jetbrains.annotations.Nullable Object lastWorld;

    private GhostSupport() {}

    public static boolean hideUnsupported()
    {
        return LayerListConfigs.GHOST_HIDE_UNSUPPORTED.getBooleanValue();
    }

    public static boolean supportFromLayers()
    {
        return LayerListConfigs.GHOST_SUPPORT_FROM_LAYERS.getBooleanValue();
    }

    // ===== Устоит ли блок =====

    private static final ThreadLocal<BlockGetter> VIEW = new ThreadLocal<>();
    private static final Integer NEUTRAL_LIGHT = 10;
    /**
     * Работа голограмм — видимый слой Litematica (с опорами соседнего слоя, когда они включены и найдены): звено цепочки
     * одного рода за слоем блок не держит, пока его не построят, — как и в списке панели.
     */
    private static final Reach LAYER = (near, side) -> DataManager.getRenderLayerRange().isPositionWithinRange(near);

    /**
     * Мир игрока для {@code canSurvive} из рабочего потока сборки чанка. Там есть только срез чанков
     * ({@link BlockGetter}), а {@code canSurvive} просит {@link LevelReader}; блокам для ответа почти всегда
     * хватает блоков вокруг. Чего срез не знает (свет, биом), то бросает исключение, — такой блок считаем
     * держащимся и показываем: лучше лишняя голограмма, чем пропавшая.
     */
    private static final LevelReader READER = (LevelReader) Proxy.newProxyInstance(LevelReader.class.getClassLoader(),
            new Class<?>[]{LevelReader.class}, (proxy, method, args) ->
            {
                BlockGetter view = VIEW.get();
                int arity = args == null ? 0 : args.length;

                switch (method.getName())
                {
                    case "getBlockState" -> { if (arity == 1) return view.getBlockState((BlockPos) args[0]); }
                    case "getFluidState" -> { if (arity == 1) return view.getFluidState((BlockPos) args[0]); }
                    case "getBlockEntity" -> { if (arity == 1) return view.getBlockEntity((BlockPos) args[0]); }
                    case "getHeight" -> { if (arity == 0) return view.getHeight(); }
                    case "getMinY" -> { if (arity == 0) return view.getMinY(); }
                    // Света срез не знает. Раньше эти вызовы бросали исключение, и блок считался держащимся целиком —
                    // пшеница «держалась» без грядки, стоило рядом оказаться любому блоку схемы. Отвечаем нейтрально:
                    // 10 — посевам хватает (нужно 8), грибам не мешает (нужно меньше 13), небо видно; решает опора
                    case "getRawBrightness", "getBrightness", "getMaxLocalRawBrightness" -> { return NEUTRAL_LIGHT; }
                    case "canSeeSky" -> { return true; }
                    case "isClientSide" -> { return true; }
                    case "hashCode" -> { return System.identityHashCode(proxy); }
                    case "equals" -> { return proxy == args[0]; }
                    case "toString" -> { return "layerlist support view"; }
                    default -> { }
                }

                if (method.isDefault())
                {
                    return InvocationHandler.invokeDefault(proxy, method, args);
                }

                throw new UnsupportedOperationException(method.getName());
            });

    private static boolean canSurvive(BlockState state, BlockGetter world, BlockPos pos)
    {
        if (world instanceof LevelReader level)
        {
            try
            {
                return state.canSurvive(level, pos);
            }
            catch (RuntimeException | LinkageError e)
            {
                return true;
            }
        }

        BlockGetter previous = VIEW.get();
        VIEW.set(world);

        try
        {
            return state.canSurvive(READER, pos);
        }
        catch (RuntimeException | LinkageError e)
        {
            return true;
        }
        finally
        {
            VIEW.set(previous);
        }
    }

    /**
     * Устоит ли блок в мире {@code world} — для опор в списке материалов ({@code LayerSupports}). У подвесной
     * таблички на стене {@code canSurvive} пуст — её опору ваниль проверяет только при установке, — поэтому для
     * неё спрашиваем {@code canPlace}.
     */
    public static boolean survives(BlockState state, BlockGetter world, BlockPos pos)
    {
        if (! (state.getBlock() instanceof net.minecraft.world.level.block.WallHangingSignBlock wall))
        {
            return canSurvive(state, world, pos);
        }

        if (world instanceof LevelReader level)
        {
            try
            {
                return wall.canPlace(state, level, pos);
            }
            catch (RuntimeException | LinkageError e)
            {
                return true;
            }
        }

        BlockGetter previous = VIEW.get();
        VIEW.set(world);

        try
        {
            return wall.canPlace(state, READER, pos);
        }
        catch (RuntimeException | LinkageError e)
        {
            return true;
        }
        finally
        {
            VIEW.set(previous);
        }
    }

    /**
     * Блок ставится сам: держится в мире {@code world} как есть ({@link #survives}) и не упадёт. Так проверяется опора с
     * соседнего слоя (правило владельца 24.11.2026): цепь, под которой на слое висит фонарь, ставится хоть в воздухе —
     * она опора; подвесная табличка над табличкой слоя сама требует опоры — её с этого слоя не поставить, она не опора.
     */
    public static boolean standsAlone(BlockState state, BlockGetter world, BlockPos pos)
    {
        return survives(state, world, pos) && ! falls(state, world, pos);
    }

    /** Сыпучий блок (песок, гравий, бетонная смесь, наковальня, подозрительный песок), под которым пусто: упадёт. */
    public static boolean falls(BlockState state, BlockGetter world, BlockPos pos)
    {
        Block block = state.getBlock();
        return (block instanceof FallingBlock || block instanceof BrushableBlock)
                && FallingBlock.isFree(world.getBlockState(pos.below()));
    }

    /** Мир с одной подставленной клеткой — «как будто опору уже поставили (или убрали)». */
    public static BlockGetter with(BlockGetter world, BlockPos at, BlockState state)
    {
        return new Overlay(world).put(at, state);
    }

    /**
     * Голограмма в клетке не нужна: блок схемы ещё не стоит, клетка свободна, а держаться ему не на чем —
     * ни в мире, ни через цепочку того же рода из схемы. Вызывается из рабочего потока сборки чанка.
     */
    public static boolean unsupported(BlockState schematic, BlockState client, BlockPos pos, BlockGetter world,
            BlockGetter schematicWorld)
    {
        if (schematic.isAir() || client == schematic || ! free(client))
        {
            return false;
        }

        return ! supported(schematic, pos.immutable(), world, schematicWorld, LAYER, null, MAX_CHAIN, new int[]{CHECK_BUDGET});
    }

    private static boolean free(BlockState state)
    {
        return state.isAir() || state.canBeReplaced();
    }

    // ===== Когда блок можно поставить =====

    /**
     * Когда блок схемы можно поставить (правило владельца 19.11.2026 — одно на голограммы и список HUD):
     * <ul>
     *   <li>{@link #NOW} — сейчас: держится в мире как есть (или клетка уже занята — тогда это не «не поставлено»);</li>
     *   <li>{@link #LATER} — после опоры: в мире держаться не на чем, но опора — блок схемы, которого ещё нет и который
     *       строится в этой же работе (сам ставится сейчас или тоже после своей опоры — цепочкой до корня, стоящего в
     *       мире). Опора с соседнего слоя — только та, что ставится сама ({@link #standsAlone}): дальше от слоя
     *       цепочка не идёт. Голограмма такого блока скрыта, пока опоры нет, а в списке HUD он и опора учитываются;</li>
     *   <li>{@link #NEVER} — никак, пока мир не изменится: ни в мире, ни среди строящихся блоков схемы опоры нет.
     *       Скрыт полностью — и голограммой, и из списка HUD.</li>
     * </ul>
     */
    public enum Stand
    {
        NOW,
        LATER,
        NEVER
    }

    /**
     * Какие клетки схемы строятся «в этой работе»: {@code near} — сосед проверяемой клетки со стороны {@code side}.
     * У списка HUD это клетки его счёта (слой, зона) и — при «Опоре с соседнего слоя» — клетка вплотную к слою по его
     * оси ({@link #layerReach}).
     */
    @FunctionalInterface
    public interface Reach
    {
        boolean allows(BlockPos near, Direction side);

        /**
         * Разрешённая клетка лежит вне слоя — это опора с соседнего слоя. Опорой (и звеном цепочки) она считается,
         * только если ставится сама ({@link #standsAlone}); её собственную опору дальше от слоя не ищем: с этого слоя
         * её не поставить (правило владельца 24.11.2026 — столбик подвесных табличек друг под другом).
         */
        default boolean outside(BlockPos near)
        {
            return false;
        }
    }

    /**
     * Работа списка HUD: слой {@code range} ({@code all} — счёт без слоёв) и область аддона {@code scope}; при «Опоре с
     * соседнего слоя» ({@code adjacentAxis} — ось слоёв, иначе {@code null}) — ещё клетка вплотную к слою по этой оси.
     * Вторая клетка от слоя и дальше в работу не входят никогда.
     */
    public static Reach layerReach(LayerRange range, boolean all, @Nullable Direction.Axis adjacentAxis,
            @Nullable java.util.function.Predicate<BlockPos> scope)
    {
        return new Reach()
        {
            @Override
            public boolean allows(BlockPos near, Direction side)
            {
                if (scope != null && ! scope.test(near))
                {
                    return false;
                }

                if (all || rawWithinRange(range, near.getX(), near.getY(), near.getZ()))
                {
                    return true;
                }

                // Вне слоя — только вплотную к нему: клетка, из которой сюда шагнули, сама лежит в слое
                return adjacentAxis != null && side.getAxis() == adjacentAxis
                        && rawWithinRange(range, near.getX() - side.getStepX(), near.getY() - side.getStepY(),
                                near.getZ() - side.getStepZ());
            }

            @Override
            public boolean outside(BlockPos near)
            {
                return ! all && ! rawWithinRange(range, near.getX(), near.getY(), near.getZ());
            }
        };
    }

    /** Глубина цепочки «опора опоры»: дальше не идём — блок считается непоставимым, пока корень не построят. */
    private static final int MAX_LATER = 16;
    /** Сколько шагов проверки ушло на вердикты с прошлого {@link #takeStandWork()} — счёт списка платит ими из бюджета тика. */
    private static long standWork;

    /** Только клиентский поток (как и {@link #stand}). */
    public static long takeStandWork()
    {
        long work = standWork;
        standWork = 0L;
        return work;
    }

    /**
     * Вердикт клетки (см. {@link Stand}). {@code world} — мир игрока, {@code schematicWorld} — блоки схемы
     * (мир схемы Litematica или {@code SchematicBlocks}), {@code reach} — что из схемы строится в этой работе.
     * Бюджет проверок общий на клетку ({@link #CHECK_BUDGET}); исчерпан — блок считается поставимым: лучше показать
     * лишнее, чем спрятать нужное. Только клиентский поток.
     */
    public static Stand stand(BlockState schematic, BlockState client, BlockPos pos, BlockGetter world,
            BlockGetter schematicWorld, Reach reach)
    {
        if (schematic.isAir() || client == schematic || ! free(client))
        {
            return Stand.NOW;
        }

        BlockPos at = pos.immutable();
        int[] budget = {CHECK_BUDGET};

        try
        {
            if (supported(schematic, at, world, schematicWorld, reach, null, MAX_CHAIN, budget))
            {
                return Stand.NOW;
            }

            return later(schematic, at, world, schematicWorld, reach, MAX_LATER, budget, new LongArrayList(),
                    new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap()) ? Stand.LATER : Stand.NEVER;
        }
        finally
        {
            standWork += CHECK_BUDGET - Math.max(budget[0], 0);
        }
    }

    /**
     * Встанет ли блок после опор из схемы: есть сосед-блок схемы, которого в мире ещё нет (клетка свободна или
     * доводится до него на месте), который строится в этой работе ({@code reach}), с которым блок держится и
     * который сам ставится — сейчас или так же, после своей опоры. {@code path} — клетки выше по цепочке: на них не
     * опираемся, иначе два блока держали бы друг друга. {@code known} — уже решённые опоры этого вердикта: одна и
     * та же клетка по разным путям не проверяется заново.
     */
    private static boolean later(BlockState state, BlockPos pos, BlockGetter world, BlockGetter schematic, Reach reach,
            int depth, int[] budget, LongArrayList path, it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap known)
    {
        if (budget[0] < 0)
        {
            return true;
        }

        if (depth <= 0)
        {
            return false;
        }

        path.add(pos.asLong());

        // Соседи, которым самим не встать: на них блок не рассчитывает и в общих наборах ниже
        int deadFrom = path.size();

        try
        {
            Overlay all = null;

            for (Direction side : Direction.values())
            {
                BlockPos near = pos.relative(side);
                BlockState support = buildCell(near, side, world, schematic, reach, path);

                if (support == null)
                {
                    continue;
                }

                if (supported(state, pos, new Overlay(world).put(near, support), schematic, reach, null, MAX_CHAIN, budget))
                {
                    if (buildable(support, near, world, schematic, reach, depth - 1, budget, path, known))
                    {
                        return true;
                    }

                    // Держит, но самой не встать — дальше её клетка считается занятой путём
                    path.add(near.asLong());
                    continue;
                }

                all = (all == null ? new Overlay(world) : all).put(near, support);
            }

            // Блоку нужны сразу несколько опор (стебель большого капельника: снизу и сверху)
            if (all != null && all.size() >= 2 && supported(state, pos, all, schematic, reach, null, MAX_CHAIN, budget))
            {
                // Из набора убираем соседей, без которых блок держится так же: встать обязана только нужная опора,
                // а не всякий блок схемы рядом
                for (long key : all.put.keySet().toLongArray())
                {
                    Overlay fewer = all.without(key);

                    if (fewer.size() > 0 && supported(state, pos, fewer, schematic, reach, null, MAX_CHAIN, budget))
                    {
                        all = fewer;
                    }
                }

                boolean each = true;

                for (Long2ObjectMap.Entry<BlockState> entry : all.put.long2ObjectEntrySet())
                {
                    if (! buildable(entry.getValue(), BlockPos.of(entry.getLongKey()), world, schematic, reach, depth - 1,
                            budget, path, known))
                    {
                        each = false;
                        path.add(entry.getLongKey());
                    }
                }

                if (each)
                {
                    return true;
                }
            }

            return around(state, pos, world, schematic, reach, budget, path);
        }
        finally
        {
            // Своя клетка и всё, что этот вызов пометил «не встанет»
            path.removeElements(deadFrom - 1, path.size());
        }
    }

    /**
     * Блок схемы в клетке {@code near}, который ещё предстоит построить в этой работе, или {@code null}: воздух в
     * схеме, уже стоит (мир его учёл), клетка занята чужим блоком (опору туда не поставить), вне работы или на пути.
     */
    private static @Nullable BlockState buildCell(BlockPos near, Direction side, BlockGetter world, BlockGetter schematic,
            Reach reach, LongArrayList path)
    {
        BlockState support = schematic.getBlockState(near);

        if (support.isAir() || path.contains(near.asLong()))
        {
            return null;
        }

        BlockState there = world.getBlockState(near);

        if (there == support || ! (free(there) || workable(there, support)) || (reach != null && ! reach.allows(near, side)))
        {
            return null;
        }

        // Опора с соседнего слоя — только та, что ставится сама: держится в мире как есть и не упадёт
        if (reach != null && reach.outside(near) && ! standsAlone(support, world, near))
        {
            return null;
        }

        return support;
    }

    /** Опору делают на месте из стоящего блока: грядку — мотыгой из земли, тропинку — лопатой. */
    private static boolean workable(BlockState there, BlockState support)
    {
        if (! (support.is(net.minecraft.world.level.block.Blocks.FARMLAND)
                || support.is(net.minecraft.world.level.block.Blocks.DIRT_PATH)) || there.is(support.getBlock()))
        {
            return false;
        }

        Block have = there.getBlock();
        return have == net.minecraft.world.level.block.Blocks.DIRT || have == net.minecraft.world.level.block.Blocks.GRASS_BLOCK
                || have == net.minecraft.world.level.block.Blocks.DIRT_PATH || have == net.minecraft.world.level.block.Blocks.FARMLAND
                || have == net.minecraft.world.level.block.Blocks.COARSE_DIRT || have == net.minecraft.world.level.block.Blocks.ROOTED_DIRT
                || have == net.minecraft.world.level.block.Blocks.PODZOL || have == net.minecraft.world.level.block.Blocks.MYCELIUM;
    }

    /**
     * Условие блока зависит не только от соседа, а от клеток дальше (сахарный тростник: песок под ним и вода рядом
     * с песком). Подставляем разом все блоки схемы в двух шагах, которые предстоит построить в этой работе: блок
     * держится — значит, встанет после них. Каждую из них на «встанет ли сама» здесь не проверяем: это вода и
     * обычные блоки, а лишняя строка в списке лучше пропавшей.
     */
    private static boolean around(BlockState state, BlockPos pos, BlockGetter world, BlockGetter schematic, Reach reach,
            int[] budget, LongArrayList path)
    {
        Overlay wide = null;
        BlockPos.MutableBlockPos far = new BlockPos.MutableBlockPos();

        for (Direction side : Direction.values())
        {
            BlockPos near = pos.relative(side);
            BlockState first = buildCell(near, side, world, schematic, reach, path);

            if (first != null)
            {
                wide = (wide == null ? new Overlay(world) : wide).put(near, first);
            }

            for (Direction next : Direction.values())
            {
                if (next == side.getOpposite())
                {
                    continue;
                }

                far.setWithOffset(near, next);
                BlockState second = buildCell(far, next, world, schematic, reach, path);

                if (second != null)
                {
                    wide = (wide == null ? new Overlay(world) : wide).put(far.immutable(), second);
                }
            }
        }

        // Одной клетки мало было выше — здесь смысл есть только у набора
        return wide != null && wide.size() >= 2 && supported(state, pos, wide, schematic, reach, null, 0, budget);
    }

    /** Опора сама ставится: держится в мире сейчас или встанет после своей опоры. */
    private static boolean buildable(BlockState state, BlockPos pos, BlockGetter world, BlockGetter schematic, Reach reach,
            int depth, int[] budget, LongArrayList path, it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap known)
    {
        long key = pos.asLong();

        if (known.containsKey(key))
        {
            return known.get(key);
        }

        boolean stands = supported(state, pos, world, schematic, reach, null, MAX_CHAIN, budget)
                || later(state, pos, world, schematic, reach, depth, budget, path, known);
        known.put(key, stands);
        return stands;
    }

    /**
     * Держится ли блок: в мире как есть — или на соседе того же рода из схемы (лиана на лиане выше,
     * верх двери на низе), который сам держится. {@code from} — звено, из которого пришли: на него не
     * опираемся, иначе два звена держали бы друг друга. {@code reach} — какие звенья из схемы годятся
     * ({@code null} — любые): у голограмм и рамок это видимый слой ({@link #LAYER}), у списка — его счёт.
     *
     * <p>«Держится» — {@link #survives}: у подвесной таблички на стене ванильный {@code canSurvive} пуст (опора
     * проверяется только при установке), для неё спрашивается {@code canPlace} — так же, как в списке опор.
     */
    private static boolean supported(BlockState state, BlockPos pos, BlockGetter world, BlockGetter schematic,
            @Nullable Reach reach, @Nullable BlockPos from, int depth, int[] budget)
    {
        if (--budget[0] < 0)
        {
            return true;
        }

        if (survives(state, world, pos))
        {
            return true;
        }

        if (depth <= 0)
        {
            return false;
        }

        Overlay all = null;

        for (Direction side : Direction.values())
        {
            BlockPos near = pos.relative(side);

            if (near.equals(from))
            {
                continue;
            }

            BlockState kin = schematic.getBlockState(near);

            if (kin.isAir() || ! sameKind(state, kin))
            {
                continue;
            }

            BlockState have = world.getBlockState(near);

            if (have == kin || ! free(have) || (reach != null && ! reach.allows(near, side)))
            {
                continue;
            }

            // Звено на соседнем слое годится, только если ставится само; его цепочку дальше от слоя не тянем
            boolean out = reach != null && reach.outside(near);

            if (out && ! standsAlone(kin, world, near))
            {
                continue;
            }

            if (survives(state, new Overlay(world).put(near, kin), pos)
                    && (out || supported(kin, near, world, schematic, reach, pos, depth - 1, budget)))
            {
                return true;
            }

            all = (all == null ? new Overlay(world) : all).put(near, kin);
        }

        // Блоку нужны сразу несколько звеньев (стебель большого капельника: снизу и сверху)
        if (all != null && all.size() >= 2 && survives(state, all, pos))
        {
            boolean each = true;

            for (Long2ObjectMap.Entry<BlockState> entry : all.put.long2ObjectEntrySet())
            {
                BlockPos link = BlockPos.of(entry.getLongKey());

                // Звено с соседнего слоя сюда попало, только если ставится само (см. выше)
                if (! (reach != null && reach.outside(link))
                        && ! supported(entry.getValue(), link, world, schematic, reach, pos, depth - 1, budget))
                {
                    each = false;
                    break;
                }
            }

            if (each)
            {
                return true;
            }
        }

        return column(state, pos, world, schematic, reach);
    }

    /**
     * Большой капельник: стебель держится только между опорой снизу и стеблем или листом сверху, лист — на стебле.
     * Звенья держат друг друга, и по одному их не проверить: берём весь столбик из схемы, которого ещё нет в мире,
     * и смотрим, устоит ли каждое звено, когда на месте все.
     */
    private static boolean column(BlockState state, BlockPos pos, BlockGetter world, BlockGetter schematic,
            @Nullable Reach reach)
    {
        if (! dripleaf(state))
        {
            return false;
        }

        Overlay whole = new Overlay(world).put(pos, state);

        for (Direction way : new Direction[]{Direction.DOWN, Direction.UP})
        {
            BlockPos.MutableBlockPos at = pos.mutable();

            for (int i = 0; i < MAX_CHAIN; ++i)
            {
                at.move(way);
                BlockState link = schematic.getBlockState(at);
                BlockState have = world.getBlockState(at);

                if (! dripleaf(link) || have == link || ! free(have) || (reach != null && ! reach.allows(at, way)))
                {
                    break;
                }

                whole.put(at.immutable(), link);
            }
        }

        if (whole.size() < 2)
        {
            return false;
        }

        for (Long2ObjectMap.Entry<BlockState> entry : whole.put.long2ObjectEntrySet())
        {
            if (! canSurvive(entry.getValue(), whole, BlockPos.of(entry.getLongKey())))
            {
                return false;
            }
        }

        return true;
    }

    private static boolean dripleaf(BlockState state)
    {
        return state.getBlock() instanceof BigDripleafBlock || state.getBlock() instanceof BigDripleafStemBlock;
    }

    private static boolean sameKind(BlockState a, BlockState b)
    {
        Block one = a.getBlock();
        Block two = b.getBlock();

        return one == two
                || (one instanceof GrowingPlantBlock && two instanceof GrowingPlantBlock)
                || ((one instanceof BigDripleafBlock || one instanceof BigDripleafStemBlock)
                        && (two instanceof BigDripleafBlock || two instanceof BigDripleafStemBlock));
    }

    /** Мир с подставленными блоками схемы — «как будто уже поставили». */
    private static final class Overlay implements BlockGetter
    {
        private final BlockGetter base;
        private final Long2ObjectArrayMap<BlockState> put = new Long2ObjectArrayMap<>(4);

        Overlay(BlockGetter base)
        {
            this.base = base;
        }

        Overlay put(BlockPos pos, BlockState state)
        {
            this.put.put(pos.asLong(), state);
            return this;
        }

        int size()
        {
            return this.put.size();
        }

        /** Тот же мир без одной подставленной клетки. */
        Overlay without(long key)
        {
            Overlay copy = new Overlay(this.base);

            for (Long2ObjectMap.Entry<BlockState> entry : this.put.long2ObjectEntrySet())
            {
                if (entry.getLongKey() != key)
                {
                    copy.put.put(entry.getLongKey(), entry.getValue());
                }
            }

            return copy;
        }

        @Override
        public BlockState getBlockState(BlockPos pos)
        {
            BlockState state = this.put.get(pos.asLong());
            return state != null ? state : this.base.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos)
        {
            BlockState state = this.put.get(pos.asLong());
            return state != null ? state.getFluidState() : this.base.getFluidState(pos);
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos)
        {
            return this.put.containsKey(pos.asLong()) ? null : this.base.getBlockEntity(pos);
        }

        @Override
        public int getHeight()
        {
            return this.base.getHeight();
        }

        @Override
        public int getMinY()
        {
            return this.base.getMinY();
        }
    }

    // ===== Опоры с соседнего слоя =====

    /** Для {@code MixinLayerRange}: клетка — опора вне слоя, Easy Place и прицелу её считать «внутри». */
    public static boolean isSupportCell(int x, int y, int z)
    {
        Snapshot current = snapshot;
        return ! current.cells().isEmpty() && supportFromLayers() && ! BYPASS.get()
                && current.cells().contains(BlockPos.asLong(x, y, z));
    }

    /** Опоры в колонне чанка — сборка чанка дорисует их после основного прохода. */
    public static long[] cellsInChunk(int chunkX, int chunkZ)
    {
        long[] cells = supportFromLayers() ? snapshot.byChunk().get(chunkKey(chunkX, chunkZ)) : null;
        return cells == null ? new long[0] : cells;
    }

    /** Проверка «внутри слоя» без опор — чтобы не дорисовать клетку, которую Litematica и так рисует. */
    public static boolean rawWithinRange(LayerRange range, int x, int y, int z)
    {
        BYPASS.set(true);

        try
        {
            return range.isPositionWithinRange(x, y, z);
        }
        finally
        {
            BYPASS.set(false);
        }
    }

    public static void markDirty()
    {
        urgent = true;
    }

    public static void countCulled()
    {
        CULLED.incrementAndGet();
    }

    public static void countDrawn()
    {
        DRAWN.incrementAndGet();
    }

    /** {убрано без опоры, дорисовано опор} с прошлого вызова. */
    public static int[] takeStats()
    {
        return new int[]{CULLED.getAndSet(0), DRAWN.getAndSet(0)};
    }

    /** Опоры вне слоя сейчас — для самопроверки. */
    public static int supportCount()
    {
        return snapshot.cells().size();
    }

    public static void onClientTick(Minecraft mc)
    {
        ++tick;
        tickFrames(mc);
        boolean on = supportFromLayers() && mc.level != null && mc.player != null
                && DataManager.getRenderLayerRange().getLayerMode() != LayerMode.ALL;

        if (! on)
        {
            lastSignature = "";
            forget();
            publish(Snapshot.EMPTY);
            return;
        }

        String signature = layerSignature();

        if (! signature.equals(lastSignature) || lastWorld != mc.level)
        {
            if (lastWorld != mc.level)
            {
                forget();
            }

            lastSignature = signature;
            lastWorld = mc.level;
            urgent = true;
        }

        boolean small = lastScanned < PERIODIC_SCAN_LIMIT;

        if ((urgent && tick - lastCompute >= RECOMPUTE_GAP_TICKS)
                || (PENDING.isEmpty() && tick - lastFull >= (small ? PERIODIC_TICKS : FULL_TICKS)))
        {
            urgent = false;
            lastCompute = tick;
            lastFull = tick;
            all(mc);
        }

        if (! WAITING.isEmpty() && tick % PERIODIC_TICKS == 0)
        {
            arrived();
        }

        scan(mc.level, System.nanoTime() + TICK_NANOS);

        if (changed && (PENDING.isEmpty() || tick - lastPublish >= RECOMPUTE_GAP_TICKS))
        {
            changed = false;
            lastPublish = tick;
            publish(union());
        }
    }

    private static void forget()
    {
        FOUND.clear();
        PENDING.clear();
        WAITING.clear();
        changed = false;
        lastWorld = null;
    }

    /** Перебрать всё заново: сменились слой, размещения, мир — или вышел срок. Прежние опоры видны, пока не готовы новые. */
    private static void all(Minecraft mc)
    {
        lastScanned = 0L;
        areas = areas();
        PENDING.clear();
        WAITING.clear();
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null)
        {
            changed |= ! FOUND.isEmpty();
            FOUND.clear();
            return;
        }

        LongOpenHashSet chunks = new LongOpenHashSet();

        for (IntBoundingBox box : edges())
        {
            lastScanned += (long) (box.maxX() - box.minX() + 1) * (box.maxY() - box.minY() + 1) * (box.maxZ() - box.minZ() + 1);

            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; ++x)
            {
                for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; ++z)
                {
                    // Колонки схемы Litematica держит только вокруг игрока: дальних голограмм всё равно нет
                    (world.getChunkSource().hasChunk(x, z) ? chunks : WAITING).add(chunkKey(x, z));
                }
            }
        }

        changed |= FOUND.keySet().retainAll(chunks);
        long[] order = chunks.toLongArray();
        int px = mc.player.getBlockX() >> 4;
        int pz = mc.player.getBlockZ() >> 4;
        it.unimi.dsi.fastutil.longs.LongArrays.quickSort(order, (a, b) -> Long.compare(away(a, px, pz), away(b, px, pz)));

        for (long key : order)
        {
            PENDING.add(key);
        }
    }

    private static long away(long key, int px, int pz)
    {
        long dx = (int) (key >> 32) - px;
        long dz = (int) key - pz;
        return dx * dx + dz * dz;
    }

    /** Litematica догрузила схему в чанках, которых в прошлый перебор не было. */
    private static void arrived()
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null)
        {
            return;
        }

        for (var it = WAITING.iterator(); it.hasNext(); )
        {
            long key = it.nextLong();

            if (world.getChunkSource().hasChunk((int) (key >> 32), (int) key))
            {
                it.remove();
                PENDING.add(key);
            }
        }
    }

    /**
     * Крайние слои диапазона в подобластях. Опора «вне слоя» есть только у блока на краю: у блока в глубине оба соседа по
     * оси — в слое. Раньше перебирались все слои диапазона, хотя находка от этого не менялась.
     */
    private static List<IntBoundingBox> edges()
    {
        LayerRange range = DataManager.getRenderLayerRange();
        Direction.Axis axis = range.getAxis();
        int low = range.getMinLayerBoundary();
        int high = range.getMaxLayerBoundary();
        List<IntBoundingBox> out = new ArrayList<>();

        for (IntBoundingBox box : clamped())
        {
            for (int layer : low == high ? new int[]{low} : new int[]{low, high})
            {
                if (layer < axis.choose(box.minX(), box.minY(), box.minZ()) || layer > axis.choose(box.maxX(), box.maxY(), box.maxZ()))
                {
                    continue;
                }

                out.add(switch (axis)
                {
                    case X -> IntBoundingBox.createProper(layer, box.minY(), box.minZ(), layer, box.maxY(), box.maxZ());
                    case Y -> IntBoundingBox.createProper(box.minX(), layer, box.minZ(), box.maxX(), layer, box.maxZ());
                    case Z -> IntBoundingBox.createProper(box.minX(), box.minY(), layer, box.maxX(), box.maxY(), layer);
                });
            }
        }

        return out;
    }

    /** Подобласти размещений, обрезанные слоем, — теми же границами, что у рендера Litematica (и зоной Zone Focus). */
    private static List<IntBoundingBox> clamped()
    {
        LayerRange range = DataManager.getRenderLayerRange();
        List<IntBoundingBox> out = new ArrayList<>();

        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            if (! placement.isEnabled() || ! placement.isRenderingEnabled())
            {
                continue;
            }

            for (Box box : placement.getSubRegionBoxes(SubRegionPlacement.RequiredEnabled.PLACEMENT_ENABLED).values())
            {
                if (box.getPos1() == null || box.getPos2() == null)
                {
                    continue;
                }

                IntBoundingBox clamped = range.getClampedRenderBoundingBox(IntBoundingBox.createProper(
                        box.getPos1().getX(), box.getPos1().getY(), box.getPos1().getZ(),
                        box.getPos2().getX(), box.getPos2().getY(), box.getPos2().getZ()));

                if (clamped != null)
                {
                    out.add(clamped);
                }
            }
        }

        return out;
    }

    /** Блок сменился или чанк пришёл: перебрать его чанк первым, у границы — и соседний. */
    private static void chunkDirty(BlockPos pos)
    {
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        int inX = pos.getX() & 15;
        int inZ = pos.getZ() & 15;

        for (int dx = inX < AREA_MARGIN ? -1 : 0; dx <= (inX > 15 - AREA_MARGIN ? 1 : 0); ++dx)
        {
            for (int dz = inZ < AREA_MARGIN ? -1 : 0; dz <= (inZ > 15 - AREA_MARGIN ? 1 : 0); ++dz)
            {
                chunkDirty(chunkX + dx, chunkZ + dz);
            }
        }
    }

    private static void chunkDirty(int chunkX, int chunkZ)
    {
        PENDING.addAndMoveToFirst(chunkKey(chunkX, chunkZ));
    }

    /** Пришёл чанк мира: пока его не было, на его месте отвечала пустота. */
    public static void onChunkLoaded(int chunkX, int chunkZ)
    {
        for (IntBoundingBox box : areas)
        {
            if (box.minX() >> 4 <= chunkX && box.maxX() >> 4 >= chunkX && box.minZ() >> 4 <= chunkZ && box.maxZ() >> 4 >= chunkZ)
            {
                PENDING.add(chunkKey(chunkX, chunkZ));
                return;
            }
        }
    }

    private static Snapshot union()
    {
        LongOpenHashSet cells = new LongOpenHashSet();
        FOUND.values().forEach(cells::addAll);
        return snapshotOf(cells);
    }

    private static String layerSignature()
    {
        LayerRange range = DataManager.getRenderLayerRange();
        StringBuilder signature = new StringBuilder().append(range.getLayerMode()).append(':').append(range.getAxis())
                .append(':').append(range.getLayerSingle()).append(':').append(range.getLayerAbove())
                .append(':').append(range.getLayerBelow()).append(':').append(range.getLayerRangeMin())
                .append(':').append(range.getLayerRangeMax());

        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            signature.append('|').append(placement.getOrigin()).append(placement.getRotation())
                    .append(placement.getMirror()).append(placement.isEnabled()).append(placement.isRenderingEnabled())
                    .append(com.aell.layerlist.schematics.materials.BlockReplacements.signature(placement.getSchematic()));

            // Подобласть сдвинули, повернули или выключили — «рядом со схемой» теперь другое место
            for (SubRegionPlacement region : placement.getAllSubRegionsPlacements())
            {
                signature.append(',').append(region.getPos().asLong()).append(region.getRotation()).append(region.getMirror())
                        .append(region.isEnabled());
            }
        }

        return signature.toString();
    }

    /** Перебирать ожидающие чанки, пока не вышло время; один — всегда. */
    private static void scan(ClientLevel level, long deadline)
    {
        WorldSchematic schematicWorld = SchematicWorldHandler.getSchematicWorld();

        if (schematicWorld == null || PENDING.isEmpty())
        {
            return;
        }

        List<IntBoundingBox> boxes = edges();

        do
        {
            long key = PENDING.removeFirstLong();
            int chunkX = (int) (key >> 32);
            int chunkZ = (int) key;
            LongOpenHashSet cells = new LongOpenHashSet();

            for (IntBoundingBox box : boxes)
            {
                int fromX = Math.max(box.minX(), chunkX << 4);
                int toX = Math.min(box.maxX(), (chunkX << 4) + 15);
                int fromZ = Math.max(box.minZ(), chunkZ << 4);
                int toZ = Math.min(box.maxZ(), (chunkZ << 4) + 15);

                if (fromX <= toX && fromZ <= toZ)
                {
                    collect(level, schematicWorld, fromX, box.minY(), fromZ, toX, box.maxY(), toZ, cells);
                }
            }

            LongOpenHashSet before = cells.isEmpty() ? FOUND.remove(key) : FOUND.put(key, cells);
            changed |= before == null ? ! cells.isEmpty() : ! before.equals(cells);
        }
        while (! PENDING.isEmpty() && System.nanoTime() < deadline);
    }

    /** Опоры вне слоя у блоков схемы в коробке. */
    private static void collect(ClientLevel level, WorldSchematic schematicWorld, int fromX, int fromY, int fromZ, int toX, int toY,
            int toZ, LongOpenHashSet cells)
    {
        LayerRange range = DataManager.getRenderLayerRange();
        Direction up = Direction.get(Direction.AxisDirection.POSITIVE, range.getAxis());
        Direction[] sides = {up, up.getOpposite()};
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BYPASS.set(true);

        try
        {
            for (int y = fromY; y <= toY; ++y)
            {
                for (int z = fromZ; z <= toZ; ++z)
                {
                    for (int x = fromX; x <= toX; ++x)
                    {
                        pos.set(x, y, z);
                        check(level, schematicWorld, range, sides, pos, cells);
                    }
                }
            }
        }
        finally
        {
            BYPASS.set(false);
        }
    }

    /** Для самопроверки: опоры перебором всех слоёв диапазона разом, как было до 28.12.2026. */
    public static LongOpenHashSet everythingForTest(ClientLevel level)
    {
        LongOpenHashSet cells = new LongOpenHashSet();
        WorldSchematic schematicWorld = SchematicWorldHandler.getSchematicWorld();

        for (IntBoundingBox box : clamped())
        {
            collect(level, schematicWorld, box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), cells);
        }

        return cells;
    }

    /** Для самопроверки: опубликованные опоры. */
    public static LongOpenHashSet cellsForTest()
    {
        return new LongOpenHashSet(snapshot.cells());
    }

    private static void check(ClientLevel level, WorldSchematic schematicWorld, LayerRange range, Direction[] sides,
            BlockPos.MutableBlockPos pos, LongOpenHashSet cells)
    {
        BlockState wanted = schematicWorld.getBlockState(pos);

        if (wanted.isAir())
        {
            return;
        }

        BlockState have = level.getBlockState(pos);

        if (! unsupported(wanted, have, pos, level, schematicWorld))
        {
            return;
        }

        BlockPos cell = pos.immutable();

        for (Direction side : sides)
        {
            BlockPos near = cell.relative(side);

            if (range.isPositionWithinRange(near))
            {
                continue;
            }

            BlockState support = schematicWorld.getBlockState(near);
            BlockState there = level.getBlockState(near);

            // Опора — только если с ней блок и правда устоит. Сыпучая опора, под которой в мире
            // пусто, упадёт — её с этого слоя не поставить (24.11.2026); опору, которой самой
            // не на чем держаться, прячет «Скрывать блоки без опоры» при сборке чанка
            if (! support.isAir() && there != support && free(there)
                    && ! falls(support, level, near)
                    && supported(wanted, cell, new Overlay(level).put(near, support),
                            schematicWorld, LAYER, null, MAX_CHAIN, new int[]{CHECK_BUDGET}))
            {
                cells.add(near.asLong());
            }
        }
    }

    private static Snapshot snapshotOf(LongOpenHashSet cells)
    {
        if (cells.isEmpty())
        {
            return Snapshot.EMPTY;
        }

        Long2ObjectOpenHashMap<LongArrayList> grouped = new Long2ObjectOpenHashMap<>();

        for (long cell : cells)
        {
            grouped.computeIfAbsent(chunkKey(BlockPos.getX(cell) >> 4, BlockPos.getZ(cell) >> 4),
                    k -> new LongArrayList()).add(cell);
        }

        Long2ObjectOpenHashMap<long[]> byChunk = new Long2ObjectOpenHashMap<>();

        for (Long2ObjectMap.Entry<LongArrayList> entry : grouped.long2ObjectEntrySet())
        {
            long[] sorted = entry.getValue().toLongArray();
            Arrays.sort(sorted);
            byChunk.put(entry.getLongKey(), sorted);
        }

        return new Snapshot(cells, byChunk);
    }

    private static List<IntBoundingBox> areas()
    {
        List<IntBoundingBox> out = new ArrayList<>();

        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            if (! placement.isEnabled() || ! placement.isRenderingEnabled())
            {
                continue;
            }

            for (Box box : placement.getSubRegionBoxes(SubRegionPlacement.RequiredEnabled.PLACEMENT_ENABLED).values())
            {
                BlockPos a = box.getPos1();
                BlockPos b = box.getPos2();

                if (a != null && b != null)
                {
                    out.add(IntBoundingBox.createProper(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ()));
                }
            }
        }

        return out;
    }

    /** Блок мира в этой клетке может менять набор опор: она в коробке подобласти или рядом. */
    private static boolean nearSchematic(BlockPos pos)
    {
        for (IntBoundingBox box : areas)
        {
            if (pos.getX() >= box.minX() - AREA_MARGIN && pos.getX() <= box.maxX() + AREA_MARGIN
                    && pos.getY() >= box.minY() - AREA_MARGIN && pos.getY() <= box.maxY() + AREA_MARGIN
                    && pos.getZ() >= box.minZ() - AREA_MARGIN && pos.getZ() <= box.maxZ() + AREA_MARGIN)
            {
                return true;
            }
        }

        return false;
    }

    /** Опубликовать новый набор опор и пересобрать чанки, где набор изменился. */
    private static void publish(Snapshot next)
    {
        Snapshot previous = snapshot;

        if (previous == next || previous.cells().equals(next.cells()))
        {
            return;
        }

        snapshot = next;
        // Список материалов опоры считает сам, по схеме (LayerSupports) — здесь только голограммы и Easy Place
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null)
        {
            return;
        }

        LongOpenHashSet chunks = new LongOpenHashSet(previous.byChunk().keySet());
        chunks.addAll(next.byChunk().keySet());

        for (long key : chunks)
        {
            if (! Arrays.equals(previous.byChunk().get(key), next.byChunk().get(key)))
            {
                world.scheduleChunkRenders((int) (key >> 32), (int) key);
            }
        }
    }

    // ===== Рамки опор =====

    private static void tickFrames(Minecraft mc)
    {
        if (! hideUnsupported() || mc.level == null || mc.player == null)
        {
            if (! frames.isEmpty())
            {
                frames = new LongOpenHashSet();
            }

            framesDirty = true;
            return;
        }

        // Смена мира, сдвиг игрока и стройка помечают «пересчитать»; сами по себе — раз в пару секунд
        if (! framesDirty && tick - lastFrames < PERIODIC_TICKS || tick - lastFrames < RECOMPUTE_GAP_TICKS)
        {
            return;
        }

        framesDirty = false;
        lastFrames = tick;
        frames = computeFrames(mc.level, mc.player.blockPosition());
    }

    /**
     * Клетки опор вокруг игрока: блок схемы прячется «без опоры», а его опора — блок схемы, которого ещё нет,
     * который сам устоит и с которым спрятанный устоит. Звено той же цепочки (лоза над лозой) — не опора: рамку
     * получает то, на чём держится начало цепочки. При «только блоки из инвентаря» — только для блоков, которые
     * есть у игрока: без предмета строить опору незачем.
     */
    private static LongOpenHashSet computeFrames(ClientLevel level, BlockPos center)
    {
        LongOpenHashSet out = new LongOpenHashSet();
        WorldSchematic schematicWorld = SchematicWorldHandler.getSchematicWorld();

        if (schematicWorld == null)
        {
            return out;
        }

        LayerRange range = DataManager.getRenderLayerRange();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            if (! placement.isEnabled() || ! placement.isRenderingEnabled())
            {
                continue;
            }

            for (Box box : placement.getSubRegionBoxes(SubRegionPlacement.RequiredEnabled.PLACEMENT_ENABLED).values())
            {
                if (box.getPos1() == null || box.getPos2() == null)
                {
                    continue;
                }

                IntBoundingBox clamped = range.getClampedRenderBoundingBox(IntBoundingBox.createProper(
                        box.getPos1().getX(), box.getPos1().getY(), box.getPos1().getZ(),
                        box.getPos2().getX(), box.getPos2().getY(), box.getPos2().getZ()));

                if (clamped == null)
                {
                    continue;
                }

                int minX = Math.max(clamped.minX(), center.getX() - FRAME_RADIUS);
                int maxX = Math.min(clamped.maxX(), center.getX() + FRAME_RADIUS);
                int minY = Math.max(clamped.minY(), center.getY() - FRAME_HEIGHT);
                int maxY = Math.min(clamped.maxY(), center.getY() + FRAME_HEIGHT);
                int minZ = Math.max(clamped.minZ(), center.getZ() - FRAME_RADIUS);
                int maxZ = Math.min(clamped.maxZ(), center.getZ() + FRAME_RADIUS);

                for (int x = minX; x <= maxX; ++x)
                {
                    for (int y = minY; y <= maxY; ++y)
                    {
                        for (int z = minZ; z <= maxZ; ++z)
                        {
                            pos.set(x, y, z);
                            BlockState wanted = schematicWorld.getBlockState(pos);

                            if (wanted.isAir() || ! unsupported(wanted, level.getBlockState(pos), pos, level, schematicWorld)
                                    || (InventoryGhosts.active() && ! InventoryGhosts.available(wanted))
                                    || PartyGhosts.hides(pos))
                            {
                                continue;
                            }

                            addFrames(out, level, schematicWorld, range, pos.immutable(), wanted);
                        }
                    }
                }
            }
        }

        return out;
    }

    private static void addFrames(LongOpenHashSet out, ClientLevel level, WorldSchematic schematicWorld, LayerRange range,
            BlockPos cell, BlockState wanted)
    {
        for (Direction side : Direction.values())
        {
            BlockPos near = cell.relative(side);
            BlockState support = schematicWorld.getBlockState(near);
            BlockState there = level.getBlockState(near);

            // Клетка опоры другого участника Party не рисуется и не ставится — обводить нечего
            if (support.isAir() || there == support || ! free(there) || sameKind(wanted, support)
                    || out.contains(near.asLong()) || PartyGhosts.hides(near))
            {
                continue;
            }

            // Ставится сейчас: внутри слоя (или опора с соседнего слоя) и сама держится в мире
            if (! range.isPositionWithinRange(near) || unsupported(support, there, near, level, schematicWorld))
            {
                continue;
            }

            if (supported(wanted, cell, new Overlay(level).put(near, support), schematicWorld, LAYER, null, MAX_CHAIN,
                    new int[]{CHECK_BUDGET}))
            {
                out.add(near.asLong());
            }
        }
    }

    /** Рамки опор — из {@code LevelRenderEvents.BEFORE_GIZMOS}. */
    public static void renderFrames()
    {
        LongOpenHashSet cells = frames;

        // Голограммы Litematica выключены (хоткеем или настройкой) — рамки без них ни к чему
        if (cells.isEmpty() || ! hideUnsupported() || DigClear.on() || GhostAlpha.ghostsHidden())
        {
            return;
        }

        net.minecraft.gizmos.GizmoStyle style = net.minecraft.gizmos.GizmoStyle.strokeAndFill(FRAME_COLOR, 2.5f,
                (0x30 << 24) | (FRAME_COLOR & 0xFFFFFF));

        for (long cell : cells)
        {
            int x = BlockPos.getX(cell);
            int y = BlockPos.getY(cell);
            int z = BlockPos.getZ(cell);
            net.minecraft.gizmos.Gizmos.cuboid(new net.minecraft.world.phys.AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0)
                    .inflate(0.004), style);
        }
    }

    /** Рамки опор сейчас — для самопроверки. */
    public static long[] frameCells()
    {
        return frames.toLongArray();
    }

    private static long chunkKey(int chunkX, int chunkZ)
    {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    /** Блок в мире сменился: опоры пересчитать; при «скрывать без опоры» — пересобрать и соседние чанки. */
    public static void onBlockChanged(BlockPos pos)
    {
        if (nearSchematic(pos))
        {
            chunkDirty(pos);
        }

        framesDirty = true;

        if (! hideUnsupported())
        {
            return;
        }

        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null)
        {
            return;
        }

        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        Minecraft mc = Minecraft.getInstance();

        // Litematica пересобирает только чанк самой клетки; опора на границе держит блок в соседнем.
        // Пересборка гасит чанк на несколько кадров, поэтому соседа трогаем, только если за границей
        // в схеме есть блок, который ещё не стоит, — рост посевов, вода и чужие постройки на сервере
        // иначе мигали бы соседним чанком
        for (Direction side : Direction.Plane.HORIZONTAL)
        {
            BlockPos next = pos.relative(side);
            int nx = next.getX() >> 4;
            int nz = next.getZ() >> 4;

            if ((nx != chunkX || nz != chunkZ) && world.getChunkSource().hasChunk(nx, nz)
                    && ! world.getBlockState(next).isAir()
                    && (mc.level == null || free(mc.level.getBlockState(next))))
            {
                world.scheduleChunkRenders(nx, nz);
            }
        }
    }
}
