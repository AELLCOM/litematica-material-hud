package com.aell.ui.kit;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;

/**
 * Свои экраны остаются «мышиными» (Minecraft 26.4). С 26.4 игра на открытом экране при Tab, Enter, пробеле
 * и стрелках переходит во «ввод с клавиатуры»: прячет курсор и гасит наведение ванильных кнопок, пока мышь
 * не сдвинется на семь пикселей. Ванильные экраны так ходят по кнопкам; наши рисуют всё сами, и эти клавиши
 * у них заняты делом — поиск, списки, поля, сдвиг размещения. Без этого класса курсор пропадал бы на каждом
 * пробеле в поиске и на каждой стрелке в списке.
 *
 * <p>Тип ввода игра меняет в {@code KeyboardHandler.keyPress} до вызова экрана — и на нажатии, и на
 * отпускании. Событие Fabric «перед клавишей экрана» идёт сразу после: возвращаем «мышь» в том же событии,
 * до кадра, так что курсор не успевает мигнуть.
 */
@Environment(EnvType.CLIENT)
public final class MouseMode
{
    private MouseMode() {}

    /** Все экраны, чей класс лежит в {@code packagePrefix} (с точкой на конце), — «мышиные». */
    public static void register(String packagePrefix)
    {
        // События экрана Fabric заводит заново при каждом init (и при смене размера окна) — подписка тоже
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
        {
            if (! screen.getClass().getName().startsWith(packagePrefix))
            {
                return;
            }

            ScreenKeyboardEvents.beforeKeyPress(screen).register((shown, event) -> keep());
            ScreenKeyboardEvents.beforeKeyRelease(screen).register((shown, event) -> keep());
        });
    }

    /** Вернуть «ввод мышью», если клавиша только что увела игру во «ввод с клавиатуры». */
    public static void keep()
    {
        Minecraft mc = Minecraft.getInstance();

        if (! mc.getLastInputType().isMouse())
        {
            mc.setLastInputType(InputType.MOUSE);
        }
    }
}
