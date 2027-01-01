package com.aell.layerlist.easyplace;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.shaded.ui.SharedOptions;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.jetbrains.annotations.Nullable;

/**
 * «Не копать лишнего». Пока включён режим Easy Place в Litematica, левый клик не ломает
 * блоки вне области схемы и блоки, уже стоящие как в схеме: копать можно только
 * то, что схеме мешает — чужой или неверно вставший блок внутри области. Причина отказа
 * показывается строкой над хотбаром, не чаще раза в секунду.
 *
 * <p>С 13.10.2026 три части защиты включаются по отдельности: вне схемы, правильно стоящие и
 * «только в режиме Easy Place» (выключено — защита работает и без него). «Правильно стоящим»
 * считается и блок, отличный от схемы лишь тем, что установкой не задаётся: ступень-близнец
 * ({@link Stairs#sameShape}), соединения забора, {@code distance} листвы и т. п.
 *
 * <p>Собственные раскопки мода ({@link OwnDig}: почва, лёд под воду) под защиту не попадают: они ломают блок,
 * который схеме как раз не нужен.
 */
@Environment(EnvType.CLIENT)
public final class DigGuard
{
    private static final int HINT_INTERVAL_TICKS = 20;

    private static int lastHintTick = Integer.MIN_VALUE;

    private DigGuard() {}

    /**
     * Общие опции Easy Place (в том числе при отдельном Easy Place Fix+): без него это те же свои объекты,
     * с ним — его, как их и показывает экран настроек.
     */
    private static final SharedOptions SHARED = SharedOptions.of("com.aell.easyplacefixplus.compat.EasyPlaceBridge");

    /**
     * «Не копать лишнего» сейчас работает: защита включена, Easy Place включён, и (если так задано) включён режим
     * Easy Place Litematica. Читает общие опции, поэтому верно и когда Easy Place ведёт отдельный мод, у которого
     * {@link #blocks} здесь молчит. Клиентский поток.
     */
    public static boolean active()
    {
        return SHARED.bool(LayerListConfigs.EP_DIG_GUARD).getBooleanValue()
                && SHARED.bool(LayerListConfigs.EP_ENABLED).getBooleanValue()
                && (! SHARED.bool(LayerListConfigs.EP_DIG_GUARD_EP_ONLY).getBooleanValue() || easyPlaceOn());
    }

    /** «Правильно стоящие» включено (общая опция): только тогда {@link #keepsCorrect} что-то бережёт. */
    public static boolean guardsCorrect()
    {
        return SHARED.bool(LayerListConfigs.EP_DIG_GUARD_CORRECT).getBooleanValue();
    }

    /**
     * Эту клетку «Не копать лишнего» не даст сломать (при включённом {@link #guardsCorrect}), потому что блок в ней уже как в схеме (с точностью до того,
     * что установкой не задаётся). Шалкер и клетки вне схемы сюда не входят. Нужно подсветке «только лишнее»:
     * клетки, где копать нельзя, ей отмечать незачем.
     */
    public static boolean keepsCorrect(BlockState schematic, BlockState world, BlockPos pos, WorldSchematic schematicWorld)
    {
        if (world.getBlock() instanceof ShulkerBoxBlock)
        {
            return false;
        }

        BlockState wanted = ItemData.potFacingOf(schematic, world,
                ItemData.potAnyFacing(schematicWorld, pos, schematic) && ItemData.potSameSides(schematicWorld,
                        Minecraft.getInstance().level, pos));

        return ! wanted.isAir() && matches(wanted, world);
    }

    /** Удар по этой клетке надо отменить. */
    public static boolean blocks(BlockPos pos)
    {
        if (! LayerListConfigs.EP_DIG_GUARD.getBooleanValue() || ! EasyPlaceModule.isActive()
                || (LayerListConfigs.EP_DIG_GUARD_EP_ONLY.getBooleanValue() && ! easyPlaceOn())
                || OwnDig.at(pos))
        {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;

        if (level == null || player == null)
        {
            return false;
        }

        // Шалкер — склад игрока: поставил рядом со стройкой, опустошил, забирает. Ломать его
        // можно всегда, и вне области схемы тоже, иначе свой же ящик не поднять.
        if (level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock)
        {
            return false;
        }

        if (! SchematicTarget.insideSchematic(pos))
        {
            if (! LayerListConfigs.EP_DIG_GUARD_OUTSIDE.getBooleanValue())
            {
                return false;
            }

            hint(player, "layerlist.dig_guard.outside");
            EpDebug.say("копание " + EpDebug.at(pos) + " отменено: вне схемы");

            return true;
        }

        WorldSchematic schematic = schematicWorld();

        if (schematic == null || ! LayerListConfigs.EP_DIG_GUARD_CORRECT.getBooleanValue())
        {
            return false;
        }

        // Ваза без узора, повёрнутая не как в схеме, — тоже «как в схеме»; с чужим узором — нет
        BlockState wanted = ItemData.potFacingOf(schematic.getBlockState(pos), level.getBlockState(pos),
                ItemData.potAnyFacing(schematic, pos, schematic.getBlockState(pos))
                        && ItemData.potSameSides(schematic, level, pos));

        if (! wanted.isAir() && matches(wanted, level.getBlockState(pos)))
        {
            hint(player, "layerlist.dig_guard.correct");
            EpDebug.say("копание " + EpDebug.at(pos) + " отменено: блок уже как в схеме");

            return true;
        }

        return false;
    }

    /** Блок стоит как в схеме — с точностью до того, что установкой не задаётся. */
    static boolean matches(BlockState wanted, BlockState world)
    {
        return wanted == world || Stairs.sameShape(wanted, world)
                || Controllable.placementCannotChange(wanted, world);
    }

    /** Включён ли режим Easy Place самой Litematica. */
    static boolean easyPlaceOn()
    {
        try
        {
            return Configs.Generic.EASY_PLACE_MODE.getBooleanValue();
        }
        catch (RuntimeException | LinkageError e)
        {
            return false;
        }
    }

    private static void hint(LocalPlayer player, String key)
    {
        int now = player.tickCount;

        if (lastHintTick != Integer.MIN_VALUE && now - lastHintTick >= 0
                && now - lastHintTick < HINT_INTERVAL_TICKS)
        {
            return;
        }

        lastHintTick = now;
        player.displayClientMessage(Component.translatable(key), true);
    }

    private static @Nullable WorldSchematic schematicWorld()
    {
        try
        {
            return SchematicWorldHandler.getSchematicWorld();
        }
        catch (RuntimeException | LinkageError e)
        {
            return null;
        }
    }
}
