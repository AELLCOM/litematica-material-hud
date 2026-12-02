package com.aell.layerlist.dev;

import com.aell.layerlist.storage.StorageIndex;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Режим {@code barrel54}: сервер, где бочка и сундук открываются окном на шесть рядов (жалоба 30.11.2026).
 *
 * <p>Бочка и сундук заперты ключом: ванильное окно сервер не откроет, и стенд вместо него сам открывает
 * игроку стандартное окно на 54 ячейки — так делают плагины. Клик настоящий ({@code useItemOn}),
 * экран сопоставляет {@code ContainerObserver}. Проверки:
 * <ul>
 * <li>бочка с окном на 54 записана целиком, вместе с предметом в 41-й ячейке;</li>
 * <li>одинарный сундук с окном на 54 — так же;</li>
 * <li>обычная бочка с окном на 27 записывается, как раньше;</li>
 * <li>чужое меню на один ряд после клика по бочке (меню плагина) не записывается.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class BarrelSizeTest implements CovJob
{
    private static final BlockPos BIG_BARREL = new BlockPos(400, 100, 0);
    private static final BlockPos BIG_CHEST = new BlockPos(402, 100, 0);
    private static final BlockPos PLAIN_BARREL = new BlockPos(404, 100, 0);
    private static final BlockPos GUI_BARREL = new BlockPos(406, 100, 0);
    private static final String LOCK = "{lock:{items:\"minecraft:bedrock\"}}";

    private int stage;
    private long nextAt;
    private boolean failed;

    @Override
    public String name()
    {
        return "barrel54 (бочка и сундук на 54 ячейки)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        MinecraftServer server = mc.getSingleplayerServer();

        if (server == null || mc.player == null)
        {
            return false;
        }

        server.execute(() -> {
            command(server, "forceload add 390 -10 420 20");
            command(server, "fill 396 99 -6 412 99 6 minecraft:stone");
            command(server, "fill 396 100 -6 412 106 6 minecraft:air");
            command(server, "setblock 400 100 0 minecraft:barrel[facing=south]" + LOCK);
            command(server, "setblock 402 100 0 minecraft:chest[facing=south]" + LOCK);
            command(server, "setblock 404 100 0 minecraft:barrel[facing=south]{Items:[{Slot:0b,id:\"minecraft:oak_planks\",count:7}]}");
            command(server, "setblock 406 100 0 minecraft:barrel[facing=south]" + LOCK);
            command(server, "gamemode creative @a");
            command(server, "clear @a");
            command(server, "tp @a 403.5 100 2.5 180 20");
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

        this.nextAt = now + 1000L;

        switch (this.stage)
        {
            case 0 ->
            {
                StorageIndex.getInstance().removeNonCanonical(StorageIndex.scope(mc), BlockPos.ZERO,
                        List.of(BIG_BARREL, BIG_CHEST, PLAIN_BARREL, GUI_BARREL));
                click(mc, BIG_BARREL);
            }
            case 1 -> open(mc, c -> sixRows(c, "Barrel"), bigContents("minecraft:moss_block", 12, "minecraft:stone", 5));
            case 2 -> Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), message -> {});
            case 3 ->
            {
                mc.player.closeContainer();
                this.nextAt = now + 300L;
            }
            case 4 ->
            {
                this.check("бочка на 54: записана целиком, с ячейкой 41",
                        Map.of("minecraft:moss_block", 12, "minecraft:stone", 5).equals(record(mc, BIG_BARREL)),
                        "бочка=" + record(mc, BIG_BARREL));
                click(mc, BIG_CHEST);
            }
            case 5 -> open(mc, c -> sixRows(c, "Chest"), bigContents("minecraft:cobblestone", 3, "minecraft:dirt", 9));
            case 6 ->
            {
                mc.player.closeContainer();
                this.nextAt = now + 300L;
            }
            case 7 ->
            {
                this.check("одинарный сундук на 54: записан целиком",
                        Map.of("minecraft:cobblestone", 3, "minecraft:dirt", 9).equals(record(mc, BIG_CHEST)),
                        "сундук=" + record(mc, BIG_CHEST));
                click(mc, PLAIN_BARREL);
            }
            case 8 ->
            {
                mc.player.closeContainer();
                this.nextAt = now + 300L;
            }
            case 9 ->
            {
                this.check("обычная бочка на 27: записана, как раньше",
                        Map.of("minecraft:oak_planks", 7).equals(record(mc, PLAIN_BARREL)),
                        "бочка=" + record(mc, PLAIN_BARREL));
                click(mc, GUI_BARREL);
            }
            case 10 ->
            {
                SimpleContainer gui = new SimpleContainer(9);
                gui.setItem(0, new ItemStack(Items.EMERALD, 1));
                open(mc, c -> (id, inv, p) -> new ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x1, id, inv, c, 1), gui);
            }
            case 11 ->
            {
                mc.player.closeContainer();
                this.nextAt = now + 300L;
            }
            case 12 ->
            {
                this.check("меню плагина на 9 ячеек после клика по бочке не записано",
                        record(mc, GUI_BARREL) == null, "бочка=" + record(mc, GUI_BARREL));
                CovOut.log("[barrel54] итог: " + (this.failed ? "FAIL" : "OK"));
                return true;
            }
            default -> { return true; }
        }

        ++this.stage;
        return false;
    }

    private interface Factory
    {
        AbstractContainerMenu create(int id, net.minecraft.world.entity.player.Inventory inv, net.minecraft.world.entity.player.Player player);
    }

    private static Factory sixRows(Container c, String title)
    {
        return (id, inv, p) -> ChestMenu.sixRows(id, inv, c);
    }

    private static SimpleContainer bigContents(String first, int firstCount, String last, int lastCount)
    {
        SimpleContainer c = new SimpleContainer(54);
        c.setItem(0, stack(first, firstCount));
        c.setItem(40, stack(last, lastCount));
        return c;
    }

    private static ItemStack stack(String id, int count)
    {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getValue(net.minecraft.resources.Identifier.parse(id)), count);
    }

    /** Сервер открывает игроку меню сам — как плагин, подменивший окно бочки. */
    private static void open(Minecraft mc, Function<Container, Factory> factory, Container contents)
    {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            Factory f = factory.apply(contents);
            player.openMenu(new SimpleMenuProvider(f::create, Component.literal("Barrel")));
        });
    }

    private static Map<String, Integer> record(Minecraft mc, BlockPos pos)
    {
        StorageIndex.Rec rec = StorageIndex.getInstance().get(StorageIndex.scope(mc), pos);

        return rec == null ? null : rec.counts;
    }

    private static void click(Minecraft mc, BlockPos pos)
    {
        Vec3 face = Vec3.atCenterOf(pos).add(0, 0, 0.5);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(face, Direction.SOUTH, pos, false));
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log("[barrel54] " + (ok ? "OK   " : "FAIL ") + what + " — " + detail);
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
            CovOut.log("[barrel54] команда не прошла (" + command + "): " + e);
        }
    }

    @Override
    public void close()
    {
    }
}
