package com.aell.layerlist.easyplace;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.util.Chat;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Environment(EnvType.CLIENT)
public final class EasyPlaceModule
{
    public static final String STANDALONE_MOD_ID = "easyplacefixplus";

    /** Имя standalone-мода до переименования: у кого стоит он, тоже должен вытеснять модуль. */
    private static final String LEGACY_STANDALONE_MOD_ID = "easyplaceplus";

    /**
     * Первая версия Easy Place Fix+ с теми же правилами ваз, что у Material HUD: обычная узорчатая ваза (без черепков)
     * в любой записи — один предмет. У более старых вазы не ставятся и не набираются.
     */
    public static final String MIN_STANDALONE_VERSION = "1.0.23";

    private static final Logger LOGGER = LoggerFactory.getLogger("layerlist/easy-place");

    /** Предупреждение об устаревшем Easy Place Fix+ уже показано в этом запуске игры. */
    private static boolean warned;

    private EasyPlaceModule() {}

    public static boolean standalonePresent()
    {
        FabricLoader loader = FabricLoader.getInstance();

        return loader.isModLoaded(STANDALONE_MOD_ID) || loader.isModLoaded(LEGACY_STANDALONE_MOD_ID);
    }

    public static boolean isActive()
    {
        return ! standalonePresent() && LayerListConfigs.EP_ENABLED.getBooleanValue();
    }

    /**
     * Устаревший отдельный Easy Place Fix+: версия, которую надо показать игроку, либо {@code null} — мода нет,
     * он свежий или его версию не удалось разобрать. Старое имя {@code easyplaceplus} — всегда устаревшее.
     */
    public static String outdatedStandaloneVersion()
    {
        FabricLoader loader = FabricLoader.getInstance();
        ModContainer current = loader.getModContainer(STANDALONE_MOD_ID).orElse(null);

        if (current != null)
        {
            String version = current.getMetadata().getVersion().getFriendlyString();

            return isOlderThan(version, MIN_STANDALONE_VERSION) ? version : null;
        }

        ModContainer legacy = loader.getModContainer(LEGACY_STANDALONE_MOD_ID).orElse(null);

        return legacy != null ? legacy.getMetadata().getVersion().getFriendlyString() : null;
    }

    /**
     * Версия {@code version} старее {@code minimum}? Сравниваются только числа до первого «-» или «+»
     * («1.0.20-light.1+26.3» — это 1.0.20). Версию, которую не удалось разобрать, старой не считаем.
     */
    public static boolean isOlderThan(String version, String minimum)
    {
        int[] have = numbers(version);
        int[] need = numbers(minimum);

        if (have == null || need == null)
        {
            return false;
        }

        for (int i = 0; i < Math.max(have.length, need.length); ++i)
        {
            int a = i < have.length ? have[i] : 0;
            int b = i < need.length ? need[i] : 0;

            if (a != b)
            {
                return a < b;
            }
        }

        return false;
    }

    private static int[] numbers(String version)
    {
        if (version == null)
        {
            return null;
        }

        String core = version.trim();
        int cut = core.length();

        for (char mark : new char[]{'-', '+'})
        {
            int at = core.indexOf(mark);

            if (at >= 0 && at < cut)
            {
                cut = at;
            }
        }

        core = core.substring(0, cut);

        if (core.isEmpty())
        {
            return null;
        }

        String[] parts = core.split("\\.", -1);
        int[] out = new int[parts.length];

        try
        {
            for (int i = 0; i < parts.length; ++i)
            {
                out[i] = Integer.parseInt(parts[i]);
            }
        }
        catch (NumberFormatException e)
        {
            return null;
        }

        return out;
    }

    /**
     * Один раз за запуск игры, при первом тике с игроком в мире: если стоит устаревший Easy Place Fix+, пишет об этом
     * в чат (даже при выключенных сообщениях мода — это не отклик, а причина, почему вазы не ставятся) и в лог.
     */
    public static void onClientTick(Minecraft mc)
    {
        if (warned || mc.player == null || mc.level == null)
        {
            return;
        }

        warned = true;

        String version = outdatedStandaloneVersion();

        if (version != null)
        {
            LOGGER.warn("Easy Place Fix+ {} is outdated, update it to {} or newer: with the old version plain decorated pots"
                    + " are neither placed nor auto-transferred", version, MIN_STANDALONE_VERSION);
            Chat.sendAlways(Chat.tr("layerlist.message.epf_outdated", Chat.WARN, version, MIN_STANDALONE_VERSION));
        }
    }

    /** Только для проверок стенда: снова разрешить предупреждение. */
    public static void resetWarnedForTest()
    {
        warned = false;
    }
}
