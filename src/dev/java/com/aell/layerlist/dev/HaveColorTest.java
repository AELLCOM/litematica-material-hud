package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.hud.LayerHudRenderer;
import com.aell.layerlist.hud.TransferButton;
import com.aell.layerlist.storage.StorageIndex;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.malilib.util.LayerMode;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Режим {@code havecolor}: цвет числа в HUD по тому, что есть с собой (жалоба игрока 22.12.2026: на 26.4.1 числа не
 * зеленеют, хотя предметов хватает). Litematica 0.30.1+ кладёт инвентарь в карту вместе с компонентами, а строки блоков
 * ищет без них — «есть» всегда 0. Схема: камень ×3, доски ×2, стекло ×1, булыжник ×2, земля ×1, сундук ×1, вишня ×1.
 * С собой: камень ×3, доска ×1, шалкер с булыжником ×2, переименованная земля ×1, сундук ×1. Стекло и вишня — в сундуке,
 * их берёт настоящий щелчок по кнопке переноса; числа должны позеленеть при открытом сундуке.
 */
@Environment(EnvType.CLIENT)
public final class HaveColorTest implements CovJob
{
    private static final BlockPos REF = new BlockPos(780, 100, 0);
    private static final BlockPos TARGET = new BlockPos(780, 100, 14);
    private static final BlockPos STORE = TARGET.offset(2, 0, 8);

    private static final String STONE = "minecraft:stone";
    private static final String PLANKS = "minecraft:oak_planks";
    private static final String GLASS = "minecraft:glass";
    private static final String COBBLE = "minecraft:cobblestone";
    private static final String DIRT = "minecraft:dirt";
    private static final String CHEST = "minecraft:chest";
    private static final String CHERRY = "minecraft:cherry_planks";

    private int stage;
    private long nextAt;
    private boolean failed;
    private boolean autoWas;
    private boolean stockWas;
    private SchematicPlacement placement;

    @Override
    public String name()
    {
        return "havecolor (цвет числа по тому, что есть с собой)";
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

        CovOut.log("[have] litematica " + version("litematica") + ", malilib " + version("malilib") + ", minecraft "
                + version("minecraft"));
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        this.autoWas = LayerListConfigs.HUD_TRANSFER_AUTO.getBooleanValue();
        this.stockWas = LayerListConfigs.USE_STOCK.getBooleanValue();
        LayerListConfigs.HUD_TRANSFER_AUTO.setBooleanValue(false);
        LayerListConfigs.USE_STOCK.setBooleanValue(false);
        LayerListConfigs.ONLY_MISSING.setBooleanValue(true);

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "forceload add 770 -10 800 30");

            for (BlockPos o : new BlockPos[]{REF, TARGET})
            {
                command(server, fill(o, -2, -1, -2, 9, -1, 12, STONE));
                command(server, fill(o, -2, 0, -2, 9, 5, 12, "minecraft:air"));
            }

            command(server, fill(REF, 0, 0, 0, 2, 0, 0, STONE));
            command(server, fill(REF, 0, 0, 1, 1, 0, 1, PLANKS));
            command(server, fill(REF, 0, 0, 2, 0, 0, 2, GLASS));
            command(server, fill(REF, 0, 0, 3, 1, 0, 3, COBBLE));
            command(server, fill(REF, 0, 0, 4, 0, 0, 4, DIRT));
            command(server, fill(REF, 2, 0, 4, 2, 0, 4, CHEST));
            command(server, fill(REF, 0, 0, 5, 0, 0, 5, CHERRY));
            command(server, "tp @a " + (REF.getX() + 1.5D) + " " + REF.getY() + " " + (REF.getZ() + 7.5D));
        });

        this.nextAt = Util.getMillis() + 3000L;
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
        long wait = 1500L;

        switch (this.stage)
        {
            case 0 ->
            {
                AreaSelection area = new AreaSelection();
                area.setName("dev-have");
                area.addSubRegionBox(new Box(REF, REF.offset(2, 0, 5), "main"), false);
                area.setExplicitOrigin(REF);
                LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area,
                        new LitematicaSchematic.SchematicSaveInfo(false, false, true, false), "dev", CovOut::log);
                this.placement = SchematicPlacement.createFor(schematic, TARGET, "dev-have", true, true);
                DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
                LayerListConfigs.HUD_ENABLED = true;
                server.execute(() -> {
                    command(server, "gamemode survival @a");
                    command(server, "clear @a");
                    command(server, "give @a " + STONE + " 3");
                    command(server, "give @a " + PLANKS + " 1");
                    command(server, "give @a minecraft:shulker_box[container=[{slot:0,item:{id:\"" + COBBLE + "\",count:2}}]] 1");
                    command(server, "give @a " + DIRT + "[custom_name=\"Renamed dirt\"] 1");
                    command(server, "give @a " + CHEST + " 1");
                    command(server, String.format(Locale.ROOT, "setblock %d %d %d minecraft:chest[facing=south]{Items:["
                                    + "{Slot:0b,id:\"%s\",count:5},{Slot:1b,id:\"%s\",count:5},{Slot:2b,id:\"%s\",count:5},"
                                    + "{Slot:3b,id:\"%s\",count:5}]}", STORE.getX(), STORE.getY(), STORE.getZ(),
                            GLASS, CHERRY, DIRT, COBBLE));
                    command(server, "tp @a " + (STORE.getX() + 0.5D) + " " + STORE.getY() + " " + (STORE.getZ() + 2.5D) + " 180 30");
                });
                wait = 4000L;
            }
            case 1 ->
            {
                Map<String, String> colors = this.report("до сундука");
                this.expect(colors, STONE, "зелёный", "3 из 3 с собой");
                this.expect(colors, PLANKS, "жёлтый", "1 из 2 с собой");
                this.expect(colors, GLASS, "красный", "нет с собой");
                this.expect(colors, CHERRY, "красный", "нет с собой");
                this.expect(colors, COBBLE, "зелёный", "2 из 2 в шалкере");
                this.expect(colors, DIRT, "зелёный", "1 из 1, переименована");
                this.expect(colors, CHEST, "зелёный", "1 из 1, блок с содержимым");
                shot(mc, "have-1");
                wait = 600L;
            }
            case 2 -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(STORE).add(0, 0, 0.5), Direction.SOUTH, STORE, false));
            case 3 ->
            {
                int[] bounds = TransferButton.bounds();
                this.check("сундук открыт, кнопка переноса есть", mc.screen != null && bounds[2] > 0,
                        java.util.Arrays.toString(bounds));

                if (bounds[2] > 0)
                {
                    SupportTest.click(mc, bounds[0] + bounds[2] / 2.0D, bounds[1] + bounds[3] / 2.0D);
                }

                wait = 3000L;
            }
            case 4 ->
            {
                Inventory inventory = mc.player.getInventory();
                this.check("перенос взял ровно нехватку", count(inventory, Items.GLASS) == 1
                                && count(inventory, Items.CHERRY_PLANKS) == 1,
                        "стекло " + count(inventory, Items.GLASS) + ", вишня " + count(inventory, Items.CHERRY_PLANKS));
                this.check("перенос не взял лишнего (земля и булыжник уже есть)", count(inventory, Items.DIRT) == 1
                                && count(inventory, Items.COBBLESTONE) == 0,
                        "земля " + count(inventory, Items.DIRT) + ", булыжник " + count(inventory, Items.COBBLESTONE));
                this.check("сундук всё ещё открыт", mc.screen != null, "");
                Map<String, String> colors = this.report("после переноса, сундук открыт");
                this.expect(colors, GLASS, "зелёный", "перенесено 1 из 1");
                this.expect(colors, CHERRY, "зелёный", "перенесено 1 из 1");
                this.expect(colors, STONE, "зелёный", "3 из 3 с собой");
                this.expect(colors, PLANKS, "жёлтый", "1 из 2 с собой");
                shot(mc, "have-2-chest");
                wait = 600L;
            }
            case 5 -> mc.player.closeContainer();
            case 6 ->
            {
                // Не в тот же тик, что закрытие: правку открытого на сервере сундука клиент уже не принял бы
                server.execute(() -> {
                    var stack = server.getPlayerList().getPlayers().getFirst().getInventory();
                    CovOut.log("[have] сервер: камня до /clear " + count(stack, Items.STONE));
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "clear @a " + STONE + " 2");
                    CovOut.log("[have] сервер: камня после /clear " + count(stack, Items.STONE));
                });
                wait = 2500L;
            }
            case 7 ->
            {
                CovOut.log("[have] клиент: камня " + count(mc.player.getInventory(), Items.STONE));
                this.expect(this.report("забрали 2 камня"), STONE, "жёлтый", "осталось 1 из 3");
            }
            default ->
            {
                CovOut.log("[have] итог: " + (this.failed ? "FAIL" : "OK"));
                return true;
            }
        }

        this.nextAt = now + wait;
        ++this.stage;
        return false;
    }

    /** Строки панели так, как она их рисует: {@code LayerHudRenderer.buildLayout} — цвет числа по предмету. */
    private Map<String, String> report(String when)
    {
        Map<String, String> colors = new HashMap<>();

        try
        {
            Method build = LayerHudRenderer.class.getDeclaredMethod("buildLayout", Font.class);
            build.setAccessible(true);
            Object layout = build.invoke(null, Minecraft.getInstance().font);

            for (Object row : (List<?>) get(layout, "rows"))
            {
                MaterialListEntry entry = (MaterialListEntry) get(row, "entry");
                int color = (int) get(row, "countColor");
                String name = color == LayerHudRenderer.okColor() ? "зелёный"
                        : color == LayerHudRenderer.partialColor() ? "жёлтый"
                        : color == LayerHudRenderer.badColor() ? "красный" : Integer.toHexString(color);
                String id = StorageIndex.itemId(entry.getStack());
                colors.put(id, name);
                CovOut.log("[have]   " + when + ": " + id + " нужно " + entry.getCountMissing() + ", есть "
                        + entry.getCountAvailable() + ", нехватка " + LayerCountManager.getInstance().getShortfall(entry)
                        + " → " + name);
            }
        }
        catch (ReflectiveOperationException e)
        {
            this.check("строки панели прочитаны", false, e.toString());
        }

        return colors;
    }

    private static Object get(Object owner, String accessor) throws ReflectiveOperationException
    {
        Method method = owner.getClass().getDeclaredMethod(accessor);
        method.setAccessible(true);
        return method.invoke(owner);
    }

    private void expect(Map<String, String> colors, String id, String color, String why)
    {
        this.check(id + " " + color + " (" + why + ")", color.equals(colors.get(id)), String.valueOf(colors.get(id)));
    }

    private static String version(String mod)
    {
        return FabricLoader.getInstance().getModContainer(mod)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("нет");
    }

    private static int count(Inventory inventory, Item item)
    {
        int count = 0;

        for (int slot = 0; slot < inventory.getContainerSize(); ++slot)
        {
            count += inventory.getItem(slot).is(item) ? inventory.getItem(slot).getCount() : 0;
        }

        return count;
    }

    private static void shot(Minecraft mc, String name)
    {
        CovOut.log("[have] снимок " + name);
        Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), message -> {});
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log("[have] " + (ok ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
        this.failed |= ! ok;
    }

    private static void command(MinecraftServer server, String command)
    {
        try
        {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
        }
        catch (RuntimeException e)
        {
            CovOut.log("[have] команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        LayerListConfigs.HUD_TRANSFER_AUTO.setBooleanValue(this.autoWas);
        LayerListConfigs.USE_STOCK.setBooleanValue(this.stockWas);

        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }
    }
}
