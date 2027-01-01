package com.aell.layerlist.ghost;

import com.aell.layerlist.party.Parties;
import com.aell.layerlist.party.PartyCells;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.SchematicUtils;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Party (05.12.2026): в мире игрок видит только свою часть схемы. Клетка, закреплённая за другим участником
 * ({@link PartyCells}), не рисуется — ни модель, ни оверлей, прицел и Easy Place проходят её насквозь, проверка
 * Ctrl+B её не отмечает; так же с сущностями схемы. Без этого делёж по клеткам не работал: голограмма показывала
 * всё подряд, игрок ставил «своё число» блоков в чужие клетки, и его клетки оставались в недостаче (жалоба 05.12).
 * Чья доля показана в окне Party, те клетки и видны; «Весь список» — видны все.
 *
 * <p>Раскладка — неизменяемый снимок: строится в клиентском потоке ({@link #onClientTick}), читается из потоков
 * сборки чанков без обращений к размещениям. Клетка мира → клетка контейнера — сдвигом и шагами осей, снятыми с
 * Litematica при сборке снимка (поворот и отражение размещения и подобласти уже в них).
 */
@Environment(EnvType.CLIENT)
public final class PartyGhosts
{
    private static final int CHECK_TICKS = 10;
    private static final int MIN_REFRESH_RADIUS = 34;

    private static volatile Region[] plan = new Region[0];
    private static String signature = "";
    private static long seenRevision = - 1L;
    private static int wait;
    private static volatile int version;

    private PartyGhosts() {}

    /** Область одной подобласти размещения в мире и участники её клеток. */
    private record Region(int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                          int baseX, int baseY, int baseZ, int stepXx, int stepXz, int stepZx, int stepZz, int stepYy,
                          int sizeX, int sizeY, int sizeZ, byte[] owners, int member, PartyCells.Mine mine)
    {
        boolean contains(int x, int y, int z)
        {
            return x >= this.minX && x <= this.maxX && y >= this.minY && y <= this.maxY && z >= this.minZ && z <= this.maxZ;
        }

        /** Участник клетки мира; {@link PartyCells#NOBODY} — класть нечего или клетка вне контейнера. */
        int owner(int x, int y, int z)
        {
            int cx = this.baseX + (x - this.minX) * this.stepXx + (z - this.minZ) * this.stepZx;
            int cy = this.baseY + (y - this.minY) * this.stepYy;
            int cz = this.baseZ + (x - this.minX) * this.stepXz + (z - this.minZ) * this.stepZz;

            if (cx < 0 || cy < 0 || cz < 0 || cx >= this.sizeX || cy >= this.sizeY || cz >= this.sizeZ)
            {
                return PartyCells.NOBODY;
            }

            long index = ((long) cy * this.sizeZ + cz) * this.sizeX + cx;
            return index >= this.owners.length ? PartyCells.NOBODY : this.owners[(int) index];
        }
    }

    /** Есть схема с показанной долей Party — фильтр работает. Любой поток. */
    public static boolean active()
    {
        return plan.length > 0;
    }

    /** Растёт при каждой смене раскладки (доля, состав, сдвиг размещения) — для тех, кто кэширует по ней. */
    public static int version()
    {
        return version;
    }

    /** Клетка мира закреплена за другим участником: её голограмму не показывать. Любой поток. */
    public static boolean hides(BlockPos pos)
    {
        return hides(pos.getX(), pos.getY(), pos.getZ());
    }

    public static boolean hides(int x, int y, int z)
    {
        Region[] regions = plan;

        for (Region region : regions)
        {
            if (! region.contains(x, y, z))
            {
                continue;
            }

            int owner = region.owner(x, y, z);

            // Клетка без предмета в этой подобласти (воздух, текущая вода) — решает другая, если она тут есть
            if (owner != PartyCells.NOBODY)
            {
                return owner != region.member();
            }
        }

        return false;
    }

    /** Сущность схемы (стойка, рамка, подушка) закреплена за другим участником. Клиентский поток. */
    public static boolean hidesEntity(List<ItemStack> items, BlockPos pos)
    {
        Region[] regions = plan;

        if (regions.length == 0 || items.isEmpty())
        {
            return false;
        }

        for (Region region : regions)
        {
            if (region.contains(pos.getX(), pos.getY(), pos.getZ()))
            {
                return ! region.mine().entity(items.get(0), pos);
            }
        }

        return false;
    }

    public static void onClientTick(Minecraft mc)
    {
        if (mc.level == null)
        {
            if (plan.length > 0)
            {
                plan = new Region[0];
                signature = "";
                ++version;
            }

            return;
        }

        // Раздача клеток досчиталась или доля сменилась — сразу; сдвиг и поворот размещений — раз в полсекунды
        if (--wait > 0 && Parties.revision() == seenRevision)
        {
            return;
        }

        wait = CHECK_TICKS;
        seenRevision = Parties.revision();

        List<Region> regions = new ArrayList<>();
        StringBuilder sig = new StringBuilder();

        try
        {
            collect(regions, sig);
        }
        catch (RuntimeException e)
        {
            // Размещения не прочитались — раскладка остаётся прежней до следующей проверки
            return;
        }

        String next = sig.toString();

        if (next.equals(signature))
        {
            return;
        }

        Region[] previous = plan;
        Region[] built = regions.toArray(new Region[0]);
        plan = built;
        signature = next;
        ++version;
        refresh(previous, built);
    }

    private static void collect(List<Region> regions, StringBuilder sig)
    {
        if (Parties.all().isEmpty())
        {
            return;
        }

        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            LitematicaSchematic schematic = placement.getSchematic();

            if (! placement.isEnabled() || schematic == null)
            {
                continue;
            }

            PartyCells.Mine mine = PartyCells.mine(schematic);

            if (mine == null)
            {
                continue;
            }

            for (Map.Entry<String, Box> entry
                    : placement.getSubRegionBoxes(SubRegionPlacement.RequiredEnabled.PLACEMENT_ENABLED).entrySet())
            {
                String name = entry.getKey();
                LitematicaBlockStateContainer container = schematic.getSubRegionContainer(name);
                SubRegionPlacement sub = placement.getRelativeSubRegionPlacement(name);
                BlockPos a = entry.getValue().getPos1();
                BlockPos b = entry.getValue().getPos2();

                if (container == null || sub == null || ! sub.isEnabled() || a == null || b == null)
                {
                    continue;
                }

                byte[] owners = mine.owners().of(name, container);

                if (owners == null)
                {
                    continue;
                }

                int minX = Math.min(a.getX(), b.getX());
                int minY = Math.min(a.getY(), b.getY());
                int minZ = Math.min(a.getZ(), b.getZ());
                int maxX = Math.max(a.getX(), b.getX());
                int maxY = Math.max(a.getY(), b.getY());
                int maxZ = Math.max(a.getZ(), b.getZ());
                BlockPos base = SchematicUtils.getSchematicContainerPositionFromWorldPosition(probe.set(minX, minY, minZ),
                        schematic, name, placement, sub, container);

                if (base == null)
                {
                    continue;
                }

                int stepXx = 0;
                int stepXz = 0;
                int stepZx = 0;
                int stepZz = 0;
                int stepYy = 1;

                if (maxX > minX)
                {
                    BlockPos next = SchematicUtils.getSchematicContainerPositionFromWorldPosition(
                            probe.set(minX + 1, minY, minZ), schematic, name, placement, sub, container);

                    if (next == null)
                    {
                        continue;
                    }

                    stepXx = next.getX() - base.getX();
                    stepXz = next.getZ() - base.getZ();
                }

                if (maxZ > minZ)
                {
                    BlockPos next = SchematicUtils.getSchematicContainerPositionFromWorldPosition(
                            probe.set(minX, minY, minZ + 1), schematic, name, placement, sub, container);

                    if (next == null)
                    {
                        continue;
                    }

                    stepZx = next.getX() - base.getX();
                    stepZz = next.getZ() - base.getZ();
                }

                if (maxY > minY)
                {
                    BlockPos next = SchematicUtils.getSchematicContainerPositionFromWorldPosition(
                            probe.set(minX, minY + 1, minZ), schematic, name, placement, sub, container);

                    if (next == null)
                    {
                        continue;
                    }

                    stepYy = next.getY() - base.getY();
                }

                Vec3i size = container.getSize();
                regions.add(new Region(minX, minY, minZ, maxX, maxY, maxZ, base.getX(), base.getY(), base.getZ(),
                        stepXx, stepXz, stepZx, stepZz, stepYy, size.getX(), size.getY(), size.getZ(), owners,
                        mine.member(), mine));
                sig.append('|').append(System.identityHashCode(owners)).append(':').append(mine.member()).append(':')
                        .append(minX).append(',').append(minY).append(',').append(minZ).append('>')
                        .append(maxX).append(',').append(maxY).append(',').append(maxZ).append(':')
                        .append(base.getX()).append(',').append(base.getY()).append(',').append(base.getZ()).append(':')
                        .append(stepXx).append(stepXz).append(stepZx).append(stepZz).append(stepYy);
            }
        }
    }

    /** Перерисовать голограммы там, где раскладка была или стала: чужие клетки пропали или вернулись. */
    private static void refresh(Region[] previous, Region[] next)
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null)
        {
            return;
        }

        Minecraft mc = Minecraft.getInstance();

        if (mc.player == null)
        {
            return;
        }

        // Мир схем держит чанки только вокруг игрока — их и перебираем (схема может быть в тысячи чанков)
        int radius = Math.max(MIN_REFRESH_RADIUS, mc.options.renderDistance().get() + 2);
        int centerX = mc.player.blockPosition().getX() >> 4;
        int centerZ = mc.player.blockPosition().getZ() >> 4;

        for (int x = centerX - radius; x <= centerX + radius; ++x)
        {
            for (int z = centerZ - radius; z <= centerZ + radius; ++z)
            {
                if ((touches(previous, x, z) || touches(next, x, z)) && world.getChunkSource().hasChunk(x, z))
                {
                    world.scheduleChunkRenders(x, z);
                }
            }
        }
    }

    private static boolean touches(Region[] regions, int chunkX, int chunkZ)
    {
        for (Region region : regions)
        {
            if (chunkX >= region.minX() >> 4 && chunkX <= region.maxX() >> 4
                    && chunkZ >= region.minZ() >> 4 && chunkZ <= region.maxZ() >> 4)
            {
                return true;
            }
        }

        return false;
    }

    private static final java.util.concurrent.atomic.AtomicInteger CULLED = new java.util.concurrent.atomic.AtomicInteger();

    /** Сборка чанка не стала рисовать клетку другого участника (счётчик для стенда). Рабочий поток. */
    public static void countCulled()
    {
        CULLED.incrementAndGet();
    }

    /** Для стенда: сколько клеток сборка чанков пропустила с прошлого вызова. */
    public static int takeCulled()
    {
        return CULLED.getAndSet(0);
    }

    /** Для стенда: сколько подобластей в раскладке. */
    public static int regions()
    {
        return plan.length;
    }

    /** Для стенда: участник клетки мира ({@link PartyCells#NOBODY} — никто или Party нет). */
    public static int ownerAt(@Nullable BlockPos pos)
    {
        if (pos == null)
        {
            return PartyCells.NOBODY;
        }

        for (Region region : plan)
        {
            if (region.contains(pos.getX(), pos.getY(), pos.getZ()))
            {
                int owner = region.owner(pos.getX(), pos.getY(), pos.getZ());

                if (owner != PartyCells.NOBODY)
                {
                    return owner;
                }
            }
        }

        return PartyCells.NOBODY;
    }
}
