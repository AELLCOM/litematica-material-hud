package com.aell.layerlist.core;

import com.aell.layerlist.easyplace.ItemData;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement;
import fi.dy.masa.litematica.util.EntityUtils;
import fi.dy.masa.litematica.util.PositionUtils;
import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import net.minecraft.world.entity.vehicle.minecart.MinecartSpawner;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Сущности схемы, которые ставятся предметом: стойки для брони, подушки (26.3), рамки,
 * картины, кристаллы края, вагонетки и лодки.
 *
 * <p>Litematica 0.29.1 считает сущности в своём списке материалов, но только в
 * загруженных чанках мира схемы (итог плавает, пока ходишь), сверяет их с миром лишь
 * по типу и точной позиции — подушка другого цвета или рамка с чужим предметом у неё
 * «на месте», — и мобов считает яйцами призыва. Здесь итог берётся прямо из данных
 * схемы, как у блоков, а сверка — с голограммой из мира схемы, где у сущности уже
 * точные поворот, цвет и содержимое.
 */
@Environment(EnvType.CLIENT)
public final class SchematicEntities
{
    private SchematicEntities() {}

    /** Квадрат расстояния, ближе которого две голограммы считаются стоящими в одной точке. */
    private static final double SAME_SPOT = 1.0E-8D;

    /** Какие сущности учитываем. Мобы, узлы поводка и прочее предметом не ставятся. */
    public enum Kind
    {
        ARMOR_STAND, CUSHION, ITEM_FRAME, PAINTING, END_CRYSTAL, MINECART, BOAT
    }

    /** Что за сущность нужно принести: по предмету на строку списка. У рамки — сама рамка и её содержимое. */
    public enum Status
    {
        OK, MISSING, MISMATCH
    }

    /**
     * Сущность схемы в мировых координатах. {@code twin} — какая она по счёту среди сущностей того же типа ровно в
     * этой точке того же размещения (вагонетки на одном рельсе, две стойки друг в друге): у каждой своя настоящая.
     */
    public record Wanted(Kind kind, EntityType<?> type, Vec3 pos, List<ItemStack> items, int twin)
    {
        public Wanted(Kind kind, EntityType<?> type, Vec3 pos, List<ItemStack> items)
        {
            this(kind, type, pos, items, 0);
        }

        public BlockPos blockPos()
        {
            return BlockPos.containing(this.pos);
        }
    }

    /** Итог сверки одной сущности схемы с миром: найденная сущность и статус каждого предмета. */
    public record Match(@Nullable Entity real, List<Status> statuses)
    {
        public boolean satisfied()
        {
            return this.statuses.stream().allMatch(status -> status == Status.OK);
        }
    }

    /**
     * Разобранная сущность схемы в координатах самой схемы — чтобы не создавать её на каждом пересчёте.
     * Открыта для таблицы материалов файла схемы (вкладка «Схемы»): там размещения нет, а правила те же.
     */
    public record Spec(Kind kind, EntityType<?> type, Vec3 posVec, List<ItemStack> items) {}

    /** Тип и точка — по ним считаются {@link Wanted#twin()}. */
    private record Spot(EntityType<?> type, Vec3 pos) {}

    /** Ключ — список сущностей региона в схеме: он живёт, пока схема загружена. */
    private static final Map<List<LitematicaSchematic.EntityInfo>, List<Spec>> SPECS = new IdentityHashMap<>();

    public static @Nullable Kind kind(Entity entity)
    {
        if (entity instanceof ArmorStand)
        {
            return Kind.ARMOR_STAND;
        }

        if (entity instanceof Cushion)
        {
            return Kind.CUSHION;
        }

        if (entity instanceof ItemFrame)
        {
            return Kind.ITEM_FRAME;
        }

        if (entity instanceof Painting)
        {
            return Kind.PAINTING;
        }

        if (entity instanceof EndCrystal)
        {
            return Kind.END_CRYSTAL;
        }

        if (entity instanceof AbstractMinecart minecart)
        {
            // Командный и спавнерный вагоны в выживании не достать
            return minecart instanceof MinecartCommandBlock || minecart instanceof MinecartSpawner ? null : Kind.MINECART;
        }

        if (entity instanceof AbstractBoat)
        {
            return Kind.BOAT;
        }

        return null;
    }

    /** Предмет самой рамки — его возвращает и pick-block пустой рамки. */
    public static ItemStack frameItem(ItemFrame frame)
    {
        return new ItemStack(frame instanceof GlowItemFrame ? Items.GLOW_ITEM_FRAME : Items.ITEM_FRAME);
    }

    /**
     * Что принести за сущность. Картина — обычная, без варианта: в выживании другой не
     * бывает, сюжет выбирает игра, и строка «картина с таким-то сюжетом» никогда бы не
     * нашлась в инвентаре.
     */
    public static List<ItemStack> items(Entity entity, Kind kind)
    {
        switch (kind)
        {
            case ITEM_FRAME ->
            {
                ItemFrame frame = (ItemFrame) entity;
                ItemStack content = frame.getItem();

                return content.isEmpty()
                        ? List.of(frameItem(frame))
                        : List.of(frameItem(frame), content.copyWithCount(1));
            }
            case PAINTING ->
            {
                return List.of(new ItemStack(Items.PAINTING));
            }
            default ->
            {
                ItemStack pick = entity.getPickResult();

                return pick == null || pick.isEmpty() ? List.of() : List.of(pick.copyWithCount(1));
            }
        }
    }

    /**
     * Все учитываемые сущности включённых размещений. Позиция переводится в мир так же,
     * как Litematica ставит сущности при вставке и в мир схемы
     * ({@code SchematicPlacingUtils.placeEntitiesToWorldWithinChunk}).
     */
    public static List<Wanted> collect(Level level)
    {
        return collect(level, null);
    }

    /** То же только для размещений {@code only} ({@code null} — всех включённых): счёт вкладки «Материалы». */
    public static List<Wanted> collect(Level level, java.util.function.@Nullable Predicate<SchematicPlacement> only)
    {
        List<Wanted> out = new ArrayList<>();

        if (SPECS.size() > 512)
        {
            SPECS.clear();
        }

        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            // Свой набор размещений ({@code only}) — и выключенные: их голограммы скрыты, но сверить с миром можно
            if ((only == null && ! placement.isEnabled()) || placement.ignoreEntities() || (only != null && ! only.test(placement)))
            {
                continue;
            }

            LitematicaSchematic schematic = placement.getSchematic();
            BlockPos origin = placement.getOrigin();
            Mirror mainMirror = placement.getMirror();
            Rotation mainRotation = placement.getRotation();
            // Свой на размещение: два наложенных друг на друга размещения по-прежнему просят одну сущность
            Map<Spot, Integer> twins = new HashMap<>();

            SubRegionPlacement.RequiredEnabled required = only == null
                    ? SubRegionPlacement.RequiredEnabled.PLACEMENT_ENABLED : SubRegionPlacement.RequiredEnabled.ANY;

            for (String regionName : placement.getSubRegionBoxes(required).keySet())
            {
                SubRegionPlacement sub = placement.getRelativeSubRegionPlacement(regionName);
                List<LitematicaSchematic.EntityInfo> infos = schematic.getEntityListForRegion(regionName);

                if (sub == null || ! sub.isEnabled() || sub.ignoreEntities() || infos == null || infos.isEmpty())
                {
                    continue;
                }

                BlockPos regionOffset = PositionUtils.getTransformedBlockPos(sub.getPos(), mainMirror, mainRotation);
                double offX = regionOffset.getX() + origin.getX();
                double offY = regionOffset.getY() + origin.getY();
                double offZ = regionOffset.getZ() + origin.getZ();

                for (Spec spec : specs(infos, level))
                {
                    Vec3 pos = PositionUtils.getTransformedPosition(spec.posVec(), mainMirror, mainRotation);
                    pos = PositionUtils.getTransformedPosition(pos, sub.getMirror(), sub.getRotation());

                    Vec3 world = pos.add(offX, offY, offZ);
                    int twin = twins.merge(new Spot(spec.type(), world), 1, Integer::sum) - 1;

                    out.add(new Wanted(spec.kind(), spec.type(), world, spec.items(), twin));
                }
            }
        }

        return out;
    }

    /**
     * Учитываемые сущности региона схемы с предметами, которыми они ставятся. Размещение не нужно —
     * хватает любого мира, чтобы создать сущность из данных. Только клиентский поток; результат
     * кешируется по экземпляру списка, его не менять.
     */
    public static List<Spec> specs(List<LitematicaSchematic.EntityInfo> infos, Level level)
    {
        List<Spec> cached = SPECS.get(infos);

        if (cached != null && cached.size() <= infos.size())
        {
            return cached;
        }

        List<Spec> specs = new ArrayList<>();

        for (LitematicaSchematic.EntityInfo info : infos)
        {
            Entity entity;

            try
            {
                // Создаём по исходным данным схемы: нужен только предмет, а позиция и
                // block_pos в исходных данных согласованы — без жалоб «invalid position».
                entity = EntityUtils.createEntityAndPassengersFromData(info.nbt(), level);
            }
            catch (RuntimeException | LinkageError e)
            {
                entity = null;
            }

            Kind kind = entity == null ? null : kind(entity);

            if (kind == null)
            {
                continue;
            }

            List<ItemStack> items = items(entity, kind);

            if (! items.isEmpty())
            {
                specs.add(new Spec(kind, entity.getType(), info.posVec(), items));
            }
        }

        SPECS.put(infos, specs);

        return specs;
    }

    /**
     * Клетки схемы, на блоках которых лежит подушка: то же, что ищет сама игра ({@code Cushion.hasAnchorBelow}) —
     * клетки под низом подушки на глубину в восьмушку, чей контур её касается; только по схеме. Обычно это одна
     * клетка, и часто та же, где сама подушка: кнопка, плита, ковёр, снег, полублок, люк, котёл, воронка.
     */
    public static List<BlockPos> cushionSupports(net.minecraft.world.level.BlockGetter schematic, AABB cushion)
    {
        AABB under = new AABB(cushion.minX, cushion.minY - 0.140625D, cushion.minZ,
                Math.nextDown(cushion.maxX), cushion.minY, Math.nextDown(cushion.maxZ));
        List<BlockPos> out = new ArrayList<>();

        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(under.minX, under.minY, under.minZ),
                BlockPos.containing(under.maxX, under.maxY, under.maxZ)))
        {
            net.minecraft.world.level.block.state.BlockState wanted = schematic.getBlockState(pos);

            if (wanted.isAir())
            {
                continue;
            }

            net.minecraft.world.phys.shapes.VoxelShape shape = wanted.getShape(schematic, pos);

            if (! shape.isEmpty() && shape.bounds().move(pos).intersects(under))
            {
                out.add(pos.immutable());
            }
        }

        return out;
    }

    /**
     * Статусы предметов сущности схемы — или {@code null}, если мира нет. Сверка с миром — по голограмме, без неё —
     * по типу и месту. Найденная в мире сущность — факт на любом расстоянии. «На месте пусто» — факт только в
     * радиусе, где сервер присылает сущности ({@link EntityReach}): дальше него сущностей у клиента нет вовсе, и
     * там отдаём последнюю сверку, сделанную вблизи ({@link EntityMemory}, переживает перезаход).
     *
     * <p>Сущность, которую клиент ещё не видел, — «не хватает» (06.12.2026). Раньше про неё не говорилось ничего,
     * и на сервере, где радиус сущностей без видимых соседей того же типа считается в 12 блоков, подушки и
     * вагонетки новой стройки не попадали ни в HUD, ни в таблицу, ни в подсветку голограммы, пока игрок не подойдёт
     * к каждой вплотную. Поставленная сущность сверяется в момент установки (игрок рядом) и запоминается —
     * издалека она по-прежнему не «пропущена» (жалоба 16.11.2026).
     */
    public static @Nullable List<Status> verdict(net.minecraft.client.Minecraft mc, @Nullable WorldSchematic world, Wanted wanted)
    {
        if (mc.level == null)
        {
            return null;
        }

        // «Пусто» — факт, только когда чанк клиента загружен: сразу после входа или телепорта игрок уже «в радиусе»,
        // а чанка с его сущностями у клиента ещё нет
        boolean known = EntityReach.known(mc, wanted.type(), wanted.pos())
                && fi.dy.masa.litematica.util.WorldUtils.isClientChunkLoaded(mc.level,
                        net.minecraft.util.Mth.floor(wanted.pos().x) >> 4, net.minecraft.util.Mth.floor(wanted.pos().z) >> 4);
        Entity ghost = ghost(world, wanted);
        Match match = ghost != null ? match(mc.level, ghost) : matchApprox(mc.level, wanted);
        List<Status> statuses = match.statuses();

        if (known || match.real() != null)
        {
            // Голограмма могла отстать от схемы (чанк мира схемы перестраивается): такая сверка — не про эту сущность
            if (statuses.size() == wanted.items().size())
            {
                // Без голограммы сверяются только тип и место: «нашлась» — ответ приблизительный (цвет, поворот и
                // содержимое не сверены), точную запись он не затирает. «Не нашлась» — точно и без голограммы
                EntityMemory.put(mc, wanted, statuses, ghost != null || match.real() == null);
            }

            return statuses;
        }

        return counted(mc, wanted);
    }

    /**
     * Сущность, с которой сейчас свериться нельзя (дальше радиуса сущностей сервера, чанка у клиента нет или это
     * снимок Bobby без сущностей): последняя сверка вблизи, без неё — «не хватает». То же правило, что у блоков
     * чанка без кэша проверки.
     */
    public static List<Status> counted(net.minecraft.client.Minecraft mc, Wanted wanted)
    {
        List<Status> seen = EntityMemory.get(mc, wanted);

        return seen != null ? seen : all(wanted.items().size(), Status.MISSING);
    }

    /**
     * «Только блоки из инвентаря»: голограмму сущности не показывать и не подсвечивать — предметов, которыми она
     * ставится, у игрока нет. Те же правила, что у блоков ({@link com.aell.layerlist.ghost.InventoryGhosts}).
     */
    public static boolean hiddenByInventory(Entity ghost)
    {
        if (! com.aell.layerlist.ghost.InventoryGhosts.active())
        {
            return false;
        }

        Kind kind = kind(ghost);

        return kind != null && com.aell.layerlist.ghost.InventoryGhosts.hidesItems(items(ghost, kind));
    }

    /**
     * Party: сущность схемы закреплена за другим участником — её голограмму не показывать, не подсвечивать и не
     * ставить ({@link com.aell.layerlist.ghost.PartyGhosts}). Клетка и предмет — те же, что у счёта.
     */
    public static boolean hiddenByParty(Entity ghost)
    {
        if (! com.aell.layerlist.ghost.PartyGhosts.active())
        {
            return false;
        }

        Kind kind = kind(ghost);

        return kind != null && com.aell.layerlist.ghost.PartyGhosts.hidesEntity(items(ghost, kind),
                BlockPos.containing(ghost.position()));
    }

    /** Голограмма этой сущности в мире схемы — с точными поворотом, цветом и содержимым. */
    public static @Nullable Entity ghost(@Nullable WorldSchematic world, Wanted wanted)
    {
        if (world == null)
        {
            return null;
        }

        Entity best = null;
        double bestDistance = 1.0D;
        List<Entity> same = new ArrayList<>();

        for (Entity entity : world.getEntities((Entity) null, new AABB(wanted.pos(), wanted.pos()).inflate(1.0D),
                entity -> entity.getType() == wanted.type()))
        {
            // Пока чанк мира схемы ещё перестраивается в фоне после отключения/включения содержимого рамки,
            // старая голограмма рамки не сходится с текущим набором предметов wanted
            if (entity instanceof ItemFrame frame && (! frame.getItem().isEmpty()) != (wanted.items().size() > 1))
            {
                continue;
            }

            double distance = entity.position().distanceToSqr(wanted.pos());

            if (distance < SAME_SPOT)
            {
                same.add(entity);
            }

            if (distance < bestDistance)
            {
                best = entity;
                bestDistance = distance;
            }
        }

        // Несколько голограмм в одной точке — каждой сущности схемы своя
        if (same.size() > 1)
        {
            same.sort(Comparator.comparingInt(Entity::getId));
            return same.get(Math.min(wanted.twin(), same.size() - 1));
        }

        return best;
    }

    /**
     * Сверка без голограммы — чанк мира схемы ещё не собран: есть ли рядом сущность того же
     * типа. Цвет, содержимое и поворот без голограммы не сравнить, поэтому найденная — «на месте».
     */
    public static Match matchApprox(Level world, Wanted wanted)
    {
        Vec3 at = wanted.pos();
        // Второй в той же точке нужна вторая найденная
        int skip = wanted.twin();

        for (Entity entity : world.getEntities((Entity) null, new AABB(at, at).inflate(0.75D),
                entity -> entity.getType() == wanted.type() && ! entity.isRemoved()))
        {
            Vec3 pos = entity.position();
            double dx = pos.x - at.x;
            double dz = pos.z - at.z;

            if (dx * dx + dz * dz <= 0.6D * 0.6D && Math.abs(pos.y - at.y) <= 0.75D && skip-- <= 0)
            {
                return new Match(entity, all(wanted.items().size(), Status.OK));
            }
        }

        return new Match(null, all(wanted.items().size(), Status.MISSING));
    }

    /** Сверка с миром по голограмме из мира схемы: тип, место, поворот, цвет, содержимое. */
    public static Match match(Level world, Entity reference)
    {
        Kind kind = kind(reference);

        if (kind == null)
        {
            return new Match(null, List.of());
        }

        List<ItemStack> wanted = items(reference, kind);
        Entity real = findReal(world, reference, kind);

        if (real == null)
        {
            return new Match(null, all(wanted.size(), Status.MISSING));
        }

        List<Status> statuses = new ArrayList<>(all(wanted.size(), Status.OK));

        switch (kind)
        {
            case ARMOR_STAND ->
            {
                if (standYaw(real.getYRot()) != standYaw(reference.getYRot()))
                {
                    statuses.set(0, Status.MISMATCH);
                }
            }
            case CUSHION ->
            {
                Cushion want = (Cushion) reference;
                Cushion have = (Cushion) real;

                if (want.getColor() != have.getColor()
                        || Direction.fromYRot(want.getYRot()) != Direction.fromYRot(have.getYRot()))
                {
                    statuses.set(0, Status.MISMATCH);
                }
            }
            case ITEM_FRAME ->
            {
                ItemFrame want = (ItemFrame) reference;
                ItemFrame have = (ItemFrame) real;

                if (wanted.size() > 1)
                {
                    if (have.getItem().isEmpty())
                    {
                        statuses.set(1, Status.MISSING);
                    }
                    else if (! sameContent(have.getItem(), want.getItem())
                            || have.getRotation() != want.getRotation())
                    {
                        statuses.set(1, Status.MISMATCH);
                    }
                }
                else if (! have.getItem().isEmpty())
                {
                    // Рамка по схеме пустая, а в мире в ней что-то лежит
                    statuses.set(0, Status.MISMATCH);
                }
            }
            case PAINTING ->
            {
                if (! ((Painting) real).getVariant().equals(((Painting) reference).getVariant()))
                {
                    statuses.set(0, Status.MISMATCH);
                }
            }
            default ->
            {
            }
        }

        return new Match(real, statuses);
    }

    /**
     * Тот ли предмет в рамке: кроме узоров и черепков — ещё номер карты, зелье и чары. Иначе стена из карт собиралась бы
     * из первых попавшихся и считалась готовой.
     */
    public static boolean sameContent(ItemStack stack, ItemStack wanted)
    {
        return ItemData.same(stack, wanted)
                && java.util.Objects.equals(stack.get(DataComponents.MAP_ID), wanted.get(DataComponents.MAP_ID))
                && java.util.Objects.equals(stack.get(DataComponents.POTION_CONTENTS), wanted.get(DataComponents.POTION_CONTENTS))
                && java.util.Objects.equals(enchantments(stack), enchantments(wanted));
    }

    private static List<ItemEnchantments> enchantments(ItemStack stack)
    {
        return List.of(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY),
                stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY));
    }

    /** Поворот стойки для брони, как его даёт предмет: шаг 45°. */
    public static int standYaw(float yaw)
    {
        return Math.floorMod(Mth.floor((Mth.wrapDegrees(yaw) + 22.5F) / 45.0F), 8);
    }

    /**
     * Сущность того же типа в мире на месте голограммы. Прикреплённые к блоку (рамка,
     * картина) — на той же клетке той же гранью; подушка — ровно на месте: она не падает
     * и не сдвигается, и на краю котла вместо его дна это уже не она; остальные — рядом:
     * стойка падает на плиту, вагонетка садится на рельс, точного совпадения ждать нельзя.
     * Одна настоящая сущность достаётся только одной голограмме ({@link #share}).
     */
    private static @Nullable Entity findReal(Level world, Entity reference, Kind kind)
    {
        if (kind == Kind.ITEM_FRAME || kind == Kind.PAINTING)
        {
            var want = (net.minecraft.world.entity.decoration.HangingEntity) reference;

            for (Entity entity : world.getEntities((Entity) null, reference.getBoundingBox().inflate(0.75D),
                    entity -> entity.getType() == reference.getType() && ! entity.isRemoved()))
            {
                var have = (net.minecraft.world.entity.decoration.HangingEntity) entity;

                if (have.getDirection() == want.getDirection()
                        && have.getBoundingBox().getCenter().distanceToSqr(want.getBoundingBox().getCenter()) <= 0.01D)
                {
                    return entity;
                }
            }

            return null;
        }

        List<Entity> near = fitting(world, reference, kind);

        return near.isEmpty() ? null : share(world, reference, kind, near);
    }

    /** Сущности того же типа в {@code level}, что годятся в пару к {@code around} по месту. */
    private static List<Entity> fitting(Level level, Entity around, Kind kind)
    {
        return level.getEntities((Entity) null, around.getBoundingBox().inflate(0.75D),
                entity -> entity.getType() == around.getType() && ! entity.isRemoved() && fits(around, entity, kind));
    }

    private static boolean fits(Entity a, Entity b, Kind kind)
    {
        double across = kind == Kind.CUSHION ? 0.05D : 0.35D;
        double up = kind == Kind.CUSHION ? 0.05D : 0.75D;
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();

        return dx * dx + dz * dz <= across * across && Math.abs(a.getY() - b.getY()) <= up;
    }

    private record Pair(Entity ghost, Entity real, boolean turned, double distance) {}

    /**
     * Настоящие сущности, поделённые между соседними голограммами один к одному: без этого одна поставленная стойка
     * закрывала все, что стоят в схеме вплотную. Берутся все связанные соседством голограммы и сущности, поэтому
     * раздел один и тот же, с какой из голограмм ни начни: сначала пары с совпавшим поворотом стойки, потом ближние.
     */
    private static @Nullable Entity share(Level world, Entity reference, Kind kind, List<Entity> near)
    {
        Level schematic = reference.level();
        List<Entity> ghosts = new ArrayList<>();
        List<Entity> reals = new ArrayList<>();
        ghosts.add(reference);

        for (int i = 0; i < ghosts.size(); ++i)
        {
            for (Entity real : i == 0 ? near : fitting(world, ghosts.get(i), kind))
            {
                if (reals.contains(real))
                {
                    continue;
                }

                reals.add(real);

                for (Entity ghost : fitting(schematic, real, kind))
                {
                    if (! ghosts.contains(ghost))
                    {
                        ghosts.add(ghost);
                    }
                }
            }
        }

        if (ghosts.size() == 1)
        {
            return Collections.min(near, Comparator.comparingDouble(real -> real.position().distanceToSqr(reference.position())));
        }

        List<Pair> pairs = new ArrayList<>();

        for (Entity ghost : ghosts)
        {
            for (Entity real : reals)
            {
                if (fits(ghost, real, kind))
                {
                    boolean turned = kind == Kind.ARMOR_STAND && standYaw(real.getYRot()) != standYaw(ghost.getYRot());
                    pairs.add(new Pair(ghost, real, turned, real.position().distanceToSqr(ghost.position())));
                }
            }
        }

        pairs.sort(Comparator.comparing(Pair::turned).thenComparingDouble(Pair::distance)
                .thenComparingInt(pair -> pair.ghost().getId()).thenComparingInt(pair -> pair.real().getId()));
        // Два набора: id голограмм и настоящих сущностей из разных миров совпадают, а равенство у них по id
        Set<Entity> paired = new HashSet<>();
        Set<Entity> taken = new HashSet<>();

        for (Pair pair : pairs)
        {
            if (paired.contains(pair.ghost()) || taken.contains(pair.real()))
            {
                continue;
            }

            if (pair.ghost() == reference)
            {
                return pair.real();
            }

            paired.add(pair.ghost());
            taken.add(pair.real());
        }

        return null;
    }

    private static List<Status> all(int size, Status status)
    {
        List<Status> out = new ArrayList<>(size);

        for (int i = 0; i < size; ++i)
        {
            out.add(status);
        }

        return out;
    }
}
