package com.aell.layerlist.party;

import com.aell.layerlist.core.MaterialRows;
import com.aell.layerlist.easyplace.ItemData;
import com.aell.layerlist.schematics.materials.BlockReplacements;
import com.aell.layerlist.schematics.materials.ItemKeys;
import com.aell.layerlist.schematics.materials.SchematicMaterials;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.container.ILitematicaBlockStatePalette;
import fi.dy.masa.litematica.schematic.container.LitematicaBitArray;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.zip.CRC32;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Клетки схемы по участникам Party (04.12.2026). Каждая клетка заранее закреплена за одним участником, и счёт HUD и
 * «Материалов» у участника идёт только по его клеткам. Доля одна и та же в любом виде — слой, «Считать до Y», вся
 * схема: сумма долей всегда ровно то, что не хватает, и лишних блоков не остаётся (прежняя «доля минус поставлено
 * мной» в режиме одного слоя показывала каждому весь слой — жалоба 04.12). Отошёл напарник — его клетки остаются его.
 *
 * <p>Раздача зависит только от файла схемы и состава — у всех, у кого схема та же (отпечаток сошёлся), она одна и та
 * же, передавать по сети нечего. Клетки одного предмета идут снизу вверх (по высоте всей схемы, затем по имени
 * региона, z, x) и раздаются вперемешку в отношении долей {@link PartySplit}: в каждом слое у каждого — его часть, а по
 * всей схеме — его доля. Клетка схемы — как в файле, без своих замен и отключений ({@link BlockReplacements#original}).
 *
 * <p>Сущности схемы (рамки, стойки…) клеток не имеют: участник у сущности — по её месту в мире и предмету
 * ({@link #entityOwner}), так же у всех, кто строит на одном месте.
 */
@Environment(EnvType.CLIENT)
public final class PartyCells
{
    private static final Logger LOGGER = LoggerFactory.getLogger("layerlist/party");
    /** Номер участника в клетке, где класть нечего (воздух, текущая вода, портал). */
    public static final byte NOBODY = - 1;

    private static final Map<LitematicaSchematic, Slot> SLOTS = new WeakHashMap<>();

    private PartyCells() {}

    /** Раздача одной схемы на один делёж: регион → контейнер, которому она посчитана, и участник каждой клетки. */
    public static final class Owners
    {
        private final Map<String, Region> regions;
        /** CRC32 самой раздачи: одна и та же после перезахода, так что кэш дальних чанков узнаёт свою. */
        private final long stamp;

        private Owners(Map<String, Region> regions, long stamp)
        {
            this.regions = regions;
            this.stamp = stamp;
        }

        /** Участники клеток региона по номеру клетки контейнера; {@code null} — регион с тех пор пересобран. */
        public byte @Nullable [] of(String region, LitematicaBlockStateContainer container)
        {
            Region one = this.regions.get(region);
            return one == null || one.container() != container ? null : one.owners();
        }
    }

    private record Region(LitematicaBlockStateContainer container, byte[] owners) {}

    /**
     * Что считать в этой схеме: чьи клетки ({@code member}) и раздача. {@code signature} — для ключа кэша счёта.
     */
    public record Mine(Owners owners, int member, PartySplit split, String signature)
    {
        public boolean entity(ItemStack item, BlockPos pos)
        {
            return entityOwner(this.split, ItemKeys.of(item.copyWithCount(1)), pos) == this.member;
        }
    }

    private static final class Slot
    {
        private @Nullable PartySplit split;
        private @Nullable Owners ready;
        private boolean pending;
    }

    /**
     * Чьи клетки считать в этой схеме: Party схемы и показанная доля. {@code null} — Party нет, показан весь список
     * или раздача ещё считается (первый вызов её запускает; готовность видна по {@link Parties#revision()}).
     */
    public static @Nullable Mine mine(@Nullable LitematicaSchematic schematic)
    {
        Parties.Applied applied = Parties.applied(schematic);

        if (applied == null || schematic == null)
        {
            return null;
        }

        Owners owners = owners(schematic, applied.split());

        if (owners == null)
        {
            return null;
        }

        String signature = "|pc:" + applied.party().id() + ':' + applied.member() + '/' + applied.split().size() + ':'
                + Long.toHexString(owners.stamp);
        return new Mine(owners, applied.member(), applied.split(), signature);
    }

    private static @Nullable Owners owners(LitematicaSchematic schematic, PartySplit split)
    {
        Slot slot = SLOTS.computeIfAbsent(schematic, key -> new Slot());

        if (slot.split == split && slot.ready != null)
        {
            return slot.ready;
        }

        if (! slot.pending)
        {
            slot.pending = true;
            Minecraft mc = Minecraft.getInstance();
            Job job = new Job(schematic, split);

            CompletableFuture.supplyAsync(job::prepare, mc)
                    .thenApplyAsync(Job::assign, Util.backgroundExecutor())
                    .whenComplete((owners, error) -> mc.execute(() ->
                    {
                        slot.pending = false;

                        if (error != null || owners == null)
                        {
                            LOGGER.warn("Party cells of a schematic were not assigned", error);
                            return;
                        }

                        slot.split = split;
                        slot.ready = owners;
                        Parties.cellsChanged();
                        com.aell.layerlist.core.LayerCountManager.getInstance().markDirty();
                    }));
        }

        // Пока считается новая — годится прежняя раздача того же состава (замена блоков пересчитала основу)
        return slot.ready != null && slot.split != null && slot.split.size() == split.size() ? slot.ready : null;
    }

    /** Схему перечитали («Reload» Litematica): раздача посчитана прежним контейнерам. */
    static void forget(LitematicaSchematic schematic)
    {
        SLOTS.remove(schematic);
    }

    /** Участник сущности: по её клетке в мире и предмету, в отношении долей этого предмета. */
    public static int entityOwner(PartySplit split, String key, BlockPos pos)
    {
        int n = split.size();
        long[] want = new long[n];
        long total = 0L;

        for (int i = 0; i < n; ++i)
        {
            want[i] = split.amount(key, i);
            total += want[i];
        }

        if (total <= 0L)
        {
            java.util.Arrays.fill(want, 1L);
            total = n;
        }

        // Своя смесь битов (как у SplitMix64): одинакова в любой JVM, в отличие от хэшей объектов
        long h = pos.asLong() * 0x9E3779B97F4A7C15L + key.hashCode();
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        double at = (h >>> 11) * 0x1.0p-53 * total;
        double sum = 0.0D;

        for (int i = 0; i < n; ++i)
        {
            sum += want[i];

            if (at < sum)
            {
                return i;
            }
        }

        return n - 1;
    }

    /** Что положить в клетку: ключ предмета строки и сколько его там (двойная плита — 2). */
    private record Item(String key, int count)
    {
        static final Item NONE = new Item("", 0);
    }

    /** Регион, снятый на клиентском потоке. */
    private record Snap(String name, LitematicaBlockStateContainer container, LitematicaBitArray cells, Vec3i size,
                        int offsetY, Item[] byId, Direction[] mateById, Long2ObjectOpenHashMap<Item> byCell,
                        it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap layerCells) {}

    /** Вторая половина без своего предмета и клетка первой: участника она берёт у неё. */
    private record Half(byte[] owners, int index, int first) {}

    /** Одна раздача: снять регионы (клиент) → раздать клетки (фон). */
    private static final class Job
    {
        private final LitematicaSchematic schematic;
        private final PartySplit split;
        private final List<Snap> regions = new ArrayList<>();

        Job(LitematicaSchematic schematic, PartySplit split)
        {
            this.schematic = schematic;
            this.split = split;
        }

        Job prepare()
        {
            Minecraft mc = Minecraft.getInstance();

            if (mc.level == null || mc.player == null)
            {
                throw new IllegalStateException("no world");
            }

            BlockReplacements.ensure(this.schematic);
            RegistryAccess registries = mc.level.registryAccess();
            Map<BlockState, Item> items = new IdentityHashMap<>();
            List<String> names = new ArrayList<>(this.schematic.getAreas().keySet());
            names.sort(null);

            for (String name : names)
            {
                LitematicaBlockStateContainer container = this.schematic.getSubRegionContainer(name);

                if (container == null)
                {
                    continue;
                }

                BlockReplacements.Original original = BlockReplacements.original(this.schematic, name);
                ILitematicaBlockStatePalette palette = container.getPalette();
                int size = Math.max(palette.getPaletteSize(), original == null ? 0 : original.palette().size());
                Item[] byId = new Item[size];
                Direction[] mateById = new Direction[size];

                for (int id = 0; id < size; ++id)
                {
                    BlockState state = original != null ? original.state(palette, id) : palette.getBlockState(id);
                    byId[id] = state == null ? Item.NONE : items.computeIfAbsent(state, s -> itemOf(s, mc));
                    mateById[id] = state == null ? null : mate(state);
                }

                // Клетки, где предмет задают данные блока (узор флага, черепки, голова): ключ — с данными, как в строках
                Long2ObjectOpenHashMap<Item> byCell = new Long2ObjectOpenHashMap<>();
                Map<BlockPos, CompoundData> entities = this.schematic.getBlockEntityMapForRegion(name);
                Vec3i dims = container.getSize();
                it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap layerCells = original == null
                        ? new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap() : original.cells();

                if (entities != null)
                {
                    for (Map.Entry<BlockPos, CompoundData> cell : entities.entrySet())
                    {
                        BlockPos at = cell.getKey();

                        if (at == null || cell.getValue() == null || at.getX() < 0 || at.getY() < 0 || at.getZ() < 0 || at.getX() >= dims.getX()
                                || at.getY() >= dims.getY() || at.getZ() >= dims.getZ())
                        {
                            continue;
                        }

                        long index = ((long) at.getY() * dims.getZ() + at.getZ()) * dims.getX() + at.getX();
                        int id = layerCells.containsKey(index) ? layerCells.get(index) : container.getArray().getAt(index);
                        BlockState state = id >= 0 && id < byId.length
                                ? (original != null ? original.state(palette, id) : palette.getBlockState(id)) : null;

                        if (state == null || ! ItemData.matters(state))
                        {
                            continue;
                        }

                        ItemStack stack = SchematicMaterials.withData(state, cell.getValue(), registries);

                        if (stack != null && com.aell.layerlist.core.DataItems.hasData(stack))
                        {
                            byCell.put(index, new Item(ItemKeys.of(stack.copyWithCount(1)), 1));
                        }
                    }
                }

                BlockPos at = this.schematic.getSubRegionPosition(name);
                this.regions.add(new Snap(name, container, container.getArray(), dims, at == null ? 0 : at.getY(), byId,
                        mateById, byCell, layerCells));
            }

            return this;
        }

        /** Фон: раздать клетки снизу вверх, вперемешку по долям каждого предмета. */
        Owners assign()
        {
            int n = Math.max(1, this.split.size());
            Map<String, long[]> got = new HashMap<>();
            Map<String, long[]> want = new HashMap<>();
            Map<String, Region> out = new HashMap<>();
            List<Half> halves = new ArrayList<>();
            int minY = Integer.MAX_VALUE;
            int maxY = Integer.MIN_VALUE;

            for (Snap region : this.regions)
            {
                long volume = (long) region.size().getX() * region.size().getY() * region.size().getZ();
                byte[] owners = new byte[(int) Math.min(Integer.MAX_VALUE - 8, Math.max(0L, volume))];
                java.util.Arrays.fill(owners, NOBODY);
                out.put(region.name(), new Region(region.container(), owners));
                minY = Math.min(minY, region.offsetY());
                maxY = Math.max(maxY, region.offsetY() + region.size().getY() - 1);
            }

            for (int y = minY; y <= maxY && ! this.regions.isEmpty(); ++y)
            {
                for (Snap region : this.regions)
                {
                    int ly = y - region.offsetY();
                    Vec3i size = region.size();

                    if (ly < 0 || ly >= size.getY())
                    {
                        continue;
                    }

                    byte[] owners = out.get(region.name()).owners();
                    long cellCount = Math.min(region.cells().size(), owners.length);

                    for (int z = 0; z < size.getZ(); ++z)
                    {
                        for (int x = 0; x < size.getX(); ++x)
                        {
                            long index = ((long) ly * size.getZ() + z) * size.getX() + x;

                            if (index >= cellCount)
                            {
                                continue;
                            }

                            Item item = region.byCell().get(index);
                            Direction mate = null;

                            if (item == null)
                            {
                                int id = region.layerCells().containsKey(index) ? region.layerCells().get(index)
                                        : region.cells().getAt(index);
                                boolean known = id >= 0 && id < region.byId().length;
                                item = known ? region.byId()[id] : Item.NONE;
                                mate = known ? region.mateById()[id] : null;
                            }

                            if (item == null || item.count() <= 0)
                            {
                                if (mate != null)
                                {
                                    int fx = x + mate.getStepX();
                                    int fy = ly + mate.getStepY();
                                    int fz = z + mate.getStepZ();

                                    if (fx >= 0 && fy >= 0 && fz >= 0 && fx < size.getX() && fy < size.getY() && fz < size.getZ())
                                    {
                                        long first = ((long) fy * size.getZ() + fz) * size.getX() + fx;

                                        if (first < cellCount)
                                        {
                                            halves.add(new Half(owners, (int) index, (int) first));
                                        }
                                    }
                                }

                                continue;
                            }

                            owners[(int) index] = (byte) this.pick(item, n, got, want);
                        }
                    }
                }
            }

            // После всей раздачи: изголовье и головка поршня бывают в обходе раньше первой половины
            for (Half half : halves)
            {
                half.owners()[half.index()] = half.owners()[half.first()];
            }

            CRC32 crc = new CRC32();

            for (Snap region : this.regions)
            {
                crc.update(region.name().getBytes(StandardCharsets.UTF_8));
                crc.update(out.get(region.name()).owners());
            }

            return new Owners(out, crc.getValue());
        }

        /**
         * Чья клетка: тот, у кого после неё доля по этому предмету отстаёт сильнее всех от «своей части уже
         * розданного» ({@code want[i] · розданное / всего − got[i]}). Так в любом слое у каждого его часть.
         */
        private int pick(Item item, int n, Map<String, long[]> got, Map<String, long[]> want)
        {
            long[] target = want.computeIfAbsent(item.key(), key ->
            {
                long[] amounts = new long[n + 1];
                long total = 0L;

                for (int i = 0; i < n; ++i)
                {
                    amounts[i] = this.split.amount(key, i);
                    total += amounts[i];
                }

                // Предмета нет в делёже (чужой ключ) — поровну
                if (total <= 0L)
                {
                    java.util.Arrays.fill(amounts, 0, n, 1L);
                    total = n;
                }

                amounts[n] = total;
                return amounts;
            });
            long[] have = got.computeIfAbsent(item.key(), key -> new long[n + 1]);
            long dealt = have[n] + item.count();
            double total = target[n];
            int best = 0;
            double bestLag = - Double.MAX_VALUE;

            for (int i = 0; i < n; ++i)
            {
                double lag = target[i] * (dealt / total) - have[i];

                if (lag > bestLag + 1.0E-9)
                {
                    bestLag = lag;
                    best = i;
                }
            }

            have[best] += item.count();
            have[n] = dealt;
            return best;
        }
    }

    /**
     * Где первая половина у клетки, которой Litematica предмета не называет: верх двери и высокого растения,
     * изголовье кровати, головка поршня. {@code null} — клетка сама по себе.
     */
    private static @Nullable Direction mate(BlockState state)
    {
        Block block = state.getBlock();

        if ((block instanceof DoorBlock || block instanceof DoublePlantBlock)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER)
        {
            return Direction.DOWN;
        }

        if (block instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD)
        {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        }

        return block instanceof PistonHeadBlock ? state.getValue(BlockStateProperties.FACING).getOpposite() : null;
    }

    /**
     * Предмет клетки — как в строках списка (через Litematica): ключ и число. Затопленный блок, горшок с растением и
     * котёл — это два предмета, а порядок строк у Litematica идёт по хэшам объектов и у каждого клиента свой. Поэтому
     * берётся предмет самого блока (горшок, котёл), а если его среди строк нет — с наименьшим ключом.
     */
    private static Item itemOf(BlockState state, Minecraft mc)
    {
        if (state.isAir() || state.getBlock() == Blocks.STRUCTURE_VOID)
        {
            return Item.NONE;
        }

        if (state.getBlock() instanceof LightBlock)
        {
            return new Item(ItemKeys.of(ItemData.lightStack(state)), 1);
        }

        try
        {
            Object2IntOpenHashMap<BlockState> one = new Object2IntOpenHashMap<>();
            one.put(state, 1);
            List<MaterialListEntry> list = MaterialRows.build(MaterialRows.Counts.wholeMissing(one),
                    MaterialRows.Counts.empty(), MaterialRows.Counts.empty(), mc.player);

            net.minecraft.world.item.Item own = state.getBlock() instanceof FlowerPotBlock ? Items.FLOWER_POT
                    : state.getBlock() instanceof AbstractCauldronBlock ? Items.CAULDRON : state.getBlock().asItem();
            Item best = null;

            for (MaterialListEntry entry : list)
            {
                if (entry.getCountTotal() > 0 && ! entry.getStack().isEmpty())
                {
                    Item found = new Item(ItemKeys.of(entry.getStack().copyWithCount(1)), entry.getCountTotal());

                    if (entry.getStack().getItem() == own)
                    {
                        return found;
                    }

                    if (best == null || found.key().compareTo(best.key()) < 0)
                    {
                        best = found;
                    }
                }
            }

            if (best != null)
            {
                return best;
            }
        }
        catch (RuntimeException | LinkageError e)
        {
            LOGGER.debug("No item for {}", state, e);
        }

        return Item.NONE;
    }
}
