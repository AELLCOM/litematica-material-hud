package com.aell.layerlist.dev;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Режим {@code icewater}: опция «Лёд вместо воды» (просьба игрока 24.12.2026).
 *
 * <p>Выживание, встроенный сервер, настоящие пакеты. Каждая станция — ямка с клетками, где схема ждёт воду. Стенд раз в
 * тик зовёт обработчик Easy Place, как при зажатой клавише, и ждёт, пока клетки не совпадут со схемой. Проверяется:
 * блок встал залитым; чистая вода, пузыри, ламинария; порядок в столбе (вода над табличкой); вода не льётся, пока нет
 * стенки; нет льда / нет дна / «Шёлковое касание» / творческий режим; один щелчок без удержания; сколько льда ушло;
 * удар без лишней отмены (пакет ABORT); ничего лишнего вокруг. С jar EPF+ в {@code run/mods} проверяется его движок.
 */
@Environment(EnvType.CLIENT)
public final class IceWaterTest extends PitStand
{
    private static final String PICK = "hotbar.0 minecraft:diamond_pickaxe";
    private static final String ICE = "hotbar.1 minecraft:ice 64";
    private static final String SILK = "minecraft:netherite_pickaxe[enchantments={\"minecraft:silk_touch\":1}]";
    private static final String FAST = "hotbar.0 minecraft:netherite_pickaxe[enchantments={\"minecraft:efficiency\":5}]";

    private static Station one(String name, String state, String item)
    {
        return new Station(name).cell(2, 0, 2, state).pit(2, 2, 2, 2, 0).kit(PICK, ICE, "inventory.3 " + item).ice(1);
    }

    @Override
    List<Station> stations()
    {
        List<Station> out = new ArrayList<>();
        out.add(one("ступень в воде", "minecraft:oak_stairs[facing=south,waterlogged=true]", "minecraft:oak_stairs 8"));
        out.add(one("верхняя плита в воде", "minecraft:smooth_stone_slab[type=top,waterlogged=true]", "minecraft:smooth_stone_slab 8"));
        out.add(one("забор в воде", "minecraft:oak_fence[waterlogged=true]", "minecraft:oak_fence 8"));
        out.add(one("люк сверху в воде", "minecraft:oak_trapdoor[half=top,facing=north,waterlogged=true]", "minecraft:oak_trapdoor 8"));
        out.add(one("лестница на стене в воде", "minecraft:ladder[facing=north,waterlogged=true]", "minecraft:ladder 8"));
        out.add(one("настенная табличка в воде", "minecraft:oak_wall_sign[facing=north,waterlogged=true]", "minecraft:oak_sign 8"));
        out.add(one("сундук в воде", "minecraft:chest[facing=north,waterlogged=true]", "minecraft:chest 8"));
        out.add(new Station("ламинария и вода над ней").cell(2, 0, 2, "minecraft:kelp_plant").cell(2, 1, 2, "minecraft:kelp")
                .cell(2, 2, 2, "minecraft:water").pit(2, 2, 2, 2, 2).kit(PICK, ICE, "inventory.3 minecraft:kelp 8").want(Want.BLOCK)
                .at(2.5D, 3.0D, 1.5D).aim(2.5D, 0.9D, 2.9D).ice(3));
        out.add(new Station("бассейн 2×3").cell(2, 0, 2, "minecraft:water").cell(3, 0, 2, "minecraft:water").cell(2, 0, 3, "minecraft:water")
                .cell(3, 0, 3, "minecraft:water").cell(2, 0, 4, "minecraft:water").cell(3, 0, 4, "minecraft:water")
                .pit(2, 2, 3, 4, 0).kit(PICK, ICE));
        Station leaky = new Station("вода без одной стенки — ждёт").cell(2, 0, 2, "minecraft:water").pit(2, 2, 2, 2, 0)
                .world("3 0 2 minecraft:air").kit(PICK, ICE).want(Want.EMPTY).ice(0);
        leaky.ms = 2500L;
        out.add(leaky);
        Station closed = new Station("стенку достроили — вода налита").cell(2, 0, 2, "minecraft:water").world("3 0 2 " + WALL)
                .kit(PICK, ICE).ice(1);
        closed.same = true;
        out.add(closed);
        out.add(new Station("столб пузырей над песком душ").both("2 -1 2 minecraft:soul_sand").cell(2, 0, 2, "minecraft:water")
                .cell(2, 1, 2, "minecraft:water").pit(2, 2, 2, 2, 1).kit(PICK, ICE).at(2.5D, 2.0D, 1.5D).ice(2));
        out.add(new Station("вода над табличкой в воде").cell(2, 0, 2, "minecraft:oak_wall_sign[facing=north,waterlogged=true]")
                .cell(2, 1, 2, "minecraft:water").pit(2, 2, 2, 2, 1).kit(PICK, ICE, "inventory.3 minecraft:oak_sign 8")
                .at(2.5D, 2.0D, 1.5D).ice(2));
        Station hollow = one("снизу пусто, ведра нет — ждёт", "minecraft:oak_stairs[facing=south,waterlogged=true]", "minecraft:oak_stairs 8")
                .both("2 -1 2 minecraft:air").want(Want.EMPTY).ice(0);
        hollow.ms = 2500L;
        out.add(hollow);
        Station bucket = one("снизу пусто, ведро есть — прежний порядок", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8").kit("hotbar.2 minecraft:water_bucket").ice(0);
        bucket.same = true;
        out.add(bucket);
        Station none = one("льда нет, ведра нет — ждёт", "minecraft:oak_stairs[facing=south,waterlogged=true]", "minecraft:oak_stairs 8")
                .want(Want.EMPTY).ice(0);
        none.kit.remove(ICE);
        none.ms = 2500L;
        out.add(none);
        Station noneBucket = one("льда нет, ведро есть — прежний порядок", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8").kit("hotbar.2 minecraft:water_bucket").ice(0);
        noneBucket.kit.remove(ICE);
        noneBucket.same = true;
        out.add(noneBucket);
        Station silk = one("в хотбаре кирка с «Шёлковым касанием» — ломаем не ею", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8");
        silk.kit.set(0, "hotbar.0 " + SILK);
        out.add(silk);
        Station onlySilk = one("в хотбаре одно «Шёлковое касание» — лёд стоит и ждёт", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8").want(Want.ICE).ice(1);
        onlySilk.kit.clear();
        onlySilk.kit("weapon.offhand minecraft:ice 64", "inventory.3 minecraft:oak_stairs 8");

        for (int slot = 0; slot < 9; ++slot)
        {
            onlySilk.kit("hotbar." + slot + " " + SILK);
        }

        onlySilk.ms = 3000L;
        out.add(onlySilk);
        Station left = one("лёд остался с прошлого раза, своего льда нет", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8").world("2 0 2 minecraft:ice").ice(0);
        left.kit.remove(ICE);
        out.add(left);
        Station fast = one("кирка с «Эффективностью V» (лёд с одного удара)", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8");
        fast.kit.set(0, FAST);
        fast.aborts = 1;
        out.add(fast);
        Station click = one("один щелчок без удержания", "minecraft:oak_stairs[facing=south,waterlogged=true]", "minecraft:oak_stairs 8");
        click.click = true;
        out.add(click);
        Station air = one("вместе с «Не ставить блоки в воздух»", "minecraft:oak_stairs[facing=south,waterlogged=true]", "minecraft:oak_stairs 8");
        air.noAir = true;
        out.add(air);
        Station off = one("опция выключена, ведра нет — блок сухой", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8").want(Want.DRY).ice(0);
        off.option = false;
        off.ms = 2500L;
        out.add(off);
        Station creative = one("творческий режим — прежний порядок", "minecraft:oak_stairs[facing=south,waterlogged=true]", "minecraft:oak_stairs 8").ice(0);
        creative.mode = "creative";
        out.add(creative);
        // Находки вычитки 25.12.2026
        Station guarded = one("защита возвращает лёд — не бьём без конца", "minecraft:oak_stairs[facing=south,waterlogged=true]",
                "minecraft:oak_stairs 8").world("2 0 2 minecraft:ice").want(Want.ICE).ice(0).against().time(9000L)
                .check((world, o, player) -> this.strikes() > 0 && this.strikes() <= 4 ? null : "ударов " + this.strikes() + ", ждали от 1 до 4");
        out.add(guarded);
        out.add(new Station("лёд стоит, а стенки ещё нет — не ломаем").cell(2, 0, 2, "minecraft:water").pit(2, 2, 2, 2, 0)
                .world("3 0 2 minecraft:air", "2 0 2 minecraft:ice").kit(PICK, ICE).want(Want.ICE).ice(0).noDigs().time(2500L));
        out.add(one("снег в три слоя: лёд мимо не ставим", "minecraft:oak_stairs[facing=south,waterlogged=true]", "minecraft:oak_stairs 8")
                .world("2 0 2 minecraft:snow[layers=3]").want(Want.KEEP).ice(0).noDigs().time(2500L));
        out.add(new Station("голограммы только из инвентаря: лёд считается за воду").cell(2, 0, 2, "minecraft:water").pit(2, 2, 2, 2, 0)
                .kit(PICK, ICE).opt("GHOST_INVENTORY_ONLY", true).ice(1));
        return out;
    }

    @Override
    public String name()
    {
        return "icewater («Лёд вместо воды»)";
    }

    @Override
    String tag()
    {
        return "icewater";
    }

    @Override
    void setup()
    {
        both("EP_FIX_WATERLOGGED", true);
    }

    @Override
    void extra(Station s, int iceLeft)
    {
        if (s.ice >= 0 && s.mode.equals("survival") && s.kit.stream().anyMatch(row -> row.contains("minecraft:ice 64")))
        {
            this.check(s.name + " — льда ушло " + s.ice, 64 - iceLeft == s.ice, "ушло " + (64 - iceLeft));
        }
    }
}
