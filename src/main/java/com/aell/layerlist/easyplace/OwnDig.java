package com.aell.layerlist.easyplace;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import org.jetbrains.annotations.Nullable;

/**
 * Копание от имени мода: одна клетка за раз, теми же вызовами, что и удерж левой кнопки («Заменять почву»,
 * «Лёд вместо воды»).
 *
 * <p>Ваниль каждый тик, пока левая кнопка не нажата, зовёт {@code MultiPlayerGameMode.stopDestroyBlock()}
 * ({@code Minecraft.continueAttack}): прогресс обнуляется, а серверу уходит отмена посреди нашего копания. Ванильный
 * сервер это прощает — время он считает от начала удара, — но последовательность «начал, отменил, закончил» у обычного
 * игрока не бывает. Поэтому, пока копаем мы, эта отмена гасится миксином ({@link #holding}), а бросаем копание мы сами
 * ({@link #stop}).
 */
@Environment(EnvType.CLIENT)
public final class OwnDig
{
    private static @Nullable BlockPos pos;
    private static Direction face = Direction.UP;

    private OwnDig() {}

    /** Копаем мы: ванильная отмена «левая кнопка не нажата» к этому копанию не относится. */
    public static boolean holding()
    {
        return pos != null;
    }

    /** Эту клетку сейчас копаем мы. */
    public static boolean at(BlockPos other)
    {
        return pos != null && pos.equals(other);
    }

    /** Начать. {@code false} — нельзя (приключение, граница мира) или уже копаем другую клетку. */
    static boolean start(Minecraft mc, BlockPos target, Direction side)
    {
        if (pos != null || mc.gameMode == null || mc.player == null)
        {
            return false;
        }

        // Клетку называем до удара: «Не копать лишнего» и подбор инструмента спрашивают о ней из самого удара
        pos = target.immutable();
        face = side;
        Hands.sendSelectedSlot(mc);

        if (! mc.gameMode.startDestroyBlock(pos, face))
        {
            pos = null;

            return false;
        }

        punch(mc);

        return true;
    }

    /** Ещё один тик удара. */
    static void step(Minecraft mc)
    {
        if (pos == null || mc.gameMode == null || mc.player == null)
        {
            return;
        }

        if (mc.gameMode.continueDestroyBlock(pos, face))
        {
            punch(mc);
        }
    }

    /** Бросить недокопанное: серверу уходит отмена. Игрок сам бьёт левой кнопкой — его удар не трогаем. */
    static void stop(Minecraft mc)
    {
        if (pos == null)
        {
            return;
        }

        pos = null;

        if (mc.gameMode != null && mc.level != null && mc.player != null && ! mc.options.keyAttack.isDown())
        {
            mc.gameMode.stopDestroyBlock();
        }
    }

    /** Докопали либо сменился мир: отменять нечего. */
    static void clear()
    {
        pos = null;
    }

    /** Взмах — как у ванили при копании: свой видит анимацию, сервер получает пакет удара. */
    private static void punch(Minecraft mc)
    {
        mc.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        mc.player.connection.send(ServerboundPunchPacket.INSTANCE);
    }
}
