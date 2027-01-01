package com.aell.layerlist.dev;

import com.aell.layerlist.easyplace.EasyPlaceModule;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.Util;

/**
 * Режим {@code epfwarn}: предупреждение об устаревшем Easy Place Fix+.
 *
 * <p>Чистая функция сравнения версий — на примерах из задачи. Потом по чату: в наборе со старым Easy Place Fix+
 * предупреждение пришло при входе в мир ровно один раз и не повторяется от лишних тиков; со свежим или без него — не
 * приходило. Ждут ли предупреждение, говорит переменная {@code LL_EPFWARN_EXPECT} ({@code 1} — да). В наборе с
 * предупреждением делает снимок открытого чата.
 */
@Environment(EnvType.CLIENT)
public final class EpfWarnTest implements CovJob
{
    private int stage;
    private long nextAt;
    private boolean failed;
    private boolean expect;
    private int before;

    @Override
    public String name()
    {
        return "epfwarn (предупреждение об устаревшем Easy Place Fix+)";
    }

    @Override
    public boolean begin(Minecraft mc)
    {
        this.expect = "1".equals(System.getenv("LL_EPFWARN_EXPECT"));
        String min = EasyPlaceModule.MIN_STANDALONE_VERSION;

        this.check("минимальная версия — 1.0.23", "1.0.23".equals(min), min);
        this.compare("1.0.20-light.1+26.3", true);
        this.compare("1.0.22", true);
        this.compare("1.0.23+26.3", false);
        this.compare("1.0.23-pots.2+26.3", false);
        this.compare("1.0.23", false);
        this.compare("1.0.24-light.1+26.3", false);
        this.compare("1.1.0", false);
        this.compare("2.0", false);
        this.compare("1.0", true);
        this.compare("abc", false);
        this.compare("1.x.3", false);
        this.compare("", false);
        this.compare("-light.1", false);
        this.compare(null, false);

        String found = EasyPlaceModule.outdatedStandaloneVersion();

        this.log("найденная устаревшая версия: " + found + ", ждём предупреждение: " + this.expect);
        this.check("мод найден как устаревший ровно тогда, когда ждём", (found != null) == this.expect, String.valueOf(found));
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
        if (mc.player == null || mc.level == null || Util.getMillis() < this.nextAt)
        {
            return false;
        }

        switch (this.stage)
        {
            case 0 ->
            {
                this.before = this.count(mc);
                this.log("сообщений с предупреждением в чате после входа в мир: " + this.before);
                this.check("при входе в мир предупреждение пришло " + (this.expect ? "ровно один раз" : "ни разу"),
                        this.before == (this.expect ? 1 : 0), String.valueOf(this.before));

                for (int i = 0; i < 5; ++i)
                {
                    EasyPlaceModule.onClientTick(mc);
                }

                int after = this.count(mc);

                this.check("лишние тики сообщение не повторяют", after == this.before, this.before + " -> " + after);
                mc.gui.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
                this.nextAt = Util.getMillis() + 900L;
            }
            case 1 ->
            {
                this.log("снимок чата" + (this.expect ? " с предупреждением" : " без предупреждения"));
                Screenshot.grab(mc, false);
                this.nextAt = Util.getMillis() + 700L;
            }
            case 2 ->
            {
                // Новый запуск игры: предупреждение снова разрешено и приходит ещё раз (если ждём). После снимка —
                // иначе на нём два одинаковых сообщения
                EasyPlaceModule.resetWarnedForTest();
                EasyPlaceModule.onClientTick(mc);
                EasyPlaceModule.onClientTick(mc);

                int after = this.count(mc);

                this.check("после сброса флага «показано» — ещё ровно одно (если ждём)",
                        after == this.before + (this.expect ? 1 : 0), this.before + " -> " + after);
                this.nextAt = Util.getMillis() + 300L;
            }
            default ->
            {
                mc.gui.setScreen(null);
                CovOut.log("[epfwarn] итог: " + (this.failed ? "FAIL" : "OK"));

                return true;
            }
        }

        ++this.stage;

        return false;
    }

    @Override
    public void close()
    {
    }

    private int count(Minecraft mc)
    {
        List<GuiMessage> all = KTrash.field(mc.gui.hud.getChat(), "allMessages");
        int n = 0;

        if (all != null)
        {
            for (GuiMessage message : all)
            {
                String text = message.content().getString();

                if (text.contains("Easy Place Fix+") && (text.contains("outdated") || text.contains("устарел")))
                {
                    ++n;
                }
            }
        }

        return n;
    }

    private void compare(String version, boolean older)
    {
        this.check("«" + version + "» старее " + EasyPlaceModule.MIN_STANDALONE_VERSION + ": " + older,
                EasyPlaceModule.isOlderThan(version, EasyPlaceModule.MIN_STANDALONE_VERSION) == older, "иначе");
    }

    private void log(String text)
    {
        CovOut.log("[epfwarn] " + text);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log("[epfwarn] " + (ok ? "OK   " : "FAIL ") + what + (ok ? "" : " — " + detail));
        this.failed |= ! ok;
    }
}
