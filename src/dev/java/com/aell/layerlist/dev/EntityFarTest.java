package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.EntityMemory;
import com.aell.layerlist.core.EntityReach;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.verify.LayerVerifier;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.WorldUtils;
import fi.dy.masa.malilib.util.LayerMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;

/**
 * Режим {@code entfar} (жалобы 06.12.2026: «подушки не отображаются в HUD», «вагонетки не отображаются в HUD и не
 * учитываются в таблице»). На сервере клиент не знает радиуса, в котором ему присылают сущности, и без видимых
 * сущностей того же типа считает его в 12 блоков — на новой стройке сущности дальше этого не считались недостающими
 * вовсе. Стенд включает «режим сервера» ({@link EntityReach#forceRemote}) и проверяет:
 * <ul>
 *   <li>новая стройка, игрок в 40 блоках, ни одной такой сущности в мире — в списке не хватает всех подушек,
 *       вагонеток и стойки, Ctrl+B их отмечает;</li>
 *   <li>вблизи — то же;</li>
 *   <li>сущности поставлены — «не хватает» ноль;</li>
 *   <li>издалека (сущностей у клиента нет) поставленные по-прежнему не «пропущены» (жалоба 16.11.2026);</li>
 *   <li>память сверок переживает перезаход (файл рядом с кэшем проверки).</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class EntityFarTest implements CovJob
{
    private static final String T = "[entfar] ";
    private static final BlockPos REF = new BlockPos(1500, 100, 200);
    private static final BlockPos TARGET = new BlockPos(1500, 100, 240);
    private static final String[] COLORS = {"red", "blue", "yellow", "white", "green", "orange"};
    private static final String[] CARTS = {"minecart", "chest_minecart", "hopper_minecart"};

    private int stage;
    private com.aell.layerlist.core.SchematicEntities.Wanted probe;
    private long nextAt;
    private int ok;
    private int failed;
    private SchematicPlacement placement;
    private double scalingWas = 1.0D;
    private int rangeWas = -1;
    private boolean remoteWas;

    @Override
    public String name()
    {
        return "entfar (сущности новой стройки издалека на сервере: в списке и в Ctrl+B, память сверок)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        MinecraftServer server = mc.getSingleplayerServer();

        if (server == null || mc.player == null)
        {
            return false;
        }

        for (SchematicPlacement old : new ArrayList<>(DataManager.getSchematicPlacementManager().getAllSchematicsPlacements()))
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(old);
        }

        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        BuildTest.applyProfile("user");
        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);
        LayerListConfigs.COUNT_ENTITIES.setBooleanValue(true);
        LayerListConfigs.VERIFY_ENABLED.setBooleanValue(true);
        Configs.Visuals.RENDER_SCHEMATIC_ENTITIES.setBooleanValue(true);
        this.scalingWas = mc.options.entityDistanceScaling().get();
        this.remoteWas = EntityReach.forceRemote;
        EntityReach.forceRemote = true;
        // Память прошлых прогонов к этой площадке не относится
        EntityMemory.close();
        deleteMemoryFiles();

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "gamerule advance_time false");
            command(server, "gamerule random_tick_speed 0");
            command(server, "time set noon");
            command(server, "weather clear");
            command(server, String.format(Locale.ROOT, "forceload add %d %d %d %d", REF.getX() - 4, REF.getZ() - 4,
                    REF.getX() + 18, TARGET.getZ() + 10));

            for (BlockPos o : new BlockPos[]{REF, TARGET})
            {
                command(server, String.format(Locale.ROOT, "kill @e[type=!player,x=%d,y=%d,z=%d,dx=22,dy=12,dz=14]",
                        o.getX() - 4, o.getY() - 4, o.getZ() - 4));
                command(server, fill(o, -3, -2, -3, 16, -1, 9, "minecraft:stone"));
                command(server, fill(o, -3, 0, -3, 16, 5, 9, "minecraft:air"));
            }

            blocks(server, REF);
            command(server, tp(REF, 6.5D, 4.0D, -2.5D) + facing(REF, 6.5D, 0.0D, 3.0D));
        });

        this.nextAt = Util.getMillis() + 6000L;
        return true;
    }

    @Override
    public boolean waiting()
    {
        return Util.getMillis() < this.nextAt;
    }

    @Override
    public boolean step(Minecraft mc)
    {
        long now = Util.getMillis();

        if (now < this.nextAt || mc.player == null || mc.level == null)
        {
            return false;
        }

        MinecraftServer server = mc.getSingleplayerServer();
        long wait = 1000L;

        switch (this.stage)
        {
            case 0 ->
            {
                server.execute(() -> entities(server, REF));
                // Подушка проверяет опору раз в 100 тиков — ждём дольше
                wait = 8000L;
            }
            case 1 ->
            {
                int cushions = mc.level.getEntitiesOfClass(Cushion.class, area(REF)).size();
                int carts = mc.level.getEntitiesOfClass(AbstractMinecart.class, area(REF)).size();
                int stands = mc.level.getEntitiesOfClass(ArmorStand.class, area(REF)).size();
                this.check("образец: 6 подушек, 3 вагонетки, 1 стойка", cushions == COLORS.length && carts == CARTS.length
                        && stands == 1, "подушек " + cushions + ", вагонеток " + carts + ", стоек " + stands);

                AreaSelection area = new AreaSelection();
                area.setName("dev-entfar");
                area.addSubRegionBox(new Box(REF.offset(-1, -1, -1), REF.offset(13, 2, 6), "main"), false);
                area.setExplicitOrigin(REF.offset(-1, -1, -1));
                LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area,
                        new LitematicaSchematic.SchematicSaveInfo(false, false, false, false), "dev", CovOut::log);

                if (schematic == null)
                {
                    CovOut.log(T + "образец не снялся");
                    return true;
                }

                // Новая стройка: ни одной такой сущности в мире — на сервере радиус сущностей тогда считается наименьшим
                server.execute(() -> {
                    command(server, String.format(Locale.ROOT, "kill @e[type=!player,x=%d,y=%d,z=%d,dx=22,dy=12,dz=14]",
                            REF.getX() - 4, REF.getY() - 4, REF.getZ() - 4));
                    command(server, fill(REF, -3, 0, -3, 16, 5, 9, "minecraft:air"));
                });
                this.placement = SchematicPlacement.createFor(schematic, TARGET.offset(-1, -1, -1), "dev-entfar", true, true);
                DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                wait = 7000L;
            }
            case 2, 5, 8, 11, 14 ->
            {
                LayerCountManager.getInstance().markDirty();

                if (! LayerVerifier.getInstance().isHighlighting())
                {
                    LayerVerifier.getInstance().toggle();
                }

                wait = 5000L;
            }
            case 3 ->
            {
                int seen = seen(mc);
                double reach = EntityReach.range(mc, EntityTypes.CUSHION);
                double distance = Math.abs(mc.player.getZ() - (TARGET.getZ() + 2.5D));
                boolean loaded = WorldUtils.isClientChunkLoaded(mc.level, TARGET.getX() >> 4, TARGET.getZ() >> 4);
                CovOut.log(T + "новая стройка: до площадки " + (int) distance + " бл., радиус сущностей «как на сервере» "
                        + reach + ", сущностей у клиента " + seen + ", чанк загружен " + loaded);
                this.check("условия опыта: чанк есть, сущностей нет, площадка дальше радиуса",
                        loaded && seen == 0 && distance > reach, "");
                this.expectMissing("новая стройка издалека", COLORS.length, 1, 1);
                int marks = marks();
                this.check("новая стройка издалека: Ctrl+B отмечает все 10 сущностей", marks == COLORS.length + CARTS.length + 1,
                        "рамок " + marks);
                shot(mc, "entfar-new-far");
                server.execute(() -> command(server, tp(TARGET, 6.5D, 3.0D, -3.5D) + facing(TARGET, 6.5D, 0.0D, 2.0D)));
                wait = 6000L;
            }
            case 4, 7, 10, 13 ->
            {
                // Перенос/смена мира — дать чанкам и сущностям доехать
                wait = 1500L;
            }
            case 6 ->
            {
                this.expectMissing("новая стройка вблизи", COLORS.length, 1, 1);
                shot(mc, "entfar-new-near");
                server.execute(() -> {
                    blocks(server, TARGET);
                    entities(server, TARGET);
                });
                wait = 8000L;
            }
            case 9 ->
            {
                this.expectMissing("поставлено, вблизи", 0, 0, 0);
                int marks = marks();
                this.check("поставлено, вблизи: рамок Ctrl+B у сущностей нет", marks == 0, "рамок " + marks);
                shot(mc, "entfar-placed-near");
                // Радиус сущностей вдвое меньше — и встаём за ним, но в загруженных чанках
                this.rangeWas = LayerListConfigs.VERIFY_DRAW_RANGE.getIntegerValue();
                LayerListConfigs.VERIFY_DRAW_RANGE.setIntegerValue(LayerListConfigs.VERIFY_DRAW_RANGE.getMaxIntegerValue());
                mc.options.entityDistanceScaling().set(0.5D);
                double range = Math.max(EntityTypes.CUSHION.clientTrackingRange(), Math.max(
                        EntityTypes.MINECART.clientTrackingRange(), EntityTypes.ARMOR_STAND.clientTrackingRange())) * 16.0D * 0.5D;
                CovOut.log(T + "радиус сущностей у сервера " + range + ", дальность чанков " + mc.options.getEffectiveRenderDistance());
                server.execute(() -> command(server, tp(TARGET, 6.5D - range - 24.0D, 6.0D, 2.5D)
                        + String.format(Locale.ROOT, " facing %d %d %d", TARGET.getX() + 6, TARGET.getY(), TARGET.getZ() + 2)));
                wait = 9000L;
            }
            case 12 ->
            {
                int seen = seen(mc);
                boolean loaded = WorldUtils.isClientChunkLoaded(mc.level, TARGET.getX() >> 4, TARGET.getZ() >> 4);
                CovOut.log(T + "издалека: игрок " + mc.player.position() + ", чанк площадки загружен " + loaded
                        + ", сущностей площадки у клиента " + seen);
                this.check("издалека: условия опыта (чанк есть, сущностей у клиента нет)", loaded && seen == 0, "");
                this.expectMissing("поставлено, издалека", 0, 0, 0);
                int marks = marks();
                this.check("поставлено, издалека: рамок Ctrl+B у сущностей нет", marks == 0, "рамок " + marks);
                shot(mc, "entfar-placed-far");
                // «Перезаход»: память записана на диск и забыта — следующий счёт читает её из файла
                EntityMemory.close();
                this.check("память сверок записана в файл", memoryFiles() > 0, "файлов " + memoryFiles());
                wait = 1000L;
            }
            case 15 ->
            {
                int seen = seen(mc);
                this.check("после перезахода: условия опыта (сущностей у клиента нет)", seen == 0, "видно " + seen);
                this.expectMissing("поставлено, издалека, после перезахода", 0, 0, 0);
                int marks = marks();
                this.check("после перезахода: рамок Ctrl+B у сущностей нет", marks == 0, "рамок " + marks);

                // Правила памяти сверок на пробной записи в стороне от площадки
                var ok = List.of(com.aell.layerlist.core.SchematicEntities.Status.OK);
                var missing = List.of(com.aell.layerlist.core.SchematicEntities.Status.MISSING);
                var mismatch = List.of(com.aell.layerlist.core.SchematicEntities.Status.MISMATCH);
                this.probe = new com.aell.layerlist.core.SchematicEntities.Wanted(
                        com.aell.layerlist.core.SchematicEntities.Kind.ARMOR_STAND, EntityTypes.ARMOR_STAND,
                        new net.minecraft.world.phys.Vec3(REF.getX() + 0.5D, REF.getY() + 60.0D, REF.getZ() + 0.5D),
                        List.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARMOR_STAND)));
                EntityMemory.put(mc, this.probe, mismatch, true);
                EntityMemory.put(mc, this.probe, ok, false);
                this.check("память: приблизительное «на месте» не затирает точное «не то»",
                        mismatch.equals(EntityMemory.get(mc, this.probe)), String.valueOf(EntityMemory.get(mc, this.probe)));
                EntityMemory.put(mc, this.probe, ok, true);
                this.check("память: точная сверка записана", ok.equals(EntityMemory.get(mc, this.probe)), "");
                EntityMemory.put(mc, this.probe, missing, true);
                this.check("память: «пропало» с первой сверки не пишется (сущности приходят позже чанка)",
                        ok.equals(EntityMemory.get(mc, this.probe)), String.valueOf(EntityMemory.get(mc, this.probe)));
                wait = 1400L;
            }
            case 16 ->
            {
                var missing = List.of(com.aell.layerlist.core.SchematicEntities.Status.MISSING);
                EntityMemory.put(mc, this.probe, missing, true);
                this.check("память: «пропало» записано после повторной сверки через секунду",
                        missing.equals(EntityMemory.get(mc, this.probe)), String.valueOf(EntityMemory.get(mc, this.probe)));
                wait = 500L;
            }
            default ->
            {
                return true;
            }
        }

        ++this.stage;
        this.nextAt = now + wait;
        return false;
    }

    /** В списке не хватает: подушек всего, каждой вагонетки и стоек — по столько. */
    private void expectMissing(String when, int cushions, int eachCart, int stands)
    {
        Map<String, Integer> missing = new LinkedHashMap<>();
        Map<String, Integer> total = new LinkedHashMap<>();

        for (MaterialListEntry entry : LayerCountManager.getInstance().getAllEntries())
        {
            String id = BuiltInRegistries.ITEM.getKey(entry.getStack().getItem()).getPath();
            String key = id.endsWith("_cushion") ? "cushion" : id;
            missing.merge(key, (int) entry.getCountMissing(), Integer::sum);
            total.merge(key, (int) entry.getCountTotal(), Integer::sum);
        }

        CovOut.log(T + when + ": всего " + total + ", не хватает " + missing);
        this.check(when + ": подушки всего " + COLORS.length + ", не хватает " + cushions,
                total.getOrDefault("cushion", 0) == COLORS.length && missing.getOrDefault("cushion", 0) == cushions,
                "всего " + total.getOrDefault("cushion", 0) + ", не хватает " + missing.getOrDefault("cushion", 0));

        for (String cart : CARTS)
        {
            this.check(when + ": " + cart + " всего 1, не хватает " + eachCart,
                    total.getOrDefault(cart, 0) == 1 && missing.getOrDefault(cart, 0) == eachCart,
                    "всего " + total.getOrDefault(cart, 0) + ", не хватает " + missing.getOrDefault(cart, 0));
        }

        this.check(when + ": стойка всего 1, не хватает " + stands,
                total.getOrDefault("armor_stand", 0) == 1 && missing.getOrDefault("armor_stand", 0) == stands,
                "всего " + total.getOrDefault("armor_stand", 0) + ", не хватает " + missing.getOrDefault("armor_stand", 0));
    }

    /** Подушки, вагонетки и стойки площадки, которые сейчас есть у клиента. */
    private static int seen(Minecraft mc)
    {
        int count = 0;

        for (Entity entity : mc.level.entitiesForRendering())
        {
            if ((entity instanceof Cushion || entity instanceof AbstractMinecart || entity instanceof ArmorStand)
                    && ! entity.isRemoved())
            {
                ++count;
            }
        }

        return count;
    }

    private static int marks()
    {
        AABB area = area(TARGET);

        return (int) LayerVerifier.getInstance().getEntityMarks().stream()
                .filter(m -> area.contains(m.box().getCenter())).count();
    }

    private static AABB area(BlockPos o)
    {
        return new AABB(o.getX() - 2.0D, o.getY() - 1.0D, o.getZ() - 2.0D, o.getX() + 15.0D, o.getY() + 4.0D, o.getZ() + 8.0D);
    }

    /** Опоры площадки: плиты под подушками и рельсы под вагонетками. */
    private static void blocks(MinecraftServer server, BlockPos o)
    {
        for (int i = 0; i < COLORS.length; ++i)
        {
            command(server, String.format(Locale.ROOT, "setblock %d %d %d minecraft:smooth_stone_slab[type=bottom]",
                    o.getX() + i * 2, o.getY(), o.getZ()));
        }

        command(server, fill(o, 0, 0, 4, 6, 0, 4, "minecraft:rail[shape=east_west]"));
    }

    private static void entities(MinecraftServer server, BlockPos o)
    {
        for (int i = 0; i < COLORS.length; ++i)
        {
            int x = o.getX() + i * 2;
            command(server, String.format(Locale.ROOT,
                    "summon minecraft:cushion %.4f %.4f %.4f {color:\"%s\",Rotation:[0f,0f],block_pos:[I;%d,%d,%d]}",
                    x + 0.5D, o.getY() + 0.5D, o.getZ() + 0.5D, COLORS[i], x, o.getY(), o.getZ()));
        }

        for (int i = 0; i < CARTS.length; ++i)
        {
            command(server, String.format(Locale.ROOT, "summon minecraft:%s %.4f %.4f %.4f", CARTS[i],
                    o.getX() + 1.5D + i * 2, o.getY() + 0.0625D, o.getZ() + 4.5D));
        }

        command(server, String.format(Locale.ROOT, "summon minecraft:armor_stand %.4f %.4f %.4f {Rotation:[0f,0f]}",
                o.getX() + 10.5D, (double) o.getY(), o.getZ() + 2.5D));
    }

    private static Path memoryDir()
    {
        return FabricLoader.getInstance().getConfigDir().resolve("layerlist").resolve("verify-cache");
    }

    private static int memoryFiles()
    {
        try (Stream<Path> files = Files.list(memoryDir()))
        {
            return (int) files.filter(file -> file.getFileName().toString().endsWith("-entities.nbt")).count();
        }
        catch (Exception e)
        {
            return 0;
        }
    }

    static void deleteMemoryFiles()
    {
        try (Stream<Path> files = Files.list(memoryDir()))
        {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith("-entities.nbt")).toList())
            {
                Files.deleteIfExists(file);
            }
        }
        catch (Exception e)
        {
            // папки ещё нет — нечего стирать
        }
    }

    private static String tp(BlockPos o, double x, double y, double z)
    {
        return String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", o.getX() + x, o.getY() + y, o.getZ() + z);
    }

    private static String facing(BlockPos o, double x, double y, double z)
    {
        return String.format(Locale.ROOT, " facing %.2f %.2f %.2f", o.getX() + x, o.getY() + y, o.getZ() + z);
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    private static void shot(Minecraft mc, String name)
    {
        CovOut.log(T + "снимок " + name);
        Screenshot.grab(mc, false);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log(T + (ok ? "OK   " : "FAIL ") + what + (ok || detail == null || detail.isEmpty() ? "" : " — " + detail));
        this.ok += ok ? 1 : 0;
        this.failed += ok ? 0 : 1;
    }

    private static void command(MinecraftServer server, String command)
    {
        try
        {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
        }
        catch (RuntimeException e)
        {
            CovOut.log(T + "команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        Minecraft.getInstance().options.entityDistanceScaling().set(this.scalingWas);
        EntityReach.forceRemote = this.remoteWas;

        if (this.rangeWas >= 0)
        {
            LayerListConfigs.VERIFY_DRAW_RANGE.setIntegerValue(this.rangeWas);
        }

        LayerListConfigs.GHOST_INVENTORY_ONLY.setBooleanValue(false);
        BuildTest.resetProfile();

        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }

        if (LayerVerifier.getInstance().isHighlighting())
        {
            LayerVerifier.getInstance().toggle();
        }

        CovOut.log(T + "итог: OK " + this.ok + ", FAIL " + this.failed);
    }
}
