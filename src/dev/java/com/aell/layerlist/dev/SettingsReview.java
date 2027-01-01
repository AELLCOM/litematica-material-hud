package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.gui.GuiBase;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Util;
import org.lwjgl.sdl.SDLKeyboard;

/**
 * Режим {@code settings}: общее окно настроек ({@code aell-ui}) у всех наших модов, что стоят в клиенте (24.12.2026).
 * Открылось — SDL включил ввод текста; буквы, пришедшие как от окна, попали в поиск; закрылось — ввод выключен; двойной
 * щелчок по «Сбросить всё» ничего не сбрасывает. EPF+ и Zone Focus — отражением: класть их jar в {@code run/mods}.
 */
@Environment(EnvType.CLIENT)
public final class SettingsReview implements CovJob
{
    private static final String[][] SCREENS = {{"Material HUD", "com.aell.layerlist.config.GuiConfigs"},
            {"Easy Place Fix+", "com.aell.easyplacefixplus.config.GuiFixConfigs"}, {"Zone Focus", "com.aell.zonefocus.config.GuiZoneFocusConfigs"}};

    private final List<String[]> left = new ArrayList<>(List.of(SCREENS));
    private int phase;
    private long nextAt;
    private int ok;
    private int fails;
    private Screen screen;

    @Override
    public String name()
    {
        return "settings (окна настроек всех модов)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        this.nextAt = Util.getMillis() + 1500L;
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
        if (this.waiting())
        {
            return false;
        }

        if (this.left.isEmpty())
        {
            CovOut.log("[settings] итог: " + (this.fails == 0 ? "OK" : "FAIL") + ", проверок " + this.ok + ", провалов " + this.fails);
            return true;
        }

        try
        {
            this.run(mc, this.left.getFirst());
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            this.check(this.left.getFirst()[0] + ": шаг " + this.phase, false, e.toString());
            this.next(mc);
        }

        return false;
    }

    private void run(Minecraft mc, String[] of) throws ReflectiveOperationException
    {
        String mod = of[0];
        this.nextAt = Util.getMillis() + 700L;

        switch (this.phase++)
        {
            case 0 ->
            {
                Class<?> type;

                try
                {
                    type = Class.forName(of[1]);
                }
                catch (ClassNotFoundException e)
                {
                    CovOut.log("[settings] " + mod + ": не установлен, пропуск");
                    this.next(mc);
                    return;
                }

                this.screen = (Screen) type.getMethod("create", Screen.class, String.class).invoke(null, null, null);
                GuiBase.openGui(this.screen);
            }
            case 1 ->
            {
                this.check(mod + ": окно открыто", mc.gui.screen() == this.screen, String.valueOf(mc.gui.screen()));
                this.check(mod + ": ввод текста включён", SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle()), "");
                SupportTest.click(mc, this.field("searchX").getInt(this.screen) + this.field("searchW").getInt(this.screen) / 2,
                        this.field("panelY").getInt(this.screen) + 13);
                mc.keyboardHandler.textInput(mc.getWindow().handle(), "пл");
            }
            case 2 ->
            {
                this.check(mod + ": буквы попали в поиск", "пл".equals(this.field("search").get(this.screen)), "в поиске «" + this.field("search").get(this.screen) + "»");
                Screenshot.grab(mc, false);
            }
            case 3 ->
            {
                this.field("search").set(this.screen, "");
                int x = this.field("allResetX").getInt(this.screen) + this.field("allResetW").getInt(this.screen) / 2;
                int y = this.field("footerY").getInt(this.screen) + 5;
                LayerListConfigs.SHOW_SHORTFALL.setBooleanValue(! LayerListConfigs.SHOW_SHORTFALL.getDefaultBooleanValue());
                SupportTest.click(mc, x, y);
                SupportTest.click(mc, x, y);
                this.nextAt = Util.getMillis() + 150L;
            }
            case 4 ->
            {
                boolean asking = this.field("confirmAllUntil").getLong(this.screen) > Util.getMillis();
                this.check(mod + ": двойной щелчок по «Сбросить всё» только спрашивает", asking
                        && LayerListConfigs.SHOW_SHORTFALL.getBooleanValue() != LayerListConfigs.SHOW_SHORTFALL.getDefaultBooleanValue(), "спрашивает: " + asking);
                this.field("confirmAllUntil").setLong(this.screen, 0L);
                LayerListConfigs.SHOW_SHORTFALL.resetToDefault();
                GuiBase.openGui(null);
            }
            default ->
            {
                this.check(mod + ": после закрытия ввод текста выключен", ! SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle()), "");
                this.next(mc);
            }
        }
    }

    private void next(Minecraft mc)
    {
        this.left.removeFirst();
        this.phase = 0;

        if (mc.gui.screen() != null)
        {
            GuiBase.openGui(null);
        }
    }

    /** Поле общего окна: оно объявлено в {@code SettingsScreen}, предке окна каждого мода. */
    private Field field(String name) throws NoSuchFieldException
    {
        for (Class<?> type = this.screen.getClass(); type != null; type = type.getSuperclass())
        {
            try
            {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            }
            catch (NoSuchFieldException e)
            {
                // Выше по наследованию
            }
        }

        throw new NoSuchFieldException(name);
    }

    private void check(String what, boolean pass, String detail)
    {
        CovOut.log("[settings] " + (pass ? "OK   " : "FAIL ") + what + (detail.isEmpty() ? "" : " — " + detail));
        this.ok += pass ? 1 : 0;
        this.fails += pass ? 0 : 1;
    }

    @Override
    public void close()
    {
        GuiBase.openGui(null);
    }
}
