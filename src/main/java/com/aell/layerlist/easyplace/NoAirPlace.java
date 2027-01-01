package com.aell.layerlist.easyplace;

import com.aell.layerlist.config.LayerListConfigs;
import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * «Не ставить блоки в воздух» (20.12.2026, просьба администрации сервера Java + Bedrock).
 *
 * <p>Easy Place Litematica кликает по самой пустой клетке, куда должен встать блок: соседи ей не нужны, и блок
 * повисает в воздухе. Игрок без модов так не может — он кликает по грани уже стоящего блока, и на многих
 * серверах Easy Place запрещён именно из-за этого. С опцией клик установки уходит только по грани настоящего
 * блока рядом с клеткой; рядом ничего нет — клик гасится, клетка ждёт соседа.
 *
 * <p>Замену клику ищем симуляцией: блок от клика по соседу должен встать в ту же клетку и тем же состоянием,
 * каким встал бы от исходного клика «в воздух». Блоки, которым важна грань или высота точки (плиты, люки),
 * получают несколько точек на грани; не нашлось ни одной — клик не уходит вовсе.
 */
@Environment(EnvType.CLIENT)
public final class NoAirPlace
{
    /** Точки на грани опоры: середина, затем четверти — ими выбирается половина у плиты, люка, ступени. */
    private static final double[][] SPOTS = {
            { 0.5D, 0.5D }, { 0.25D, 0.25D }, { 0.25D, 0.75D }, { 0.75D, 0.25D }, { 0.75D, 0.75D } };

    private NoAirPlace() {}

    public static boolean on()
    {
        return LayerListConfigs.EP_NO_AIR_PLACE.getBooleanValue();
    }

    /** Блок, по которому может кликнуть игрок без модов: у него есть контур. У воздуха, воды и лавы контура нет. */
    public static boolean clickable(BlockGetter level, BlockPos pos)
    {
        BlockState state = level.getBlockState(pos);

        return ! state.isAir() && ! state.getShape(level, pos).isEmpty();
    }

    /** Клетке не на что опереться: ни в ней самой, ни в шести соседних нет блока, по которому можно кликнуть. */
    public static boolean floating(BlockGetter level, BlockPos target)
    {
        if (clickable(level, target))
        {
            return false;
        }

        for (Direction side : Direction.values())
        {
            if (clickable(level, target.relative(side)))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Последний шаг конвейера: клик, который ушёл бы по пустой клетке, переводится на грань соседнего блока
     * либо гасится. Клики мимо схемы и клики по настоящим блокам не трогаем.
     */
    static PlacementGuard.Decision ground(ClientLevel level, WorldSchematic schematicWorld, LocalPlayer player,
            InteractionHand hand, ItemStack stack, BlockHitResult raw, PlacementGuard.Decision decision)
    {
        if (! on())
        {
            return decision;
        }

        PlacementGuard.Decision.Click click = decision instanceof PlacementGuard.Decision.Click c ? c : null;

        if (click == null && ! (decision instanceof PlacementGuard.Decision.Pass))
        {
            return decision;
        }

        BlockHitResult aimed = click != null && click.hit() != null ? click.hit() : raw;

        if (clickable(level, aimed.getBlockPos()))
        {
            // Уходит обычный клик по настоящему блоку — пояснение про опору больше не к месту
            Notice.clear();

            return decision;
        }

        BlockPos target = new BlockPlaceContext(player, hand, stack, aimed).getClickedPos();

        // Мимо схемы — не установка Easy Place, чужие клики не трогаем
        if (schematicWorld.getBlockState(target).isAir())
        {
            return decision;
        }

        if (! (stack.getItem() instanceof BlockItem))
        {
            EpDebug.say("отмена " + EpDebug.at(target) + ": клик по пустой клетке («Не ставить блоки в воздух»)");

            return PlacementGuard.Decision.CANCEL;
        }

        LookSpoof.Pose pose = click != null && click.pose() != null ? click.pose() : LookSpoof.Pose.of(player);
        Found found = reroute(level, player, hand, stack, target, schematicWorld.getBlockState(target), aimed, pose);

        if (found.hit() == null)
        {
            EpDebug.say("отмена " + EpDebug.at(target) + ": " + found.why() + " («Не ставить блоки в воздух»)");

            if (found.tell())
            {
                Notice.hold("layerlist.message.no_air_place");
            }

            return PlacementGuard.Decision.CANCEL;
        }

        Notice.clear();
        EpDebug.say("опора " + EpDebug.at(target) + ": клик по " + EpDebug.at(found.hit().getBlockPos())
                + " грань " + found.hit().getDirection() + " вместо клика в воздух");

        // Клетку метим всегда: следующий блок может опереться на этот, и до ответа сервера по нему не кликаем
        boolean marked = click != null && click.markPos() != null && click.markState() != null;

        LookSpoof.Pose own = found.pose() != null ? found.pose() : click == null ? null : click.pose();

        return new PlacementGuard.Decision.Click(found.hit(), own,
                marked ? click.markPos() : target, marked ? click.markState() : level.getBlockState(target));
    }

    /**
     * @param hit  клик по грани соседа, который поставит то же, что исходный, либо {@code null}
     * @param why  причина отказа для отладки
     * @param tell сказать игроку над хотбаром: опоры нет (а не «подождите тик»)
     * @param pose поза, без которой клик не сработает (леса по лесам — с приседом), либо {@code null} — прежняя
     */
    private record Found(@Nullable BlockHitResult hit, String why, boolean tell, @Nullable LookSpoof.Pose pose)
    {
        Found(@Nullable BlockHitResult hit, String why, boolean tell)
        {
            this(hit, why, tell, null);
        }
    }

    private record Anchor(BlockPos pos, Direction face, AABB box, boolean eats, boolean seen, double distance) {}

    private static Found reroute(ClientLevel level, LocalPlayer player, InteractionHand hand, ItemStack stack,
            BlockPos target, BlockState wanted, BlockHitResult aimed, LookSpoof.Pose pose)
    {
        BlockState clicked = LookSpoof.silent(player, pose,
                () -> simulate(level, player, hand, stack, target, aimed, pose));

        if (clicked == null)
        {
            return new Found(null, "блок здесь не встанет и от обычного клика", false);
        }

        BlockState meant = slabHalf(clicked, wanted);
        // Двойная плита ставится двумя кликами: первой годится любая половина, вторую добавит клик по ней
        boolean anyHalf = clicked.hasProperty(BlockStateProperties.SLAB_TYPE) && wanted.is(clicked.getBlock())
                && wanted.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE;

        int window = LayerListConfigs.EP_CONFIRM_WINDOW.getIntegerValue();
        Vec3 eyes = player.getEyePosition();
        List<Anchor> anchors = new ArrayList<>();
        boolean waiting = false;

        for (Direction side : Direction.values())
        {
            BlockPos pos = target.relative(side);

            if (! clickable(level, pos))
            {
                continue;
            }

            BlockState state = level.getBlockState(pos);

            // Опору мы могли поставить сами тиком раньше: пока сервер её не подтвердил, для него там воздух
            if (AutoPlaceState.isConfirmationPending(pos, state, window))
            {
                waiting = true;

                continue;
            }

            Direction face = side.getOpposite();
            AABB box = state.getShape(level, pos).bounds().move(pos);
            Vec3 middle = spot(pos, box, face, 0.5D, 0.5D);
            // Грань повёрнута к игроку — по такой он мог бы кликнуть и сам
            boolean seen = (eyes.x - middle.x) * face.getStepX() + (eyes.y - middle.y) * face.getStepY()
                    + (eyes.z - middle.z) * face.getStepZ() > 0.0D;

            anchors.add(new Anchor(pos, face, box, Interactive.eatsRightClick(level, pos, state), seen,
                    eyes.distanceToSqr(middle)));
        }

        // Сначала опоры, которые не съедают клик (без приседа), затем обращённые к игроку, затем ближние
        anchors.sort(Comparator.comparing((Anchor a) -> a.eats() ? 1 : 0)
                .thenComparing(a -> a.seen() ? 0 : 1)
                .thenComparingDouble(Anchor::distance));

        for (Anchor anchor : anchors)
        {
            // Леса по лесам: без приседа они лезут вверх по столбу, с приседом встают с той стороны, по которой кликнули
            boolean climbs = stack.getItem() instanceof net.minecraft.world.item.ScaffoldingBlockItem
                    && level.getBlockState(anchor.pos()).is(net.minecraft.world.level.block.Blocks.SCAFFOLDING);
            // По сундуку, двери, рычагу клик ставит блок только с приседом — его навесит sneakIfEaten
            LookSpoof.Pose used = (anchor.eats() || climbs) && ! pose.sneak()
                    ? new LookSpoof.Pose(pose.yaw(), pose.pitch(), true)
                    : pose;

            BlockHitResult hit = LookSpoof.silent(player, used, () ->
            {
                for (double[] at : SPOTS)
                {
                    BlockHitResult candidate = new BlockHitResult(spot(anchor.pos(), anchor.box(), anchor.face(),
                            at[0], at[1]), anchor.face(), anchor.pos(), false);

                    if (same(simulate(level, player, hand, stack, target, candidate, used), meant, anyHalf))
                    {
                        return candidate;
                    }
                }

                return null;
            });

            if (hit != null)
            {
                return new Found(hit, "", false, climbs ? used : null);
            }
        }

        if (waiting)
        {
            return new Found(null, "опора рядом ещё не подтверждена сервером", false);
        }

        return anchors.isEmpty()
                ? new Found(null, "рядом нет блока, по которому можно кликнуть", true)
                : new Found(null, "ни один клик по соседним блокам не даст " + EpDebug.name(meant), true);
    }

    /**
     * Клик по соседу даёт то же, что исходный: тот же блок и те же свойства, которые задаёт установка.
     * Свойства, которых установка не задаёт, не сверяем: среди них возраст лозы и стадия саженца — их ваниль
     * при каждой установке берёт случайно, и два расчёта одного и того же клика расходились бы.
     */
    private static boolean same(@Nullable BlockState result, BlockState meant, boolean anyHalf)
    {
        if (result == null || ! result.is(meant.getBlock()))
        {
            return false;
        }

        for (Property<?> property : meant.getProperties())
        {
            if (Controllable.notAtPlacement(property)
                    || (anyHalf && property == BlockStateProperties.SLAB_TYPE))
            {
                continue;
            }

            if (! result.getValue(property).equals(meant.getValue(property)))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Половину плиты решатель не подбирает: её задаёт высота точки клика, а в исходном клике «в воздух» эта
     * высота — от протокола Easy Place либо просто от места, где луч вошёл в клетку. Берём половину из схемы.
     */
    private static BlockState slabHalf(BlockState clicked, BlockState wanted)
    {
        if (clicked.hasProperty(BlockStateProperties.SLAB_TYPE) && wanted.is(clicked.getBlock())
                && clicked.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE
                && wanted.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE)
        {
            return clicked.setValue(BlockStateProperties.SLAB_TYPE, wanted.getValue(BlockStateProperties.SLAB_TYPE));
        }

        return clicked;
    }

    /**
     * Клик по середине грани настоящей формы блока {@code anchor}: им ставят то, что крепится к этой грани
     * (кнопка, рычаг). Точка лежит на самом блоке — дальше блока от его середины сервер клик отбрасывает.
     */
    static BlockHitResult faceHit(BlockGetter level, BlockPos anchor, Direction face)
    {
        AABB box = level.getBlockState(anchor).getShape(level, anchor).bounds().move(anchor);

        return new BlockHitResult(spot(anchor, box, face, 0.5D, 0.5D), face, anchor, false);
    }

    /** Что и куда поставит клик: состояние блока, если он ляжет в клетку {@code target}, иначе {@code null}. */
    private static @Nullable BlockState simulate(ClientLevel level, LocalPlayer player, InteractionHand hand,
            ItemStack stack, BlockPos target, BlockHitResult hit, LookSpoof.Pose pose)
    {
        try
        {
            SimPlaceContext context = SimPlaceContext.of(level, player, hand, stack, hit, pose);
            // Клетку сдвигает и сам предмет: леса по лесам
            BlockPlaceContext landing = stack.getItem() instanceof BlockItem item ? item.updatePlacementContext(context) : context;

            return landing != null && landing.getClickedPos().equals(target) ? context.placementState() : null;
        }
        catch (RuntimeException | LinkageError e)
        {
            return null;
        }
    }

    /**
     * Точка на грани настоящей формы блока: {@code u}, {@code v} — доли клетки вдоль грани, зажатые в форму
     * (у плиты и забора грань меньше клетки, висящую в воздухе точку античит отменяет).
     */
    static Vec3 spot(BlockPos pos, AABB box, Direction face, double u, double v)
    {
        return switch (face.getAxis())
        {
            case X -> new Vec3(face == Direction.EAST ? box.maxX : box.minX,
                    clamp(pos.getY() + u, box.minY, box.maxY), clamp(pos.getZ() + v, box.minZ, box.maxZ));
            case Y -> new Vec3(clamp(pos.getX() + u, box.minX, box.maxX),
                    face == Direction.UP ? box.maxY : box.minY, clamp(pos.getZ() + v, box.minZ, box.maxZ));
            case Z -> new Vec3(clamp(pos.getX() + u, box.minX, box.maxX),
                    clamp(pos.getY() + v, box.minY, box.maxY), face == Direction.SOUTH ? box.maxZ : box.minZ);
        };
    }

    private static double clamp(double value, double min, double max)
    {
        return Math.max(min, Math.min(max, value));
    }
}
