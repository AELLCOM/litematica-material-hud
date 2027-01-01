package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.mixin.IMixinAbstractContainerScreen;
import com.aell.layerlist.storage.NeededInside;
import com.aell.layerlist.storage.StorageSearch;
import com.aell.layerlist.ui.Theme;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.malilib.util.LayerMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Режим {@code nestedinv}: подсветка шалкеров и мешочков с нужным по списку HUD (рамка у ячейки и подсказка
 * «Нужно внутри»). Схема — камень, доски, стекло (по рядам вдоль Z). Пять предметов: 0 — шалкер с камнем, 1 — шалкер
 * с землёй, 2 — пустой шалкер, 3 — мешочек с досками, 4 — шалкер с мешочком со стеклом; нужны 0, 3, 4. Они лежат
 * и в инвентаре игрока, и в сундуке. Проверяется и ответ {@link NeededInside}, и настоящие пиксели рамки на снимке.
 */
@Environment(EnvType.CLIENT)
public final class NestedInvTest implements CovJob
{
    private static final String TAG = "[nestedinv] ";
    private static final BlockPos REF = new BlockPos(740, 100, 0);
    private static final BlockPos TARGET = new BlockPos(740, 100, 14);
    private static final BlockPos CHEST = TARGET.offset(1, 0, 8);
    private static final boolean[] WANT = {true, false, false, true, true};
    private static final String[] ITEMS = {
            "minecraft:shulker_box[minecraft:container=[{slot:0,item:{id:\"minecraft:stone\",count:5}}]]",
            "minecraft:shulker_box[minecraft:container=[{slot:0,item:{id:\"minecraft:dirt\",count:5}}]]",
            "minecraft:shulker_box",
            "minecraft:bundle[minecraft:bundle_contents=[{id:\"minecraft:oak_planks\",count:3}]]",
            "minecraft:white_shulker_box[minecraft:container=[{slot:2,item:{id:\"minecraft:bundle\",count:1,components:"
                    + "{\"minecraft:bundle_contents\":[{id:\"minecraft:glass\",count:2}]}}}]]"};

    private int stage;
    private long nextAt;
    private boolean failed;
    private final AtomicInteger pending = new AtomicInteger();
    private volatile boolean pixelFailed;
    private SchematicPlacement placement;

    @Override
    public String name()
    {
        return "nestedinv (подсветка шалкеров с нужным для схемы и слоя)";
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
        StorageSearch.getInstance().clear();
        LayerListConfigs.HIGHLIGHT_SHULKERS_NEEDED.setBooleanValue(true);

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "forceload add 730 -10 760 30");

            for (BlockPos o : new BlockPos[]{REF, TARGET})
            {
                command(server, fill(o, -2, -1, -2, 9, -1, 12, "minecraft:stone"));
                command(server, fill(o, -2, 0, -2, 9, 5, 12, "minecraft:air"));
            }

            command(server, fill(REF, 0, 0, 0, 2, 0, 0, "minecraft:stone"));
            command(server, fill(REF, 0, 0, 1, 1, 0, 1, "minecraft:oak_planks"));
            command(server, fill(REF, 0, 0, 2, 0, 0, 2, "minecraft:glass"));
            command(server, "tp @a " + (REF.getX() + 1.5D) + " " + REF.getY() + " " + (REF.getZ() + 6.5D));
        });

        this.nextAt = Util.getMillis() + 3000L;
        return true;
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
                area.setName("dev-nestedinv");
                area.addSubRegionBox(new Box(REF, REF.offset(2, 0, 2), "main"), false);
                area.setExplicitOrigin(REF);
                LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area,
                        new LitematicaSchematic.SchematicSaveInfo(false, false, true, false), "dev", CovOut::log);
                this.placement = SchematicPlacement.createFor(schematic, TARGET, "dev-nestedinv", true, true);
                DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(this.placement);
                LayerListConfigs.HUD_ENABLED = true;
                server.execute(() -> {
                    command(server, "gamemode survival @a");
                    command(server, "clear @a");

                    for (int i = 0; i < ITEMS.length; ++i)
                    {
                        command(server, "item replace entity @a hotbar." + i + " with " + ITEMS[i]);
                    }

                    command(server, "tp @a " + (CHEST.getX() + 0.5D) + " " + CHEST.getY() + " " + (CHEST.getZ() + 2.5D) + " 180 30");
                });
                wait = 4000L;
            }
            case 1 ->
            {
                // (а) ответ кэша для предметов инвентаря
                this.check("список HUD посчитан", LayerCountManager.getInstance().hasData()
                        && ! LayerCountManager.getInstance().getEntries().isEmpty(),
                        "строк " + LayerCountManager.getInstance().getEntries().size());
                this.answers(mc, "инвентарь игрока", WANT);
                mc.gui.setScreen(new InventoryScreen(mc.player));
                wait = 1200L;
            }
            case 2 ->
            {
                // Рамка на снимке и подсказка
                this.frames(mc, "инвентарь", WANT);
                this.tooltips(mc);
                shot(mc, "nestedinv-inventory");
                wait = 1200L;
            }
            case 3 ->
            {
                Slot slot = this.hotbarSlot(mc, 0);
                var screen = (AbstractContainerScreen<?>) mc.gui.screen();
                IMixinAbstractContainerScreen geo = (IMixinAbstractContainerScreen) screen;
                SupportTest.moveMouse(mc, geo.layerlist_getLeftPos() + slot.x + 8, geo.layerlist_getTopPos() + slot.y + 8);
                wait = 1200L;
            }
            case 4 ->
            {
                shot(mc, "nestedinv-tooltip");
                // «С учётом склада» прячет из HUD строки, которых хватает в инвентаре и сундуках; рамка — нет
                LayerListConfigs.USE_STOCK.setBooleanValue(true);
                wait = 1500L;
            }
            case 5 ->
            {
                LayerCountManager counter = LayerCountManager.getInstance();
                int shown = counter.getEntries().size();
                int hidden = counter.getStockHidden();
                CovOut.log(TAG + "«С учётом склада» вкл: строк в HUD " + shown + ", спрятано " + hidden + ", в счёте "
                        + counter.getAllEntries().size());
                this.answers(mc, "«С учётом склада» вкл", WANT);

                if (hidden == 0)
                {
                    CovOut.log(TAG + "«С учётом склада» строк не спрятал — проверка рамки при нём холостая");
                }

                LayerListConfigs.USE_STOCK.setBooleanValue(false);
                // (в) настройка выключена — ничего
                SupportTest.moveMouse(mc, 2, 2);
                LayerListConfigs.HIGHLIGHT_SHULKERS_NEEDED.setBooleanValue(false);
                this.answers(mc, "настройка выкл", new boolean[5]);
                wait = 600L;
            }
            case 6 ->
            {
                this.frames(mc, "настройка выкл", new boolean[5]);
                wait = 800L;
            }
            case 7 ->
            {
                LayerListConfigs.HIGHLIGHT_SHULKERS_NEEDED.setBooleanValue(true);
                // (г) строка камня закрыта: камень поставлен в мир по схеме
                mc.player.closeContainer();
                server.execute(() -> command(server, fill(TARGET, 0, 0, 0, 2, 0, 0, "minecraft:stone")));
                wait = 1500L;
            }
            case 8 ->
            {
                LayerCountManager.getInstance().markDirty();
                wait = 4000L;
            }
            case 9 ->
            {
                this.answers(mc, "камень поставлен", new boolean[]{false, false, false, true, true});
                mc.gui.setScreen(new InventoryScreen(mc.player));
                wait = 1200L;
            }
            case 10 ->
            {
                this.frames(mc, "камень поставлен", new boolean[]{false, false, false, true, true});
                shot(mc, "nestedinv-stone-done");
                wait = 800L;
            }
            case 11 ->
            {
                // Камень убираем обратно и берём слой с одними досками (ряд Z+1)
                mc.player.closeContainer();
                server.execute(() -> command(server, fill(TARGET, 0, 0, 0, 2, 0, 0, "minecraft:air")));
                var range = DataManager.getRenderLayerRange();
                range.setLayerMode(LayerMode.SINGLE_LAYER);
                range.setAxis(Direction.Axis.Z);
                range.setLayerSingle(TARGET.getZ() + 1);
                wait = 1500L;
            }
            case 12 ->
            {
                LayerCountManager.getInstance().markDirty();
                wait = 4000L;
            }
            case 13 ->
            {
                this.answers(mc, "слой с досками", new boolean[]{false, false, false, true, false});
                mc.gui.setScreen(new InventoryScreen(mc.player));
                wait = 1200L;
            }
            case 14 ->
            {
                this.frames(mc, "слой с досками", new boolean[]{false, false, false, true, false});
                shot(mc, "nestedinv-layer");
                wait = 800L;
            }
            case 15 ->
            {
                // Слой снят — всё как в начале; открываем сундук с теми же пятью предметами
                mc.player.closeContainer();
                DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
                LayerCountManager.getInstance().markDirty();
                server.execute(() -> {
                    command(server, "clear @a");
                    command(server, String.format(Locale.ROOT, "setblock %d %d %d minecraft:air", CHEST.getX(), CHEST.getY(), CHEST.getZ()));
                    command(server, String.format(Locale.ROOT, "setblock %d %d %d minecraft:chest[facing=south]%s", CHEST.getX(),
                            CHEST.getY(), CHEST.getZ(), chestItems()));
                });
                wait = 4000L;
            }
            case 16 ->
            {
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(CHEST).add(0, 0, 0.5), Direction.SOUTH, CHEST, false));
                wait = 2000L;
            }
            case 17 ->
            {
                // (б) ячейки открытого сундука
                boolean open = mc.gui.screen() instanceof AbstractContainerScreen<?>;
                this.check("сундук открыт", open, "");
                if (open)
                {
                    this.chestAnswers(mc, "сундук", WANT);
                    this.chestFrames(mc, "сундук", WANT);
                    shot(mc, "nestedinv-chest");
                }
                wait = 1500L;
            }
            case 18 ->
            {
                // (ж) при включённом поиске по сундукам рамка поиска, а не золотая
                int found = StorageSearch.getInstance().togglePage(LayerCountManager.getInstance().getPageEntries());
                StorageSearch.getInstance().requestRefresh();
                CovOut.log(TAG + "поиск включён, искомых " + found);
                wait = 1200L;
            }
            case 19 ->
            {
                this.chestFrames(mc, "поиск включён (золотой нет)", new boolean[5]);
                shot(mc, "nestedinv-search");
                StorageSearch.getInstance().clear();
                wait = 1200L;
            }
            default ->
            {
                if (this.pending.get() > 0 && now < this.nextAt + 8000L)
                {
                    this.nextAt = now + 300L;
                    return false;
                }

                this.failed |= this.pixelFailed;
                CovOut.log(TAG + "итог: " + (this.failed ? "FAIL" : "OK"));
                return true;
            }
        }

        this.nextAt = now + wait;
        ++this.stage;
        return false;
    }

    private static String chestItems()
    {
        StringBuilder items = new StringBuilder("{Items:[");
        String[] raw = {
                "{Slot:0b,id:\"minecraft:shulker_box\",count:1,components:{\"minecraft:container\":[{slot:0,item:{id:\"minecraft:stone\",count:5}}]}}",
                "{Slot:1b,id:\"minecraft:shulker_box\",count:1,components:{\"minecraft:container\":[{slot:0,item:{id:\"minecraft:dirt\",count:5}}]}}",
                "{Slot:2b,id:\"minecraft:shulker_box\",count:1}",
                "{Slot:3b,id:\"minecraft:bundle\",count:1,components:{\"minecraft:bundle_contents\":[{id:\"minecraft:oak_planks\",count:3}]}}",
                "{Slot:4b,id:\"minecraft:white_shulker_box\",count:1,components:{\"minecraft:container\":[{slot:2,item:{id:\"minecraft:bundle\","
                        + "count:1,components:{\"minecraft:bundle_contents\":[{id:\"minecraft:glass\",count:2}]}}}]}}"};
        items.append(String.join(",", raw)).append("]}");
        return items.toString();
    }

    private Slot hotbarSlot(Minecraft mc, int index)
    {
        for (Slot slot : mc.player.containerMenu.slots)
        {
            if (slot.container instanceof Inventory && slot.getContainerSlot() == index)
            {
                return slot;
            }
        }

        throw new IllegalStateException("нет ячейки хотбара " + index);
    }

    private Slot chestSlot(Minecraft mc, int index)
    {
        for (Slot slot : mc.player.containerMenu.slots)
        {
            if (! (slot.container instanceof Inventory) && slot.getContainerSlot() == index)
            {
                return slot;
            }
        }

        throw new IllegalStateException("нет ячейки сундука " + index);
    }

    private void answers(Minecraft mc, String when, boolean[] want)
    {
        for (int i = 0; i < want.length; ++i)
        {
            ItemStack stack = mc.player.getInventory().getItem(i);
            boolean got = NeededInside.of(stack) != null;
            this.check(when + ": предмет " + i + (want[i] ? " нужен" : " не нужен"), got == want[i], "ответ " + got);
        }
    }

    private void chestAnswers(Minecraft mc, String when, boolean[] want)
    {
        for (int i = 0; i < want.length; ++i)
        {
            boolean got = NeededInside.of(this.chestSlot(mc, i).getItem()) != null;
            this.check(when + ": ячейка " + i + (want[i] ? " нужна" : " не нужна"), got == want[i], "ответ " + got);
        }
    }

    private void tooltips(Minecraft mc)
    {
        String prefix = Component.translatable("layerlist.tooltip.needed_inside", "\u0001", "\u0001", "\u0001").getString().split("\u0001")[0];

        for (int i = 0; i < WANT.length; ++i)
        {
            List<Component> lines = mc.player.getInventory().getItem(i).getTooltipLines(
                    net.minecraft.world.item.Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL);
            long n = lines.stream().filter(c -> c.getString().startsWith(prefix)).count();
            this.check("подсказка предмета " + i + (WANT[i] ? " со строкой «" + prefix.trim() + "»" : " без неё"),
                    WANT[i] ? n >= 1 : n == 0, "строк " + n + (n > 0 ? ": " + lines.get(lines.size() - 1).getString() : ""));
        }
    }

    private void frames(Minecraft mc, String when, boolean[] want)
    {
        List<Slot> slots = new ArrayList<>();

        for (int i = 0; i < want.length; ++i)
        {
            slots.add(this.hotbarSlot(mc, i));
        }

        this.sample(mc, when, slots, want);
    }

    private void chestFrames(Minecraft mc, String when, boolean[] want)
    {
        List<Slot> slots = new ArrayList<>();

        for (int i = 0; i < want.length; ++i)
        {
            slots.add(this.chestSlot(mc, i));
        }

        this.sample(mc, when, slots, want);
    }

    /** Снимок и проверка: у какой ячейки по левому краю стоит золотая рамка (на кромке 1 px GUI от ячейки). */
    private void sample(Minecraft mc, String when, List<Slot> slots, boolean[] want)
    {
        if (! (mc.gui.screen() instanceof AbstractContainerScreen<?> screen))
        {
            this.check(when + ": окно контейнера открыто для проверки рамок", false, "");
            return;
        }

        IMixinAbstractContainerScreen geo = (IMixinAbstractContainerScreen) screen;
        int left = geo.layerlist_getLeftPos();
        int top = geo.layerlist_getTopPos();
        double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        this.pending.incrementAndGet();
        net.minecraft.client.Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image ->
        {
            try (image)
            {
                for (int i = 0; i < slots.size(); ++i)
                {
                    Slot slot = slots.get(i);
                    int x = (int) ((left + slot.x - 1) * scale + scale / 2);
                    int y = (int) ((top + slot.y + 8) * scale);
                    int xi = (int) ((left + slot.x) * scale + scale / 2);
                    int pixel = image.getPixel(x, y) & 0xFFFFFF;
                    int inner = image.getPixel(xi, y) & 0xFFFFFF;
                    int gold = Theme.GOLD & 0xFFFFFF;
                    int goldSwapped = ((gold & 0xFF) << 16) | (gold & 0xFF00) | (gold >> 16);
                    boolean isGold = pixel == gold || pixel == goldSwapped;
                    boolean ok = isGold == want[i];
                    CovOut.log(TAG + (ok ? "OK   " : "FAIL ") + when + ": рамка у ячейки " + i + (want[i] ? " есть" : " нет")
                            + " (пиксель " + Integer.toHexString(pixel) + ", внутренний " + Integer.toHexString(inner) + ")");
                    this.pixelFailed |= ! ok;
                }
            }
            finally
            {
                this.pending.decrementAndGet();
            }
        });
    }

    private static void shot(Minecraft mc, String name)
    {
        java.nio.file.Path path = FabricLoader.getInstance().getGameDir().resolve("screenshots").resolve(name + ".png");
        net.minecraft.client.Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image ->
        {
            try (image)
            {
                java.nio.file.Files.createDirectories(path.getParent());
                image.writeToFile(path);
                CovOut.log(TAG + "снимок " + path);
            }
            catch (java.io.IOException | RuntimeException e)
            {
                CovOut.log(TAG + "снимок не записан: " + e);
            }
        });
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log(TAG + (ok ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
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
            CovOut.log(TAG + "команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
        StorageSearch.getInstance().clear();
        LayerListConfigs.HIGHLIGHT_SHULKERS_NEEDED.setBooleanValue(true);
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);

        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }
    }
}
