package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.ghost.DigClear;
import com.aell.layerlist.ghost.HiddenGhosts;
import com.aell.layerlist.verify.LayerVerifier;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.RayTraceUtils;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.malilib.util.LayerMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Режим {@code digclear}: «Показывать только лишнее» (EP_DIG_CLEAR) рядом с «Не копать лишнего».
 * Схема 5×2×5: ряд из пяти камней, две ступени. В мире: камень как в схеме (A, C, D), земля вместо камня (B —
 * «не тот блок»), пусто (M — «пропущено»), ступень-близнец (S — «Не копать лишнего» её не даст сломать),
 * ступень, повёрнутая не так (ST — «не то состояние»), земля там, где в схеме воздух (W — «лишний»).
 * Проверяется: режим действует только при включённой опции и работающем «Не копать лишнего»; голограмма не
 * рисуется (счётчик отмен рисования у миксина на рендерер Litematica, снимки до и после); отмечены ровно
 * «лишний», «не тот блок», «не то состояние»; прицел идёт сквозь клетку голограммы к настоящему блоку за ней;
 * выключили — голограмма и проверка Ctrl+B как были.
 */
@Environment(EnvType.CLIENT)
public final class DigClearTest implements CovJob
{
    private static final BlockPos REF = new BlockPos(1180, 100, 0);
    private static final BlockPos TARGET = new BlockPos(1180, 100, 14);
    private static final BlockPos A = new BlockPos(0, 0, 2);
    private static final BlockPos B = new BlockPos(1, 0, 2);
    private static final BlockPos M = new BlockPos(2, 0, 2);
    private static final BlockPos C = new BlockPos(3, 0, 2);
    private static final BlockPos D = new BlockPos(4, 0, 2);
    private static final BlockPos S = new BlockPos(2, 0, 3);
    private static final BlockPos ST = new BlockPos(0, 0, 3);
    private static final BlockPos W = new BlockPos(3, 0, 0);
    private static final BlockPos[] OK_CELLS = {A, C, D, S};

    private static final String VIEW = "tp @a " + (TARGET.getX() + 2.5D) + " " + (TARGET.getY() + 3) + " "
            + (TARGET.getZ() + 8.5D) + " 180 35";
    private static final String DOWN = "tp @a " + (TARGET.getX() + 2.5D) + " " + (TARGET.getY() + 4) + " "
            + (TARGET.getZ() + 2.5D) + " 180 90";

    private int stage;

    /**
     * Общие с Easy Place Fix+ опции — как их правит экран настроек: с отдельным Easy Place Fix+ это его объекты
     * (их и читает {@code DigGuard.active()}), без него — свои.
     */
    private static final com.aell.layerlist.shaded.ui.SharedOptions SHARED =
            com.aell.layerlist.shaded.ui.SharedOptions.of("com.aell.easyplacefixplus.compat.EasyPlaceBridge");

    private static fi.dy.masa.malilib.config.options.ConfigBoolean shared(fi.dy.masa.malilib.config.options.ConfigBoolean own)
    {
        return SHARED.bool(own);
    }
    private long nextAt;
    private boolean failed;
    private int waits;
    private int hooksBefore;
    private int hooksAfterOff;
    private SchematicPlacement placement;
    private boolean epWas;
    private boolean easyPlaceWas;
    private boolean guardWas;
    private boolean epOnlyWas;
    private boolean clearWas;
    private boolean missingWas;
    private boolean wrongBlockWas;
    private boolean wrongStateWas;
    private boolean extraWas;
    private boolean verifyWas = true;

    @Override
    public String name()
    {
        return "DIGCLEAR («Показывать только лишнее»)";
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
        this.epWas = shared(LayerListConfigs.EP_ENABLED).getBooleanValue();
        this.easyPlaceWas = Configs.Generic.EASY_PLACE_MODE.getBooleanValue();
        this.guardWas = shared(LayerListConfigs.EP_DIG_GUARD).getBooleanValue();
        this.epOnlyWas = shared(LayerListConfigs.EP_DIG_GUARD_EP_ONLY).getBooleanValue();
        this.clearWas = LayerListConfigs.EP_DIG_CLEAR.getBooleanValue();
        this.missingWas = LayerListConfigs.VERIFY_MISSING.getBooleanValue();
        this.wrongBlockWas = LayerListConfigs.VERIFY_WRONG_BLOCK.getBooleanValue();
        this.wrongStateWas = LayerListConfigs.VERIFY_WRONG_STATE.getBooleanValue();
        this.extraWas = LayerListConfigs.VERIFY_EXTRA.getBooleanValue();
        this.check("по умолчанию выключена", ! LayerListConfigs.EP_DIG_CLEAR.getDefaultBooleanValue(), "");
        this.check("опция в списке настроек", LayerListConfigs.OPTIONS.contains(LayerListConfigs.EP_DIG_CLEAR), "");
        this.check("опции нет в общем списке с Easy Place Fix+", ! LayerListConfigs.EP_OPTIONS.contains(LayerListConfigs.EP_DIG_CLEAR), "");

        server.execute(() -> {
            command(server, "gamemode creative @a");
            command(server, "forceload add 1170 -10 1195 30");

            for (BlockPos o : new BlockPos[]{REF, TARGET})
            {
                command(server, fill(o, -2, -1, -2, 9, -1, 9, "minecraft:stone"));
                command(server, fill(o, -2, 0, -2, 9, 4, 9, "minecraft:air"));
            }

            for (BlockPos c : new BlockPos[]{A, B, M, C, D})
            {
                command(server, set(REF, c, "minecraft:stone"));
            }

            command(server, set(REF, S, "minecraft:oak_stairs[facing=north,shape=outer_left] strict"));
            command(server, set(REF, ST, "minecraft:oak_stairs[facing=north,shape=straight] strict"));
            command(server, "tp @a " + (REF.getX() + 2.5D) + " " + REF.getY() + " " + (REF.getZ() + 6.5D));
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
        long wait = 1200L;
        LayerVerifier verifier = LayerVerifier.getInstance();

        switch (this.stage)
        {
            case 0 ->
            {
                AreaSelection area = new AreaSelection();
                area.setName("dev-digclear");
                area.addSubRegionBox(new Box(REF, REF.offset(4, 1, 4), "main"), false);
                area.setExplicitOrigin(REF);
                LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area,
                        new LitematicaSchematic.SchematicSaveInfo(false, false, true, false), "dev", CovOut::log);
                this.placement = SchematicPlacement.createFor(schematic, TARGET, "dev-digclear", true, true);
                DataManager.getSchematicPlacementManager().addSchematicPlacement(this.placement, false);
                server.execute(() -> {
                    for (BlockPos c : new BlockPos[]{A, C, D})
                    {
                        command(server, set(TARGET, c, "minecraft:stone"));
                    }

                    command(server, set(TARGET, B, "minecraft:dirt"));
                    command(server, set(TARGET, W, "minecraft:dirt"));
                    command(server, set(TARGET, S, "minecraft:oak_stairs[facing=west,shape=outer_right] strict"));
                    command(server, set(TARGET, ST, "minecraft:oak_stairs[facing=south,shape=straight] strict"));
                    command(server, VIEW);
                });
                wait = 3000L;
            }
            case 1 ->
            {
                var world = SchematicWorldHandler.getSchematicWorld();

                if ((world == null || world.getBlockState(TARGET.offset(A)).isAir()) && ++this.waits < 40)
                {
                    this.nextAt = now + 250L;
                    return false;
                }

                // Режим выключен: всё как обычно
                shared(LayerListConfigs.EP_ENABLED).setBooleanValue(true);
                shared(LayerListConfigs.EP_DIG_GUARD).setBooleanValue(true);
                shared(LayerListConfigs.EP_DIG_GUARD_EP_ONLY).setBooleanValue(true);
                shared(LayerListConfigs.EP_DIG_GUARD_CORRECT).setBooleanValue(true);
                Configs.Generic.EASY_PLACE_MODE.setBooleanValue(true);
                LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(false);
                this.hooksBefore = DigClear.hooks();
                wait = 1500L;
            }
            case 2 ->
            {
                this.check("до: режим не действует", ! DigClear.on(), "");
                this.check("до: проверка блоков не запущена", ! verifier.isHighlighting(), "");
                this.check("до: клетка схемы для прицела не скрыта", ! HiddenGhosts.hidden(TARGET.offset(B)), "");
                this.check("до: рисование Litematica не отменялось", DigClear.hooks() == this.hooksBefore,
                        DigClear.hooks() + " / " + this.hooksBefore);
                CovOut.log("[digclear] снимок до");
                Screenshot.grab(mc, false);
                wait = 1500L;
            }
            case 3 ->
            {
                LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(true);
                this.hooksBefore = DigClear.hooks();
                wait = 3500L;
            }
            case 4 ->
            {
                if ((verifier.isScanning() || ! verifier.isHighlighting()) && ++this.waits < 80)
                {
                    this.nextAt = now + 250L;
                    return false;
                }

                this.check("режим действует", DigClear.on(), "");
                this.check("запасной путь не нужен", ! DigClear.fallback(), "");
                this.check("рисование Litematica отменяется (блоки, сущности, оверлей)", DigClear.hooks() > this.hooksBefore,
                        DigClear.hooks() + " / " + this.hooksBefore);
                this.check("проверка блоков запущена сама и досканировала", verifier.isHighlighting() && ! verifier.isScanning(), "");
                this.verifyMarks();
                this.check("сохранённые настройки проверки не тронуты",
                        LayerListConfigs.VERIFY_MISSING.getBooleanValue() == this.missingWas
                                && LayerListConfigs.VERIFY_WRONG_BLOCK.getBooleanValue() == this.wrongBlockWas
                                && LayerListConfigs.VERIFY_WRONG_STATE.getBooleanValue() == this.wrongStateWas
                                && LayerListConfigs.VERIFY_EXTRA.getBooleanValue() == this.extraWas, "");
                CovOut.log("[digclear] снимок во время режима");
                Screenshot.grab(mc, false);
                wait = 1500L;
            }
            case 5 ->
            {
                // Прицел вниз на клетку M: голограмма там спрятана, под ней — настоящий камень пола
                command(server, DOWN);
                wait = 1500L;
            }
            case 6 ->
            {
                BlockHitResult schematicHit = RayTraceUtils.traceToSchematicWorld(mc.player, 20.0D, true, false);
                boolean schematicMiss = schematicHit == null || schematicHit.getType() == HitResult.Type.MISS;
                HitResult real = mc.player.pick(20.0D, 1.0F, false);
                BlockPos realPos = real instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        ? hit.getBlockPos() : null;
                this.check("прицел идёт сквозь клетку голограммы (в схеме луч ничего не ловит)", schematicMiss,
                        schematicHit == null ? "" : schematicHit.getBlockPos().toShortString());
                this.check("прицел попадает в настоящий блок за ней", TARGET.offset(M).below().equals(realPos),
                        String.valueOf(realPos));
                this.check("клетка M для прицела скрыта", HiddenGhosts.hidden(TARGET.offset(M)), "");
                LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(false);
                wait = 400L;
            }
            case 7 ->
            {
                this.hooksAfterOff = DigClear.hooks();
                wait = 2500L;
            }
            case 8 ->
            {
                this.check("после: режим не действует", ! DigClear.on(), "");
                this.check("после: рисование Litematica больше не отменяется", DigClear.hooks() == this.hooksAfterOff,
                        DigClear.hooks() + " / " + this.hooksAfterOff);
                this.check("после: проверка блоков погашена вместе с режимом", ! verifier.isHighlighting(), "");
                BlockHitResult back = RayTraceUtils.traceToSchematicWorld(mc.player, 20.0D, true, false);
                this.check("после: прицел снова ловит голограмму", back != null && back.getType() == HitResult.Type.BLOCK
                        && TARGET.offset(M).equals(back.getBlockPos()), String.valueOf(back == null ? null : back.getBlockPos()));
                this.check("после: настройки проверки как были",
                        LayerListConfigs.VERIFY_MISSING.getBooleanValue() == this.missingWas
                                && LayerListConfigs.VERIFY_EXTRA.getBooleanValue() == this.extraWas, "");
                command(server, VIEW);
                wait = 1800L;
            }
            case 9 ->
            {
                CovOut.log("[digclear] снимок после");
                Screenshot.grab(mc, false);
                // Игрок сам включил проверку (Ctrl+B) до режима: она остаётся и после него
                this.check("Ctrl+B включила проверку", verifier.toggle() != null && verifier.isHighlighting(), "");
                wait = 2500L;
            }
            case 10 ->
            {
                this.check("Ctrl+B: «пропущено» показано", verifier.getVisible().get(LayerVerifier.Category.MISSING)
                        .contains(TARGET.offset(M)), "");
                LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(true);
                wait = 2500L;
            }
            case 11 ->
            {
                this.check("Ctrl+B + режим: «пропущено» не показано", verifier.isHighlighting()
                        && verifier.getVisible().get(LayerVerifier.Category.MISSING).isEmpty(), "");
                this.check("Ctrl+B + режим: «лишний» и «не тот» показаны", verifier.getVisible().get(LayerVerifier.Category.EXTRA)
                        .contains(TARGET.offset(W)) && verifier.getVisible().get(LayerVerifier.Category.WRONG_BLOCK)
                        .contains(TARGET.offset(B)), "");
                // Ctrl+B в режиме проверку не гасит: клавиша решает только, останется ли она после режима.
                // Два нажатия — проверка снова «своя», и после режима должна остаться
                verifier.toggle();
                this.check("Ctrl+B в режиме: подсветка не погасла", verifier.isHighlighting()
                        && verifier.getVisible().get(LayerVerifier.Category.EXTRA).contains(TARGET.offset(W)), "");
                verifier.toggle();
                LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(false);
                wait = 2500L;
            }
            case 12 ->
            {
                this.check("Ctrl+B после режима: проверка осталась", verifier.isHighlighting(), "");
                this.check("Ctrl+B после режима: «пропущено» вернулось", verifier.getVisible().get(LayerVerifier.Category.MISSING)
                        .contains(TARGET.offset(M)), "");
                verifier.stop();
                // «Только с Easy Place» и режим Easy Place выключен: «Не копать лишнего» молчит — и режим тоже
                Configs.Generic.EASY_PLACE_MODE.setBooleanValue(false);
                LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(true);
                wait = 1500L;
            }
            case 13 ->
            {
                this.check("«только с Easy Place», Easy Place выкл: режим не действует", ! DigClear.on(), "");
                shared(LayerListConfigs.EP_DIG_GUARD_EP_ONLY).setBooleanValue(false);
                wait = 1500L;
            }
            case 14 ->
            {
                this.check("«только с Easy Place» выкл: режим действует и без режима Easy Place", DigClear.on(), "");
                shared(LayerListConfigs.EP_DIG_GUARD).setBooleanValue(false);
                wait = 1500L;
            }
            case 15 ->
            {
                this.check("«Не копать лишнего» выкл: режим не действует", ! DigClear.on(), "");
                shared(LayerListConfigs.EP_DIG_GUARD).setBooleanValue(true);
                shared(LayerListConfigs.EP_ENABLED).setBooleanValue(false);
                wait = 1500L;
            }
            case 16 ->
            {
                this.check("Easy Place выкл: режим не действует", ! DigClear.on(), "");
                this.check("итоговая проверка блоков погашена", ! verifier.isHighlighting(), "");
                // «Проверка блоков» выключена в настройках (07.12.2026): режим ведёт проверку сам, а Ctrl+B в нём
                // ничего не меняет — раньше клавиша писала «останется после режима» и проверка шла с нуля
                this.verifyWas = LayerListConfigs.VERIFY_ENABLED.getBooleanValue();
                LayerListConfigs.VERIFY_ENABLED.setBooleanValue(false);
                shared(LayerListConfigs.EP_ENABLED).setBooleanValue(true);
                wait = 2500L;
            }
            case 17 ->
            {
                this.check("проверка выкл в настройках: режим действует, «лишний» подсвечен", DigClear.on() && verifier.isHighlighting()
                        && verifier.getVisible().get(LayerVerifier.Category.EXTRA).contains(TARGET.offset(W)), "");
                var reply = verifier.toggle();
                String said = reply != null && reply.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                        ? tr.getKey() : String.valueOf(reply);
                this.check("проверка выкл в настройках: Ctrl+B отвечает «выключена в настройках»",
                        said.equals("layerlist.message.verify_disabled"), said);
                this.check("проверка выкл в настройках: Ctrl+B подсветку не сбросила", verifier.isHighlighting()
                        && verifier.getVisible().get(LayerVerifier.Category.EXTRA).contains(TARGET.offset(W)), "");
                wait = 400L;
            }
            case 18 ->
            {
                // Через несколько тиков: проверка не остановлена и не начата с нуля
                this.check("проверка выкл в настройках: после Ctrl+B подсветка на месте", verifier.isHighlighting()
                        && verifier.getVisible().get(LayerVerifier.Category.EXTRA).contains(TARGET.offset(W)), "");
                LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(false);
                wait = 1500L;
            }
            case 19 ->
            {
                this.check("проверка выкл в настройках: после режима подсветка погашена", ! verifier.isHighlighting(), "");
                LayerListConfigs.VERIFY_ENABLED.setBooleanValue(this.verifyWas);
                wait = 300L;
            }
            default ->
            {
                CovOut.log("[digclear] итог: " + (this.failed ? "FAIL" : "OK"));
                return true;
            }
        }

        this.nextAt = now + wait;
        ++this.stage;
        return false;
    }

    /** Отмечены ровно «лишний», «не тот блок», «не то состояние»; «пропущено», верные и ступень-близнец — нет. */
    private void verifyMarks()
    {
        LayerVerifier verifier = LayerVerifier.getInstance();
        var visible = verifier.getVisible();
        List<BlockPos> extra = visible.get(LayerVerifier.Category.EXTRA);
        List<BlockPos> wrongBlock = visible.get(LayerVerifier.Category.WRONG_BLOCK);
        List<BlockPos> wrongState = visible.get(LayerVerifier.Category.WRONG_STATE);
        List<BlockPos> missing = visible.get(LayerVerifier.Category.MISSING);
        CovOut.log("[digclear] метки: лишних " + extra + ", не тот блок " + wrongBlock + ", не то состояние "
                + wrongState + ", пропущено " + missing + ", рамок сущностей " + verifier.getEntityMarks().size());
        this.check("отмечен «лишний» (земля там, где в схеме воздух)", extra.size() == 1 && extra.contains(TARGET.offset(W)), "");
        this.check("отмечен «не тот блок» (земля вместо камня)", wrongBlock.size() == 1 && wrongBlock.contains(TARGET.offset(B)), "");
        this.check("отмечено «не то состояние» (ступень повёрнута не так)",
                wrongState.size() == 1 && wrongState.contains(TARGET.offset(ST)), "");
        this.check("«пропущено» не отмечено", missing.isEmpty(), missing.toString());
        this.check("рамок сущностей нет", verifier.getEntityMarks().isEmpty(), "");

        List<BlockPos> all = new ArrayList<>(extra);
        all.addAll(wrongBlock);
        all.addAll(wrongState);
        all.addAll(missing);

        for (BlockPos ok : OK_CELLS)
        {
            this.check("не отмечен блок как в схеме / ступень-близнец " + ok.toShortString(), ! all.contains(TARGET.offset(ok)), "");
        }

        this.check("клетка «пропущено» (M) не отмечена", ! all.contains(TARGET.offset(M)), "");
    }

    private static String set(BlockPos origin, BlockPos c, String block)
    {
        BlockPos pos = origin.offset(c);
        return String.format(Locale.ROOT, "setblock %d %d %d %s", pos.getX(), pos.getY(), pos.getZ(), block);
    }

    private static String fill(BlockPos o, int x1, int y1, int z1, int x2, int y2, int z2, String block)
    {
        return String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", o.getX() + x1, o.getY() + y1, o.getZ() + z1,
                o.getX() + x2, o.getY() + y2, o.getZ() + z2, block);
    }

    private void check(String what, boolean ok, String detail)
    {
        CovOut.log("[digclear] " + (ok ? "OK   " : "FAIL ") + what + (ok || detail.isEmpty() ? "" : " — " + detail));
        this.failed |= ! ok;
    }

    private static void command(MinecraftServer server, String command)
    {
        if (server == null)
        {
            return;
        }

        server.execute(() -> {
            try
            {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
            }
            catch (RuntimeException e)
            {
                CovOut.log("[digclear] команда не прошла (" + command + "): " + e);
            }
        });
    }

    @Override
    public void close()
    {
        LayerVerifier.getInstance().stop();
        LayerListConfigs.VERIFY_ENABLED.setBooleanValue(this.verifyWas);
        LayerListConfigs.EP_DIG_CLEAR.setBooleanValue(this.clearWas);
        shared(LayerListConfigs.EP_DIG_GUARD).setBooleanValue(this.guardWas);
        shared(LayerListConfigs.EP_DIG_GUARD_EP_ONLY).setBooleanValue(this.epOnlyWas);
        shared(LayerListConfigs.EP_ENABLED).setBooleanValue(this.epWas);
        Configs.Generic.EASY_PLACE_MODE.setBooleanValue(this.easyPlaceWas);

        if (this.placement != null)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(this.placement);
        }
    }
}
