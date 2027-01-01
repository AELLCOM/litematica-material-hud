package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.EntityMemory;
import com.aell.layerlist.core.EntityReach;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.core.SchematicEntities;
import com.aell.layerlist.ghost.EntityOverlay;
import com.aell.layerlist.schematics.materials.MaterialRow;
import com.aell.layerlist.schematics.materials.SchematicMaterials;
import com.aell.layerlist.verify.LayerVerifier;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.data.SchematicHolder;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.util.LayerMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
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
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Режим {@code userfarm}: схема владельца «Ферма золота» (06.12.2026 — «вагонетки не
 * отображаются в HUD и не учитываются в таблице»). В ней 9 вагонеток с пассажирами (свинозомби, зомби) и 2 вагонетки
 * с воронкой. Схема кладётся в пустой мир, стенд считает сущности «как на сервере» ({@link EntityReach#forceRemote}):
 * <ul>
 *   <li>новая стройка, игрок далеко от вагонеток — в списке HUD, в строках вкладки «Материалы» (их же пишет выгрузка)
 *       и в подсветке голограмм все 11 вагонеток «не хватает»;</li>
 *   <li>вблизи — то же, голограммы вагонеток есть в мире схемы;</li>
 *   <li>вагонетки поставлены — «не хватает» ноль, и издалека тоже.</li>
 * </ul>
 * Файл — {@code LL_FARM_SCHEMATIC} (по умолчанию имя схемы владельца) из {@code run/schematics}.
 *
 * <p>{@code LL_FARM_KIND=cushion} — то же для подушек («подушки не отображаются в схематике и в HUD»): схемы владельца
 * с подушками («VS озёра домики», прежние схемы фермы). Подушки в мир не ставятся (каждой нужна своя опора) —
 * проверяются строки списка, голограммы и их подсветка.
 */
@Environment(EnvType.CLIENT)
public final class UserFarmTest implements CovJob
{
    private static final String T = "[userfarm] ";
    private static final BlockPos ORIGIN = new BlockPos(2000, 100, 2000);
    private static final long COUNT_TIMEOUT_MS = 240_000L;
    private static final boolean CUSHIONS = "cushion".equalsIgnoreCase(String.valueOf(System.getenv("LL_FARM_KIND")).trim());
    private static final String WHAT = CUSHIONS ? "подушек" : "вагонеток";

    private int stage;
    private long nextAt;
    private long deadline;
    private String lastSignature = "";
    private long stableSince;
    private int ok;
    private int failed;
    private SchematicPlacement placement;
    private double scalingWas = 1.0D;
    private boolean remoteWas;
    private List<SchematicEntities.Wanted> carts = List.of();
    private int cartsPlain;
    private int cartsHopper;
    private Vec3 low = Vec3.ZERO;
    private long fileMain = -1L;
    private long fileHopper = -1L;

    @Override
    public String name()
    {
        return "userfarm (схема владельца: вагонетки в списке, в строках выгрузки и в подсветке)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        MinecraftServer server = mc.getSingleplayerServer();

        if (server == null || mc.player == null)
        {
            return false;
        }

        String name = System.getenv("LL_FARM_SCHEMATIC");
        Path path = FabricLoader.getInstance().getGameDir().resolve("schematics")
                .resolve(name == null || name.isBlank() ? "Ферма золота.litematic" : name);

        if (! Files.isRegularFile(path))
        {
            CovOut.log(T + "схемы нет: " + path);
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
        LayerListConfigs.GHOST_ENTITY_OVERLAY.setBooleanValue(true);
        LayerListConfigs.HUD_ENABLED = true;
        Configs.Visuals.RENDER_SCHEMATIC_ENTITIES.setBooleanValue(true);
        this.scalingWas = mc.options.entityDistanceScaling().get();
        this.remoteWas = EntityReach.forceRemote;
        EntityReach.forceRemote = true;
        EntityMemory.close();
        EntityFarTest.deleteMemoryFiles();

        LitematicaSchematic schematic = SchematicHolder.getInstance().getOrLoad(path);

        if (schematic == null)
        {
            CovOut.log(T + "схема не загрузилась: " + path);
            return false;
        }

        // Таблица материалов самого файла (вкладка «Схемы» без размещения — из неё тоже идёт выгрузка)
        SchematicMaterials.ofLitematica(schematic).whenComplete((rows, error) -> mc.execute(() -> {
            long main = 0L;
            long hopper = 0L;

            for (MaterialRow row : rows == null ? List.<MaterialRow>of() : rows)
            {
                String id = BuiltInRegistries.ITEM.getKey(row.stack().getItem()).getPath();
                main += (CUSHIONS ? id.endsWith("_cushion") : id.equals("minecart")) ? row.total() : 0L;
                hopper += id.equals("hopper_minecart") ? row.total() : 0L;
            }

            this.fileMain = main;
            this.fileHopper = hopper;
            CovOut.log(T + "таблица материалов файла схемы: " + WHAT + " " + main + ", с воронкой " + hopper
                    + (error == null ? "" : " (ошибка " + error + ")"));
        }));

        this.placement = SchematicPlacement.createFor(schematic, ORIGIN, "dev-userfarm", true, true);
        DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
        DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
        CovOut.log(T + "схема «" + path.getFileName() + "» положена в " + ORIGIN.toShortString());

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "gamerule advance_time false");
            command(server, "time set noon");
            command(server, "weather clear");
            command(server, "kill @e[type=!player]");
            // Рядом со схемой, но не у вагонеток: чанки схемы грузятся, сущностей в мире нет
            command(server, String.format(Locale.ROOT, "tp @a %d %d %d", ORIGIN.getX() + 12, ORIGIN.getY() + 20, ORIGIN.getZ() - 20));
        });

        this.nextAt = Util.getMillis() + 8000L;
        return true;
    }

    @Override
    public boolean waiting()
    {
        fly(Minecraft.getInstance());
        return Util.getMillis() < this.nextAt;
    }

    /** Схема висит высоко над землёй: игрок летает, иначе после переноса падает и оказывается в сотне блоков от неё. */
    private static void fly(Minecraft mc)
    {
        if (mc.player != null && ! mc.player.getAbilities().flying)
        {
            mc.player.getAbilities().mayfly = true;
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
        }
    }

    @Override
    public boolean step(Minecraft mc)
    {
        long now = Util.getMillis();
        fly(mc);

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
                // Вагонетки схемы в мировых координатах — по ним встаём и сверяем
                List<SchematicEntities.Wanted> all = SchematicEntities.collect(mc.level);
                Map<String, Integer> kinds = new TreeMap<>();
                List<SchematicEntities.Wanted> found = new ArrayList<>();

                for (SchematicEntities.Wanted wanted : all)
                {
                    kinds.merge(BuiltInRegistries.ENTITY_TYPE.getKey(wanted.type()).getPath(), 1, Integer::sum);

                    if (wanted.kind() == (CUSHIONS ? SchematicEntities.Kind.CUSHION : SchematicEntities.Kind.MINECART))
                    {
                        found.add(wanted);
                    }
                }

                this.carts = found;
                this.cartsHopper = (int) found.stream().filter(w -> id(w).equals("hopper_minecart")).count();
                this.cartsPlain = found.size() - this.cartsHopper;
                CovOut.log(T + "учитываемые сущности схемы: " + kinds);

                if (CUSHIONS)
                {
                    this.check("в схеме разобраны подушки", ! found.isEmpty(), "подушек " + found.size());
                }
                else if (System.getenv("LL_FARM_SCHEMATIC") == null)
                {
                    this.check("в схеме разобраны 9 вагонеток с пассажирами и 2 с воронкой",
                            this.cartsPlain == 9 && this.cartsHopper == 2, "обычных " + this.cartsPlain + ", с воронкой " + this.cartsHopper);
                }

                if (found.isEmpty())
                {
                    return true;
                }

                // Нижняя группа: четыре вагонетки с зомби и две с воронкой. У подушек — та, вокруг которой их больше всего
                this.low = CUSHIONS ? densest(found)
                        : found.stream().map(SchematicEntities.Wanted::pos).min((a, b) -> Double.compare(a.y, b.y)).orElse(Vec3.ZERO);
                // Встаём в 40 блоках от колонны вагонеток, на высоте нижней группы
                Vec3 far = this.low.add(40.0D, 3.0D, 0.0D);
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f facing %.1f %.1f %.1f",
                        far.x, far.y, far.z, this.low.x, this.low.y, this.low.z)));
                this.deadline = now + COUNT_TIMEOUT_MS;
                wait = 6000L;
            }
            case 1, 5, 8, 11 ->
            {
                // Ждём, пока счёт дойдёт и перестанет меняться
                LayerCountManager counter = LayerCountManager.getInstance();
                String signature = signature(counter);

                if (! signature.equals(this.lastSignature))
                {
                    this.lastSignature = signature;
                    this.stableSince = now;
                    counter.markDirty();
                }

                if ((! counter.hasData() || now - this.stableSince < 8000L) && now < this.deadline)
                {
                    this.nextAt = now + 1000L;
                    return false;
                }

                if (! LayerVerifier.getInstance().isHighlighting())
                {
                    LayerVerifier.getInstance().toggle();
                }

                wait = 5000L;
            }
            case 2 ->
            {
                double distance = Math.hypot(mc.player.getX() - this.low.x, mc.player.getZ() - this.low.z);
                CovOut.log(T + "новая стройка: до ближайших " + (int) distance + " бл., " + WHAT + " у клиента " + seen(mc)
                        + ", голограмм в мире схемы " + ghosts() + " из " + this.carts.size());
                this.rows("новая стройка издалека", this.cartsPlain, this.cartsHopper);
                this.check("таблица материалов файла схемы (без размещения): " + WHAT + " " + this.cartsPlain + ", с воронкой "
                        + this.cartsHopper, this.fileMain == this.cartsPlain && this.fileHopper == this.cartsHopper,
                        "в таблице " + this.fileMain + " и " + this.fileHopper);
                this.marks("новая стройка издалека", this.carts.size());
                shot(mc, "userfarm-new-far");
                // Вплотную к нижней группе
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f facing %.1f %.1f %.1f",
                        this.low.x + 5.0D, this.low.y + 2.0D, this.low.z + 4.0D, this.low.x, this.low.y, this.low.z)));
                wait = 6000L;
            }
            case 3, 6, 9 ->
            {
                this.lastSignature = "";
                this.deadline = now + 60_000L;
                wait = 1500L;
            }
            case 4 ->
            {
                // стадия 5 дождётся счёта
            }
            case 7 ->
            {
                int ghosts = ghosts();
                this.check("голограммы всех " + this.carts.size() + " " + WHAT + " есть в мире схемы", ghosts >= this.carts.size(),
                        "голограмм " + ghosts);
                this.rows("новая стройка вблизи", this.cartsPlain, this.cartsHopper);
                this.marks("новая стройка вблизи", this.carts.size());
                int overlay = (int) EntityOverlay.boxes().stream().filter(box -> this.area().contains(box.getCenter())).count();
                // Нижняя группа — четыре вагонетки с зомби и две с воронкой — в нескольких блоках от игрока
                this.check("новая стройка вблизи: голограммы " + WHAT + " подсвечены как недостающие", overlay >= (CUSHIONS ? 1 : 6),
                        "подсвечено " + overlay);
                shot(mc, "userfarm-new-near");

                if (CUSHIONS)
                {
                    // Чистый снимок голограмм подушек с их голубой подсветкой — без рамок проверки Ctrl+B
                    if (LayerVerifier.getInstance().isHighlighting())
                    {
                        LayerVerifier.getInstance().toggle();
                    }

                    this.stage = 100;
                    this.nextAt = now + 2500L;
                    return false;
                }

                // Ставим вагонетки на места схемы: без тяжести — рельсов под ними в пустом мире нет
                server.execute(() -> {
                    for (SchematicEntities.Wanted wanted : this.carts)
                    {
                        command(server, String.format(Locale.ROOT, "summon minecraft:%s %.4f %.4f %.4f {NoGravity:1b}", id(wanted),
                                wanted.pos().x, wanted.pos().y, wanted.pos().z));
                    }
                });
                wait = 4000L;
            }
            case 10 ->
            {
                // Нижняя группа рядом — сверена; к верхним поднимаемся по очереди, чтобы клиент увидел каждую
                this.rows("нижние поставлены и сверены вблизи (верхние далеко)", -1, 0);
                Vec3 top = this.carts.stream().map(SchematicEntities.Wanted::pos).max((a, b) -> Double.compare(a.y, b.y)).orElse(this.low);
                server.execute(() -> command(server, String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f facing %.1f %.1f %.1f",
                        top.x + 5.0D, (this.low.y + top.y) / 2.0D, top.z + 4.0D, top.x, top.y, top.z)));
                this.lastSignature = "";
                this.deadline = now + 60_000L;
                wait = 6000L;
            }
            case 12 ->
            {
                CovOut.log(T + "вагонеток у клиента " + seen(mc) + " из " + this.carts.size());
                this.rows("все вагонетки поставлены и видны клиенту", 0, 0);
                this.marks("все вагонетки поставлены", 0);
                shot(mc, "userfarm-placed");
                wait = 500L;
            }
            case 100 ->
            {
                shot(mc, "userfarm-cushions-clean");
                return true;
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

    /** Строки вагонеток: в списке HUD и в строках вкладки «Материалы» (их пишет выгрузка). {@code -1} — не проверять. */
    private void rows(String when, int plainMissing, int hopperMissing)
    {
        long[] hud = new long[4];

        for (MaterialListEntry entry : LayerCountManager.getInstance().getAllEntries())
        {
            String id = BuiltInRegistries.ITEM.getKey(entry.getStack().getItem()).getPath();

            if (CUSHIONS ? id.endsWith("_cushion") : id.equals("minecart"))
            {
                hud[0] += entry.getCountTotal();
                hud[1] += entry.getCountMissing();
            }
            else if (id.equals("hopper_minecart"))
            {
                hud[2] += entry.getCountTotal();
                hud[3] += entry.getCountMissing();
            }
        }

        long[] tab = new long[4];

        for (MaterialRow row : SchematicMaterials.ofCounter(LayerCountManager.getInstance()))
        {
            String id = BuiltInRegistries.ITEM.getKey(row.stack().getItem()).getPath();

            if (CUSHIONS ? id.endsWith("_cushion") : id.equals("minecart"))
            {
                tab[0] += row.total();
                tab[1] += row.missing();
            }
            else if (id.equals("hopper_minecart"))
            {
                tab[2] += row.total();
                tab[3] += row.missing();
            }
        }

        CovOut.log(T + when + ": HUD — " + WHAT + " " + hud[1] + "/" + hud[0] + ", с воронкой " + hud[3] + "/" + hud[2]
                + "; строки выгрузки — " + WHAT + " " + tab[1] + "/" + tab[0] + ", с воронкой " + tab[3] + "/" + tab[2]
                + " (не хватает/всего)");
        this.check(when + ": в списке всего " + WHAT + " " + this.cartsPlain + " (и с воронкой " + this.cartsHopper + ")",
                hud[0] == this.cartsPlain && hud[2] == this.cartsHopper && tab[0] == this.cartsPlain && tab[2] == this.cartsHopper,
                "HUD " + hud[0] + " и " + hud[2] + ", строки выгрузки " + tab[0] + " и " + tab[2]);

        if (plainMissing >= 0)
        {
            this.check(when + ": не хватает " + WHAT + " " + plainMissing + " и с воронкой " + hopperMissing
                            + " — и в HUD, и в строках выгрузки",
                    hud[1] == plainMissing && hud[3] == hopperMissing && tab[1] == plainMissing && tab[3] == hopperMissing,
                    "HUD " + hud[1] + " и " + hud[3] + ", строки выгрузки " + tab[1] + " и " + tab[3]);
        }
        else
        {
            this.check(when + ": вагонеток с воронкой не хватает " + hopperMissing + ", обычных — меньше, чем всего",
                    hud[3] == hopperMissing && hud[1] < this.cartsPlain, "HUD " + hud[1] + " и " + hud[3]);
        }
    }

    /** Рамки Ctrl+B и подсветка голограмм у вагонеток. */
    private void marks(String when, int expected)
    {
        AABB area = this.area();
        int marks = (int) LayerVerifier.getInstance().getEntityMarks().stream().filter(m -> area.contains(m.box().getCenter())).count();
        int overlay = (int) EntityOverlay.boxes().stream().filter(box -> area.contains(box.getCenter())).count();
        CovOut.log(T + when + ": рамок Ctrl+B у " + WHAT + " " + marks + ", подсвечено голограмм " + overlay);
        this.check(when + ": Ctrl+B отмечает " + WHAT + " — " + (expected == 0 ? "ни одной" : "есть"), expected == 0 ? marks == 0 : marks > 0,
                "рамок " + marks);
    }

    /** Коробка вокруг всех вагонеток схемы. */
    private AABB area()
    {
        AABB area = null;

        for (SchematicEntities.Wanted wanted : this.carts)
        {
            AABB box = new AABB(wanted.pos(), wanted.pos()).inflate(1.5D);
            area = area == null ? box : area.minmax(box);
        }

        return area == null ? new AABB(0, 0, 0, 0, 0, 0) : area;
    }

    private int ghosts()
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null)
        {
            return 0;
        }

        return world.getEntities((Entity) null, this.area(), UserFarmTest::tracked).size();
    }

    private static int seen(Minecraft mc)
    {
        int count = 0;

        for (Entity entity : mc.level.entitiesForRendering())
        {
            if (tracked(entity) && ! entity.isRemoved())
            {
                ++count;
            }
        }

        return count;
    }

    private static boolean tracked(Entity entity)
    {
        return CUSHIONS ? entity instanceof net.minecraft.world.entity.decoration.Cushion : entity instanceof AbstractMinecart;
    }

    /** Место сущности, в 12 блоках от которой их больше всего. */
    private static Vec3 densest(List<SchematicEntities.Wanted> all)
    {
        Vec3 best = Vec3.ZERO;
        int most = -1;

        for (SchematicEntities.Wanted a : all)
        {
            int near = 0;

            for (SchematicEntities.Wanted b : all)
            {
                near += a.pos().distanceToSqr(b.pos()) <= 144.0D ? 1 : 0;
            }

            if (near > most)
            {
                most = near;
                best = a.pos();
            }
        }

        return best;
    }

    private static String id(SchematicEntities.Wanted wanted)
    {
        return BuiltInRegistries.ENTITY_TYPE.getKey(wanted.type()).getPath();
    }

    private static String signature(LayerCountManager counter)
    {
        long total = 0L;
        long missing = 0L;
        int rows = 0;

        for (MaterialListEntry entry : counter.getAllEntries())
        {
            total += entry.getCountTotal();
            missing += entry.getCountMissing();
            ++rows;
        }

        return rows + ":" + total + ":" + missing;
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

        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();

        if (server != null)
        {
            server.execute(() -> command(server, "kill @e[type=!player]"));
        }

        CovOut.log(T + "итог: OK " + this.ok + ", FAIL " + this.failed);
    }
}
