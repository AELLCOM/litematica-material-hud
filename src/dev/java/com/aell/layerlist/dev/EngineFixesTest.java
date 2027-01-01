package com.aell.layerlist.dev;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Режим {@code epfix} (ревью 24.12.2026): по станции на каждую исправленную ошибку Easy Place — растяжка, свисающая лиана,
 * росянка и стебель тыквы, леса без кликов в воздух, поворот сразу после поршня, вещи в хотбаре творческого режима, почва,
 * полный шалкер, огонь у динамита, щит в левой руке, вода и вёдра, калитка, табличка, карта в рамке, стойка без опоры,
 * отказы сервера, ручные клики вдали от схемы. С jar EPF+ в {@code run/mods} проверяется его движок.
 */
@Environment(EnvType.CLIENT)
public final class EngineFixesTest extends PitStand
{
    @Override
    public String name()
    {
        return "epfix (исправления Easy Place по ревью)";
    }

    @Override
    String tag()
    {
        return "epfix";
    }

    @Override
    boolean entities()
    {
        return true;
    }

    @Override
    void setup()
    {
        for (String on : new String[] { "EP_FIX_WATERLOGGED", "EP_FIX_LIT", "EP_STRIP_LOGS", "EP_FINISH_TOOLS", "EP_ENTITIES", "EP_GIVE_UP_REFUSED" })
        {
            both(on, true);
        }
    }

    /** Станция на ровном полу: игрок перед клетками, лицом на юг. */
    private static Station flat(String name)
    {
        Station s = new Station(name).at(2.5D, 0.0D, 0.5D);
        s.option = false;
        return s;
    }

    private static Check block(int x, int y, int z, Block want)
    {
        return (world, o, player) -> world.getBlockState(o.offset(x, y, z)).is(want) ? null
                : "в " + x + " " + y + " " + z + " " + world.getBlockState(o.offset(x, y, z)) + ", а не " + want;
    }

    private static Check state(int x, int y, int z, String what, Predicate<BlockState> test)
    {
        return (world, o, player) -> test.test(world.getBlockState(o.offset(x, y, z))) ? null
                : what + ": " + world.getBlockState(o.offset(x, y, z));
    }

    private static Check count(String what, Predicate<ItemStack> item, int want)
    {
        return (world, o, player) -> {
            Inventory inventory = player.getInventory();
            int have = 0;

            for (int slot = 0; slot < inventory.getContainerSize(); ++slot)
            {
                have += item.test(inventory.getItem(slot)) ? inventory.getItem(slot).getCount() : 0;
            }

            return have == want ? null : what + ": " + have + " вместо " + want;
        };
    }

    private static <T extends Entity> List<T> near(ServerLevel world, BlockPos o, Class<T> type)
    {
        return world.getEntitiesOfClass(type, new AABB(o.getX(), o.getY() - 1, o.getZ() - 2, o.getX() + STEP, o.getY() + 6, o.getZ() + 9));
    }

    @Override
    List<Station> stations()
    {
        List<Station> out = new ArrayList<>();

        out.add(flat("растяжка: крюки и нить").both("0 0 3 " + WALL, "5 0 3 " + WALL)
                .cell(1, 0, 3, "minecraft:tripwire_hook[facing=east,attached=true]").cell(4, 0, 3, "minecraft:tripwire_hook[facing=west,attached=true]")
                .cell(2, 0, 3, "minecraft:tripwire").cell(3, 0, 3, "minecraft:tripwire").want(Want.BLOCK)
                .kit("hotbar.1 minecraft:tripwire_hook 8", "inventory.3 minecraft:string 8")
                .check(state(1, 0, 3, "крюк не натянут", b -> b.getValue(BlockStateProperties.ATTACHED) && b.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.EAST))
                .check(state(4, 0, 3, "крюк не натянут", b -> b.getValue(BlockStateProperties.ATTACHED) && b.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.WEST)));

        out.add(flat("лиана свисает ниже стены").both("2 2 4 " + WALL).cell(2, 2, 3, "minecraft:vine[south=true]")
                .cell(2, 1, 3, "minecraft:vine[south=true]").cell(2, 0, 3, "minecraft:vine[south=true]").kit("inventory.3 minecraft:vine 8"));

        out.add(flat("большая росянка со стеблем").both("2 -1 3 minecraft:clay").cell(2, 0, 3, "minecraft:big_dripleaf_stem[facing=north]")
                .cell(2, 1, 3, "minecraft:big_dripleaf_stem[facing=north]").cell(2, 2, 3, "minecraft:big_dripleaf[facing=north]")
                .kit("inventory.3 minecraft:big_dripleaf 8").sweep());

        // Колонну ставим с того конца, где есть опора, хотя взгляд упирается в другой (24.12.2026)
        out.add(new Station("ламинария в готовой воде, взгляд сверху").cell(2, 0, 2, "minecraft:kelp_plant")
                .cell(2, 1, 2, "minecraft:kelp").cell(2, 2, 2, "minecraft:water").pit(2, 2, 2, 2, 2)
                .world("2 0 2 minecraft:water", "2 1 2 minecraft:water", "2 2 2 minecraft:water").kit("inventory.3 minecraft:kelp 8")
                .want(Want.BLOCK).at(2.5D, 3.0D, 1.5D).aim(2.5D, 0.9D, 2.9D));
        out.add(flat("светящиеся ягоды, взгляд на кончик лозы").both("2 4 3 minecraft:stone")
                .cell(2, 3, 3, "minecraft:cave_vines_plant").cell(2, 2, 3, "minecraft:cave_vines_plant").cell(2, 1, 3, "minecraft:cave_vines")
                .kit("inventory.3 minecraft:glow_berries 8").want(Want.BLOCK).aim(2.5D, 1.5D, 3.5D));
        out.add(flat("прикреплённый стебель тыквы — обычный стебель").both("2 -1 3 minecraft:farmland[moisture=7]", "3 0 3 minecraft:pumpkin")
                .cell(2, 0, 3, "minecraft:attached_pumpkin_stem[facing=east]").kit("inventory.3 minecraft:pumpkin_seeds 8")
                .want(Want.KEEP).time(3000L).check(block(2, 0, 3, Blocks.PUMPKIN_STEM)));

        Station scaffolding = flat("леса столбом и мостиком, без кликов в воздух").cell(2, 0, 3, "minecraft:scaffolding[distance=0,bottom=false]")
                .cell(2, 1, 3, "minecraft:scaffolding[distance=0,bottom=false]").cell(2, 2, 3, "minecraft:scaffolding[distance=0,bottom=false]")
                .cell(3, 2, 3, "minecraft:scaffolding[distance=1,bottom=true]").cell(4, 2, 3, "minecraft:scaffolding[distance=2,bottom=true]")
                .kit("hotbar.0 minecraft:scaffolding 16").sweep();
        // Контур лесов — рамка с ножками: взгляд в середину клетки проходит её насквозь, пока леса не в руке
        scaffolding.slot = 0;
        scaffolding.noAir = true;
        out.add(scaffolding);

        out.add(flat("«Не поворачивать»: лишайник не на ту грань не садится").both("2 0 4 " + WALL, "1 0 3 " + WALL)
                .cell(2, 0, 3, "minecraft:glow_lichen[west=true]").kit("inventory.3 minecraft:glow_lichen 8")
                .opt("EP_NO_TURN", true).want(Want.EMPTY).time(2500L));
        out.add(flat("с поворотом тот же лишайник встаёт верно").both("2 0 4 " + WALL, "1 0 3 " + WALL)
                .cell(2, 0, 3, "minecraft:glow_lichen[west=true]").kit("inventory.3 minecraft:glow_lichen 8"));

        out.add(flat("поршни вперемешку с печами и ступенями").cell(0, 0, 3, "minecraft:piston[facing=east]").cell(1, 0, 3, "minecraft:furnace[facing=north]")
                .cell(2, 0, 3, "minecraft:piston[facing=south]").cell(3, 0, 3, "minecraft:oak_stairs[facing=south]")
                .cell(4, 0, 3, "minecraft:dropper[facing=west]").cell(5, 0, 3, "minecraft:blast_furnace[facing=east]")
                .cell(1, 1, 3, "minecraft:piston[facing=up]").cell(4, 1, 3, "minecraft:smoker[facing=north]")
                .kit("hotbar.0 minecraft:piston 8", "hotbar.1 minecraft:furnace 8", "hotbar.2 minecraft:oak_stairs 8", "hotbar.3 minecraft:dropper 8",
                        "hotbar.5 minecraft:blast_furnace 8", "hotbar.6 minecraft:smoker 8").time(15000L));
        out.add(flat("то же с «Позой на тик вперёд»").cell(0, 0, 3, "minecraft:piston[facing=east]").cell(1, 0, 3, "minecraft:furnace[facing=north]")
                .cell(2, 0, 3, "minecraft:piston[facing=south]").cell(3, 0, 3, "minecraft:oak_stairs[facing=south]")
                .cell(4, 0, 3, "minecraft:dropper[facing=west]").cell(5, 0, 3, "minecraft:blast_furnace[facing=east]")
                .cell(1, 1, 3, "minecraft:piston[facing=up]").cell(4, 1, 3, "minecraft:smoker[facing=north]")
                .kit("hotbar.0 minecraft:piston 8", "hotbar.1 minecraft:furnace 8", "hotbar.2 minecraft:oak_stairs 8", "hotbar.3 minecraft:dropper 8",
                        "hotbar.5 minecraft:blast_furnace 8", "hotbar.6 minecraft:smoker 8").opt("EP_POSE_AHEAD", true).time(15000L));

        Station creative = flat("творческий режим: свечу зажгли, вещи в хотбаре целы").mode("creative").world("2 0 3 minecraft:white_candle[lit=false]")
                .cell(2, 0, 3, "minecraft:white_candle[lit=true]").check(count("меч игрока", i -> i.is(Items.NETHERITE_SWORD), 9));

        for (int slot = 0; slot < 9; ++slot)
        {
            creative.kit("hotbar." + slot + " minecraft:netherite_sword[custom_data={n:" + slot + "}]");
        }

        out.add(creative);

        out.add(flat("земля вместо дёрна: свою землю не копаем").cell(2, 0, 3, "minecraft:grass_block").cell(3, 0, 3, "minecraft:grass_block")
                .kit("hotbar.0 minecraft:diamond_shovel", "hotbar.1 minecraft:dirt 16").opt("EP_REPLACE_SOIL", true).opt("EP_DIRT_FOR_GRASS", true)
                .want(Want.KEEP).sweep().time(4000L).noDigs().check(block(2, 0, 3, Blocks.DIRT)).check(block(3, 0, 3, Blocks.DIRT)));
        out.add(flat("почва: подзола нет — яму не роем").world("2 0 3 minecraft:dirt").cell(2, 0, 3, "minecraft:podzol")
                .kit("hotbar.0 minecraft:diamond_shovel").opt("EP_REPLACE_SOIL", true).want(Want.KEEP).time(2500L).noDigs().check(block(2, 0, 3, Blocks.DIRT)));
        out.add(flat("почва: подзол есть — меняем").world("2 0 3 minecraft:dirt").cell(2, 0, 3, "minecraft:podzol")
                .kit("hotbar.0 minecraft:diamond_shovel", "inventory.3 minecraft:podzol 4").opt("EP_REPLACE_SOIL", true));

        String full = "minecraft:red_shulker_box[container=[{slot:0,item:{id:\"minecraft:diamond\",count:5}}]]";
        Predicate<ItemStack> packed = i -> i.getItem() instanceof net.minecraft.world.item.BlockItem box
                && box.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock && i.has(DataComponents.CONTAINER)
                && i.get(DataComponents.CONTAINER).nonEmptyItems().iterator().hasNext();
        out.add(flat("полный шалкер в постройку не уходит").cell(2, 0, 3, "minecraft:red_shulker_box[facing=up]").kit("inventory.3 " + full)
                .want(Want.EMPTY).time(2500L).check(count("полный шалкер", packed, 1)));
        out.add(flat("пустой шалкер ставится, полный остаётся").cell(2, 0, 3, "minecraft:red_shulker_box[facing=up]")
                .kit("inventory.3 " + full, "inventory.5 minecraft:red_shulker_box").check(count("полный шалкер", packed, 1)));

        out.add(flat("огонь на динамите: динамит цел").both("2 0 3 minecraft:tnt").cell(2, 1, 3, "minecraft:fire")
                .kit("hotbar.0 minecraft:flint_and_steel").want(Want.KEEP).time(2500L).check(block(2, 0, 3, Blocks.TNT))
                .check((world, o, player) -> near(world, o, PrimedTnt.class).isEmpty() ? null : "динамит подожжён"));

        out.add(flat("щит в левой руке: бревно, грядка, тропинка").cell(1, 0, 3, "minecraft:stripped_oak_log[axis=y]").cell(2, 0, 3, "minecraft:farmland")
                .cell(3, 0, 3, "minecraft:dirt_path").kit("weapon.offhand minecraft:shield", "hotbar.0 minecraft:diamond_axe", "hotbar.1 minecraft:diamond_hoe",
                        "hotbar.2 minecraft:diamond_shovel", "inventory.3 minecraft:oak_log 8", "inventory.4 minecraft:dirt 8").sweep().time(12000L));

        Station under = flat("осушить блок под водой: чужую воду не черпаем").at(2.5D, 0.0D, 1.5D).pit(1, 1, 3, 4, 1)
                .cell(2, 0, 4, "minecraft:oak_stairs[facing=south]").kit("hotbar.0 minecraft:bucket 3").want(Want.KEEP).time(2500L)
                .check(count("пустые вёдра", i -> i.is(Items.BUCKET), 3));

        for (int x = 1; x <= 3; ++x)
        {
            for (int z = 1; z <= 4; ++z)
            {
                for (int y = 0; y <= 1; ++y)
                {
                    under.world(x + " " + y + " " + z + " " + (x == 2 && z == 4 && y == 0 ? "minecraft:oak_stairs[facing=south,waterlogged=true]" : "minecraft:water"));
                }
            }
        }

        out.add(under);
        out.add(flat("двойная плита воду не держит: ведро цело").world("2 0 3 minecraft:smooth_stone_slab[type=double]")
                .cell(2, 0, 3, "minecraft:smooth_stone_slab[type=bottom,waterlogged=true]").kit("hotbar.0 minecraft:water_bucket").want(Want.KEEP).time(2500L)
                .check(count("ведро воды", i -> i.is(Items.WATER_BUCKET), 1)));

        out.add(flat("«Не поворачивать»: калитку задом наперёд не открываем").world("2 0 3 minecraft:oak_fence_gate[facing=north,open=false]")
                .cell(2, 0, 3, "minecraft:oak_fence_gate[facing=north,open=true]").opt("EP_NO_TURN", true).want(Want.KEEP).time(2500L)
                .check(state(2, 0, 3, "калитка развернулась", b -> b.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.NORTH)));

        boolean[] opened = new boolean[1];
        out.add(flat("табличка из схемы: пустая сторона подписывается руками")
                .both("2 0 3 minecraft:oak_sign[rotation=0]{front_text:{messages:[\"a\",\"\",\"\",\"\"]}}").time(2500L)
                .act((mc, o, call) -> {
                    if (call == 2)
                    {
                        BlockPos sign = o.offset(2, 0, 3);
                        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(sign), Direction.NORTH, sign, false));
                    }

                    opened[0] |= mc.gui.screen() instanceof AbstractSignEditScreen;

                    if (call == 40 && mc.gui.screen() != null)
                    {
                        mc.gui.setScreen(null);
                    }
                }).check((world, o, player) -> opened[0] ? null : "окно таблички не открылось"));

        out.add(flat("в рамку — именно та карта").both("2 1 4 " + WALL)
                .summon("minecraft:item_frame 2.5 1.5 3.96875 {Facing:2b,block_pos:<2 1 3>,Item:{id:\"minecraft:filled_map\",count:1,components:{\"minecraft:map_id\":7}}}")
                .kit("hotbar.0 minecraft:filled_map[map_id=3]", "inventory.3 minecraft:filled_map[map_id=7]", "inventory.4 minecraft:item_frame 2")
                .aim(2.5D, 1.5D, 3.95D).time(6000L)
                .check((world, o, player) -> {
                    List<ItemFrame> frames = near(world, o, ItemFrame.class);
                    return frames.size() == 1 && new MapId(7).equals(frames.getFirst().getItem().get(DataComponents.MAP_ID)) ? null
                            : "рамок " + frames.size() + (frames.isEmpty() ? "" : ", внутри " + frames.getFirst().getItem().get(DataComponents.MAP_ID));
                }).check(count("чужая карта", i -> i.is(Items.FILLED_MAP) && new MapId(3).equals(i.get(DataComponents.MAP_ID)), 1)));

        out.add(flat("стойка в воздухе: не сыплем стойками").both("2 2 4 " + WALL).summon("minecraft:armor_stand 2.5 2.0 3.5 {NoGravity:1b}")
                .kit("inventory.3 minecraft:armor_stand 3").aim(2.5D, 2.8D, 3.5D).time(4000L)
                .check((world, o, player) -> near(world, o, ArmorStand.class).isEmpty() ? null : "стоек на полу " + near(world, o, ArmorStand.class).size()));

        out.add(flat("отказы сервера: обычный камень тоже бросаем").cell(2, 0, 3, "minecraft:stone").kit("hotbar.0 minecraft:stone 64").want(Want.EMPTY)
                .against().time(6000L).check((world, o, player) -> this.tap.clicks <= 9 ? null : "кликов " + this.tap.clicks + ", а после шести отказов их быть не должно"));

        boolean[] held = {false};
        out.add(flat("руками вдали от схемы: камень ставится, рычаг щёлкает").both("2 0 3 minecraft:stone")
                .world("3 0 -4 minecraft:lever[face=floor,facing=north,powered=false]").kit("hotbar.4 minecraft:stone 8").look(180.0F, 60.0F).time(3500L)
                .act((mc, o, call) -> {
                    // Взгляд на север, мимо ямок: сначала пол (блок встаёт сверху), потом рычаг. Дальше двух клеток от схемы:
                    // ближе Litematica запрещает ставить сама (placementRestrictionInEffect). Щелчок обязан дойти и до её клавиши
                    // В настройках стенда кнопка бывает пустой (записаны другой версией игры) — берём обычную
                    if (call == 1 && fi.dy.masa.litematica.config.Hotkeys.EASY_PLACE_ACTIVATION.getKeybind().getKeys().isEmpty())
                    {
                        fi.dy.masa.litematica.config.Hotkeys.EASY_PLACE_ACTIVATION.getKeybind().resetToDefault();
                        fi.dy.masa.malilib.event.InputEventHandler.getKeybindManager().updateUsedKeys();
                    }

                    held[0] |= call >= 8 && call <= 16 && fi.dy.masa.litematica.config.Hotkeys.EASY_PLACE_ACTIVATION.getKeybind().isKeybindHeld();

                    look(mc, call < 30 ? new Vec3(o.getX() + 1.5D, o.getY(), o.getZ() - 2.5D) : new Vec3(o.getX() + 3.5D, o.getY() + 0.2D, o.getZ() - 3.5D));

                    if (call == 8 || call == 38)
                    {
                        press(mc, true);
                    }
                    else if (call == 11 || call == 41)
                    {
                        press(mc, false);
                    }
                }).check(block(1, 0, -3, Blocks.STONE)).check(state(3, 0, -4, "рычаг не щёлкнул", b -> b.is(Blocks.LEVER) && b.getValue(BlockStateProperties.POWERED)))
                .check((world, o, player) -> held[0] ? null : "клавиша Easy Place щелчка не увидела"));

        return out;
    }

    private static void look(Minecraft mc, Vec3 at)
    {
        Vec3 way = at.subtract(mc.player.getEyePosition(1.0F));
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.sqrt(way.x * way.x + way.z * way.z))));
    }

    /** Настоящая мышь щёлкает между тиками, а не посреди тика: через очередь игры. */
    private static void press(Minecraft mc, boolean down)
    {
        java.util.concurrent.CompletableFuture.runAsync(() -> mc.execute(() -> right(mc, down)));
    }

    /** Правая кнопка настоящим путём мыши: её видят и игра, и клавиши malilib. */
    private static void right(Minecraft mc, boolean press)
    {
        DevInput.onButton(mc.mouseHandler, mc.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0),
                press ? InputConstants.PRESS : InputConstants.RELEASE);
    }
}
