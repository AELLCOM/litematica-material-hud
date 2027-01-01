package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.core.SchematicEntities;
import com.aell.layerlist.party.Parties;
import com.aell.layerlist.party.Party;
import com.aell.layerlist.party.PartyCells;
import com.aell.layerlist.schematics.materials.ItemKeys;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.data.SchematicHolder;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.util.LayerMode;
import fi.dy.masa.malilib.util.position.LayerRange;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;

/**
 * Режим {@code partycushion} (10.12.2026): жалоба «подушки не считаются в HUD» на схеме пользователя «VS озёра домики 2»
 * (56 подушек, область с отрицательной высотой) с Party на двоих и сеткой Zone Focus 2×2. Схема — копия файла
 * пользователя {@code run/schematics/ozera2.litematic}, размещение — на его координатах. Только замер: что HUD
 * показывает по подушкам без Party и зон, с Party, с зоной, с зоной и Party, в одном слое.
 */
@Environment(EnvType.CLIENT)
public final class PartyCushionTest implements CovJob
{
    private static final String TAG = "[partycushion] ";
    private static final String ZM = "com.aell.zonefocus.zone.ZoneManager";
    private static final String CFG = "com.aell.zonefocus.config.ZoneFocusConfigs";
    private static final BlockPos ORIGIN = new BlockPos(-4777, 114, -4950);
    private static final String FRIEND = "Tester_42";
    private static final String ID = "cushion1";
    /** Зона №2 сетки 2×2 у пользователя (Y, затем Z, затем X): восточная половина по X, северная по Z. */
    private static final int ZX1 = -4810, ZX2 = -4690, ZZ1 = -5040, ZZ2 = -4985;

    private int stage;
    private long nextAt;
    private long deadline;
    private boolean failed;
    private boolean zf;
    private boolean hudWas;
    private LitematicaSchematic schematic;
    private SchematicPlacement placement;

    @Override
    public String name()
    {
        return "partycushion (подушки схемы пользователя в HUD: Party + Zone Focus + слой)";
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

        this.zf = FabricLoader.getInstance().isModLoaded("zonefocus");
        CovOut.log(TAG + "Zone Focus: " + FabricLoader.getInstance().getModContainer("zonefocus")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("нет"));
        this.zfClear();
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        Parties.TestHooks.clear();
        this.hudWas = LayerListConfigs.HUD_ENABLED;
        LayerListConfigs.HUD_ENABLED = true;
        LayerListConfigs.USE_STOCK.setBooleanValue(false);
        LayerListConfigs.MATERIAL_CUTOFF.setBooleanValue(false);
        LayerListConfigs.ONLY_MISSING.setBooleanValue(true);
        LayerListConfigs.COUNT_ENTITIES.setBooleanValue(true);

        server.execute(() -> {
            command(server, "gamemode spectator @a");
            command(server, "forceload add -4932 -5040 -4690 -4930");
            command(server, "tp @a -4750 140 -5000 0 60");
        });

        this.nextAt = Util.getMillis() + 5000L;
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

        long wait = 6000L;

        try
        {
            switch (this.stage)
            {
                case 0 ->
                {
                    Path path = FabricLoader.getInstance().getGameDir().resolve("schematics").resolve("ozera2.litematic");
                    this.schematic = SchematicHolder.getInstance().getOrLoad(path);

                    if (this.schematic == null)
                    {
                        this.check("схема загрузилась", false, path.toString());
                        return true;
                    }

                    this.placement = SchematicPlacement.createFor(this.schematic, ORIGIN, "VS озёра домики 2", true, true);
                    DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                    Parties.base(this.schematic);
                    LayerCountManager.getInstance().markDirty();
                    this.deadline = now + 90000L;
                    wait = 8000L;
                }
                case 1 ->
                {
                    Parties.Base base = Parties.base(this.schematic);

                    if (base == null && now < this.deadline)
                    {
                        this.nextAt = now + 2000L;
                        return false;
                    }

                    List<SchematicEntities.Wanted> wanted = this.cushions();
                    this.check("в схеме 56 подушек (по данным схемы)", wanted.size() == 56, String.valueOf(wanted.size()));
                    this.check("отпечаток списка как у Party пользователя (716ea1c6)",
                            base != null && "716ea1c6".equals(base.fingerprint()), base == null ? "нет основы" : base.fingerprint());
                    this.report("1. без Party и без зон");
                    this.check("без Party и зон: в HUD все 56 подушек", this.hudCushions() == 56, String.valueOf(this.hudCushions()));

                    if (base != null)
                    {
                        Parties.put(new Party(ID, "VS озёра домики 2", List.of(Parties.self(), FRIEND), base.fingerprint(), true,
                                Party.VIEW_MINE, "", "", Util.getMillis()));
                    }

                    LayerCountManager.getInstance().markDirty();
                    wait = 10000L;
                }
                case 2 ->
                {
                    int mine = this.expected(false);
                    this.report("2. Party, моя доля, без зон");
                    this.check("Party: в HUD мои подушки по раздаче", this.hudCushions() == mine,
                            this.hudCushions() + " / ожидалось " + mine);

                    if (this.zf)
                    {
                        this.zfConfig("COUNT_BY_ZONE", true);
                        this.zfConfig("AUTO_ZONE_BY_POSITION", false);
                        this.zfConfig("AUTO_NEXT_WHEN_DONE", false);
                        Object zm = zm();
                        call(zm, "splitGrid", this.zfPlacement(), 2, 1, 2);
                        call(zm, "setActiveIndex", 1);
                    }

                    LayerCountManager.getInstance().markDirty();
                    wait = 8000L;
                }
                case 3 ->
                {
                    int mineZone = this.expected(true);
                    this.report("3. Party + зона №2");
                    this.check("Party + зона №2: в HUD мои подушки зоны", this.hudCushions() == mineZone,
                            this.hudCushions() + " / ожидалось " + mineZone);
                    shot(mc, "pc-1-party-zone2");
                    this.view(Party.VIEW_ALL);
                }
                case 4 ->
                {
                    this.report("4. «Весь список» + зона №2");
                    this.check("«Весь список» + зона №2: в HUD 29 подушек", this.hudCushions() == 29, String.valueOf(this.hudCushions()));
                    this.view(Party.VIEW_MINE);
                    LayerRange range = DataManager.getRenderLayerRange();
                    range.setLayerMode(LayerMode.SINGLE_LAYER);
                    range.setAxis(Direction.Axis.Y);
                    range.setLayerSingle(122);
                    LayerCountManager.getInstance().markDirty();
                }
                case 5 ->
                {
                    this.report("5. Party + зона №2 + слой Y 122");
                    int layer = 0;

                    for (SchematicEntities.Wanted w : this.cushions())
                    {
                        if (w.blockPos().getY() == 122 && this.inZone(w.blockPos()) && this.mine(w))
                        {
                            ++layer;
                        }
                    }

                    this.check("слой 122: в HUD мои подушки зоны этого слоя", this.hudCushions() == layer,
                            this.hudCushions() + " / ожидалось " + layer);
                    DataManager.getRenderLayerRange().setLayerSingle(108);
                    LayerCountManager.getInstance().markDirty();
                }
                case 6 ->
                {
                    this.report("6. Party + зона №2 + слой Y 108");
                    this.check("слой 108: подушек в слое нет — 0", this.hudCushions() == 0, String.valueOf(this.hudCushions()));
                    DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
                    Object zm = this.zf ? zm() : null;
                    boolean multi = zm != null && java.util.Arrays.stream(zm.getClass().getMethods())
                            .anyMatch(m -> m.getName().equals("toggleZone"));
                    CovOut.log(TAG + "Zone Focus умеет несколько зон: " + multi);

                    if (! multi)
                    {
                        CovOut.log(TAG + "итог " + (this.failed ? "FAIL" : "OK"));
                        return true;
                    }

                    // Ctrl+клик в окне участка: к зоне №2 добавлена зона №4
                    call(zm, "toggleZone", call(zm, "activeSection"), 3);
                    LayerCountManager.getInstance().markDirty();
                }
                case 7 ->
                {
                    int mine = 0;

                    for (SchematicEntities.Wanted w : this.cushions())
                    {
                        if (this.mine(w) && (this.inZone(w.blockPos()) || this.inZone4(w.blockPos())))
                        {
                            ++mine;
                        }
                    }

                    this.report("7. Party + зоны №2 и №4");
                    this.check("Party + зоны 2+4: в HUD мои подушки обеих зон", this.hudCushions() == mine,
                            this.hudCushions() + " / ожидалось " + mine);
                    shot(mc, "pc-2-party-zones-2-4");
                    this.view(Party.VIEW_ALL);
                }
                case 8 ->
                {
                    this.report("8. «Весь список» + зоны №2 и №4");
                    this.check("«Весь список» + зоны 2+4: в HUD 51 подушка (29 + 22)", this.hudCushions() == 51,
                            String.valueOf(this.hudCushions()));
                    CovOut.log(TAG + "итог " + (this.failed ? "FAIL" : "OK"));
                    return true;
                }
                default ->
                {
                    return true;
                }
            }
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.check("шаг " + this.stage + " без ошибок", false, e.toString());
            return true;
        }

        this.nextAt = now + wait;
        ++this.stage;
        return false;
    }

    private List<SchematicEntities.Wanted> cushions()
    {
        List<SchematicEntities.Wanted> out = new ArrayList<>();

        for (SchematicEntities.Wanted w : SchematicEntities.collect(Minecraft.getInstance().level))
        {
            if (w.kind() == SchematicEntities.Kind.CUSHION)
            {
                out.add(w);
            }
        }

        return out;
    }

    private boolean mine(SchematicEntities.Wanted w)
    {
        Parties.Applied applied = Parties.applied(this.schematic);

        return applied == null || PartyCells.entityOwner(applied.split(), ItemKeys.of(w.items().get(0).copyWithCount(1)),
                w.blockPos()) == applied.member();
    }

    private boolean inZone(BlockPos p)
    {
        return p.getX() >= ZX1 && p.getX() <= ZX2 && p.getZ() >= ZZ1 && p.getZ() <= ZZ2;
    }

    /** Зона №4: та же половина по X, южная по Z (−4984…−4930). */
    private boolean inZone4(BlockPos p)
    {
        return p.getX() >= ZX1 && p.getX() <= ZX2 && p.getZ() > ZZ2 && p.getZ() <= -4930;
    }

    /** Сколько подушек моих по раздаче Party (и в зоне №2, если {@code zone}); заодно — веса долей по цветам. */
    private int expected(boolean zone)
    {
        Parties.Applied applied = Parties.applied(this.schematic);
        CovOut.log(TAG + "Party: " + (applied == null ? "не применена" : "участник " + applied.member() + " из "
                + applied.split().size()));
        int n = 0;
        Map<String, int[]> perKey = new TreeMap<>();

        for (SchematicEntities.Wanted w : this.cushions())
        {
            String key = ItemKeys.of(w.items().get(0).copyWithCount(1));
            boolean my = this.mine(w);
            int[] c = perKey.computeIfAbsent(key, k -> new int[2]);
            ++c[my ? 0 : 1];

            if (my && (! zone || this.inZone(w.blockPos())))
            {
                ++n;
            }
        }

        for (Map.Entry<String, int[]> e : perKey.entrySet())
        {
            String split = applied == null ? "" : " доли " + applied.split().amount(e.getKey(), 0) + "/"
                    + applied.split().amount(e.getKey(), 1);
            CovOut.log(TAG + "  " + e.getKey() + ": мои " + e.getValue()[0] + ", напарника " + e.getValue()[1] + split);
        }

        return n;
    }

    private int hudCushions()
    {
        int n = 0;

        for (MaterialListEntry entry : LayerCountManager.getInstance().getAllEntries())
        {
            if (BuiltInRegistries.ITEM.getKey(entry.getStack().getItem()).getPath().endsWith("_cushion"))
            {
                n += entry.getCountMissing();
            }
        }

        return n;
    }

    private void report(String what)
    {
        CovOut.log(TAG + "== " + what + ": строк HUD " + LayerCountManager.getInstance().getAllEntries().size());

        for (MaterialListEntry entry : LayerCountManager.getInstance().getAllEntries())
        {
            if (BuiltInRegistries.ITEM.getKey(entry.getStack().getItem()).getPath().endsWith("_cushion"))
            {
                CovOut.log(TAG + "  " + BuiltInRegistries.ITEM.getKey(entry.getStack().getItem()) + " всего "
                        + entry.getCountTotal() + ", не хватает " + entry.getCountMissing());
            }
        }
    }

    private void view(int view)
    {
        Party party = Parties.byId(ID);

        if (party != null)
        {
            Parties.put(party.withView(view));
        }

        LayerCountManager.getInstance().markDirty();
    }

    @Override
    public void close()
    {
        this.zfClear();
        Parties.remove(ID);
        Parties.TestHooks.clear();
        LayerListConfigs.HUD_ENABLED = this.hudWas;
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);

        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }
    }

    // ===== Zone Focus (рефлексией) =====

    private void zfClear()
    {
        if (! this.zf)
        {
            return;
        }

        try
        {
            call(zm(), "clear");
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            CovOut.log(TAG + "зоны не сброшены: " + e);
        }
    }

    private void zfConfig(String name, boolean value) throws ReflectiveOperationException
    {
        ((ConfigBoolean) Class.forName(CFG).getField(name).get(null)).setBooleanValue(value);
    }

    /** Размещение для Zone Focus: 0.1.0 берёт размещение Litematica, новые — свою обёртку Placed (по имени). */
    private Object zfPlacement() throws ReflectiveOperationException
    {
        Class<?> schem;

        try
        {
            schem = Class.forName("com.aell.zonefocus.shaded.schem.Schem");
        }
        catch (ClassNotFoundException e)
        {
            return this.placement;
        }

        Object host = schem.getMethod("host").invoke(null);

        for (Object placed : (List<?>) host.getClass().getMethod("placements").invoke(host))
        {
            Method name = placed.getClass().getMethod("name");
            name.setAccessible(true);

            if (this.placement.getName().equals(name.invoke(placed)))
            {
                return placed;
            }
        }

        throw new NoSuchElementException("Zone Focus не видит размещение " + this.placement.getName());
    }

    private static Object zm() throws ReflectiveOperationException
    {
        return Class.forName(ZM).getMethod("getInstance").invoke(null);
    }

    private static Object call(Object target, String name, Object... args) throws ReflectiveOperationException
    {
        for (Method m : target.getClass().getMethods())
        {
            if (! m.getName().equals(name) || m.getParameterCount() != args.length || Modifier.isStatic(m.getModifiers()))
            {
                continue;
            }

            Class<?>[] params = m.getParameterTypes();
            boolean ok = true;

            for (int i = 0; i < params.length && ok; ++i)
            {
                Class<?> p = params[i];
                Class<?> w = p == int.class ? Integer.class : p == boolean.class ? Boolean.class : p;
                ok = args[i] == null ? ! p.isPrimitive() : w.isInstance(args[i]);
            }

            if (ok)
            {
                m.setAccessible(true);
                return m.invoke(target, args);
            }
        }

        throw new NoSuchMethodException(target.getClass().getSimpleName() + "." + name + "/" + args.length);
    }

    private static void shot(Minecraft mc, String name)
    {
        CovOut.log(TAG + "снимок " + name);
        Screenshot.grab(mc, false);
    }

    private static void command(MinecraftServer server, String command)
    {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log(TAG + (ok ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
        this.failed |= ! ok;
    }
}
