package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.core.LayerCountManager;
import com.aell.layerlist.schematics.gui.GuiSchematics;
import com.aell.layerlist.schematics.gui.materials.MaterialLine;
import com.aell.layerlist.schematics.gui.materials.MaterialsJob;
import com.aell.layerlist.schematics.library.LoadedSchematic;
import com.aell.layerlist.schematics.library.SchematicEntry;
import com.aell.layerlist.schematics.place.PlacementOps;
import com.aell.layerlist.shaded.ui.Ui;
import com.aell.layerlist.ui.kit.Button;
import com.aell.layerlist.ui.kit.ScrollList;
import com.aell.layerlist.ui.kit.Table;
import com.mojang.blaze3d.platform.InputConstants;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/**
 * Режим «k», 06.12.2026 ({@code LL_K_ONLY=scroll}): список «Материалов» не уводит игрока к выбранной строке.
 * Жалоба: «Если выбрать строку в Materials или отключить блок в списке, пользователя отправляет в низ списка,
 * и не удаётся пролистать список вверх». Причина — пересчёт строк (раз в секунду) заново выбирал строку так,
 * что список прокручивался к ней. Шаги: клик по строке настоящим кликом, колесо мимо неё, пересчёт
 * ({@code LayerCountManager.markDirty}) дважды — прокрутка и выбор (по ключу) не меняются; то же при
 * отключении блока в таблице схемы и в «Списке HUD»; а явные действия (клавиша «вниз», замена блока и её откат)
 * по-прежнему показывают строку.
 */
@Environment(EnvType.CLIENT)
final class KScrollKeep
{
    private static final String T = "прокрутка: ";
    private static final long ROWS_MS = 40_000L;

    private final DumpSchematics k;
    private @Nullable SchematicPlacement placement;
    private @Nullable Boolean hudBefore;

    /** Запомненное шагом: прокрутка и ключ выбранной строки. */
    private int before;
    private @Nullable String key;
    private int rowIndex;
    private int oakIndex;

    KScrollKeep(DumpSchematics k)
    {
        this.k = k;
    }

    private static DumpSchematics.Step step(String name, long timeoutMs, DumpSchematics.Action action)
    {
        return new DumpSchematics.Step(name, timeoutMs, action);
    }

    // ===== Сценарий =====

    List<DumpSchematics.Step> steps()
    {
        List<DumpSchematics.Step> s = new ArrayList<>();

        s.add(step(T + "окно как у владельца", 8_000L, this.k.window(2000, 1090, 3)));
        s.add(step(T + "«Библиотека»", 2_000L, mc -> this.k.setTab("LIBRARY")));
        s.add(step(T + "k-generated", 5_000L, mc -> this.k.selectGenerated()));
        s.add(step(T + "вкладка «Материалы»", 5_000L, mc -> this.showGenerated()));
        s.add(step(T + "строки схемы", ROWS_MS, mc -> this.rowsReady(false)));
        s.add(step(T + "размещение k-generated, HUD включён", 5_000L, mc -> this.place()));
        s.add(step(T + "таблица сверена с миром", ROWS_MS, mc -> this.rowsReady(true)));
        s.add(step(T + "таблица выше окна: прокручивать есть что", 3_000L, mc -> this.geometry()));

        // A: выбрали строку в начале, листаем вниз мимо неё, пересчёт — на месте
        s.add(step(T + "A: клик по строке 2", 3_000L, mc -> this.clickRow(1, true)));
        s.add(step(T + "A: строка выбрана", 3_000L, this.k.settleThen(250L, mc -> this.selectedIs(1))));
        s.add(step(T + "A: колесом вниз, строка ушла из окна", 3_000L, mc -> this.wheelAwayFromSelected(false)));
        s.add(step(T + "A: пересчёт 1", 10_000L, this.recalc()));
        s.add(step(T + "A: после пересчёта 1 прокрутка и выбор те же", 3_000L, mc -> this.same("A1", 0)));
        s.add(step(T + "A: пересчёт 2", 10_000L, this.recalc()));
        s.add(step(T + "A: после пересчёта 2 прокрутка и выбор те же", 3_000L, mc -> this.same("A2", 0)));
        s.add(step(T + "снимок: выбрана строка, список отлистан, после пересчёта на месте", 5_000L,
                KTrash.cleanShot(this.k, "scroll-keep-materials")));

        // B: выбрали строку в конце, листаем в начало — после пересчёта остаёмся вверху
        s.add(step(T + "B: колесом в конец", 3_000L, mc -> this.wheelEnd(true)));
        s.add(step(T + "B: клик по последней строке", 3_000L, mc -> this.clickRow(this.count() - 1, true)));
        s.add(step(T + "B: строка выбрана", 3_000L, this.k.settleThen(250L, mc -> this.selectedIs(this.count() - 1))));
        s.add(step(T + "B: колесом в начало, строка ушла из окна", 3_000L, mc -> this.wheelEnd(false) && this.remember("B: колесо в начало")));
        s.add(step(T + "B: пересчёт 1", 10_000L, this.recalc()));
        s.add(step(T + "B: после пересчёта 1 вверху, выбор тот же", 3_000L, mc -> this.same("B1", 0)));
        s.add(step(T + "B: пересчёт 2", 10_000L, this.recalc()));
        s.add(step(T + "B: после пересчёта 2 вверху, выбор тот же", 3_000L, mc -> this.same("B2", 0)));
        s.add(step(T + "снимок: после пересчёта список остался вверху", 5_000L, KTrash.cleanShot(this.k, "scroll-keep-top")));

        // C: отключение блока в таблице схемы
        s.add(step(T + "C: колесом в начало", 3_000L, mc -> this.wheelEnd(false)));
        s.add(step(T + "C: клик по строке 2", 3_000L, mc -> this.clickRow(1, true)));
        s.add(step(T + "C: строка выбрана", 3_000L, this.k.settleThen(250L, mc -> this.selectedIs(1))));
        s.add(step(T + "C: колесом до середины, строка ушла из окна", 3_000L, mc -> this.wheelToMiddle()));
        s.add(step(T + "C: «Отключить» выбранную строку", 10_000L, mc -> this.disable("disableRow")));
        s.add(step(T + "C: потухшая строка появилась", ROWS_MS, mc -> this.disabledAppeared(true)));
        s.add(step(T + "C: пересчёт 1", 10_000L, this.recalc()));
        s.add(step(T + "C: после отключения и пересчёта 1 список на месте", 3_000L, mc -> this.same("C1", Ui.ROW_H)));
        s.add(step(T + "C: пересчёт 2", 10_000L, this.recalc()));
        s.add(step(T + "C: после пересчёта 2 список на месте", 3_000L, mc -> this.same("C2", Ui.ROW_H)));
        s.add(step(T + "C: колесом вверх", 3_000L, mc -> this.wheelEnd(false)));
        s.add(step(T + "C: через 1,5 с всё ещё вверху", 8_000L, this.k.settleThen(1_500L, mc -> this.atTop("C"))));
        s.add(step(T + "C: включить блок обратно", 10_000L, mc -> this.enableBack()));
        s.add(step(T + "C: потухших строк нет", ROWS_MS, mc -> this.disabledAppeared(false)));

        // D: «Список HUD»
        s.add(step(T + "D: кнопка «Список HUD»", 3_000L, mc -> this.hudSource()));
        s.add(step(T + "D: строки списка HUD", ROWS_MS, mc -> this.hudReady()));
        s.add(step(T + "D: клик по строке 1", 3_000L, mc -> this.clickRow(0, true)));
        s.add(step(T + "D: строка выбрана", 3_000L, this.k.settleThen(250L, mc -> this.selectedIs(0))));
        s.add(step(T + "D: колесом до середины, строка ушла из окна", 3_000L, mc -> this.wheelToMiddle()));
        s.add(step(T + "D: «Отключить» выбранную строку", 10_000L, mc -> this.disable("disableHud")));
        s.add(step(T + "D: потухшая строка появилась", ROWS_MS, mc -> this.disabledAppeared(true)));
        s.add(step(T + "D: пересчёт 1", 10_000L, this.recalc()));
        s.add(step(T + "D: после отключения и пересчёта 1 список не прыгнул в конец", 3_000L, mc -> this.same("D1", Ui.ROW_H)));
        s.add(step(T + "D: пересчёт 2", 10_000L, this.recalc()));
        s.add(step(T + "D: после пересчёта 2 список на месте", 3_000L, mc -> this.same("D2", Ui.ROW_H)));
        s.add(step(T + "D: колесом вверх", 3_000L, mc -> this.wheelEnd(false)));
        s.add(step(T + "D: через 1,5 с всё ещё вверху", 8_000L, this.k.settleThen(1_500L, mc -> this.atTop("D"))));
        s.add(step(T + "D: включить блок обратно", 10_000L, mc -> this.enableBack()));
        s.add(step(T + "D: потухших строк нет", ROWS_MS, mc -> this.disabledAppeared(false)));
        s.add(step(T + "вернуться к схеме", 5_000L, mc -> this.showGenerated()));
        s.add(step(T + "строки схемы снова", ROWS_MS, mc -> this.rowsReady(true)));

        // F: Home / End на уже выбранной строке, когда список отлистан от неё (07.12.2026: раньше клавиша молчала,
        // а к строке возвращал пересчёт — теперь пересчёт список не двигает, подводит сама клавиша)
        s.add(step(T + "F: колесом в начало", 3_000L, mc -> this.wheelEnd(false)));
        s.add(step(T + "F: клик по строке 1", 3_000L, mc -> this.clickRow(0, true)));
        s.add(step(T + "F: строка выбрана", 3_000L, this.k.settleThen(250L, mc -> this.selectedIs(0))));
        s.add(step(T + "F: колесом в конец, строка ушла из окна", 3_000L, mc -> this.wheelEnd(true) && this.remember("F: колесо в конец")));
        s.add(step(T + "F: Home на выбранной первой строке", 3_000L, mc -> this.keyEdge(InputConstants.KEY_HOME, false, "Home, строка та же")));
        s.add(step(T + "F: End выбирает последнюю строку", 3_000L, mc -> this.keyEdge(InputConstants.KEY_END, true, "End, строка новая")));
        s.add(step(T + "F: колесом в начало, строка ушла из окна", 3_000L, mc -> this.wheelEnd(false) && this.remember("F: колесо в начало")));
        s.add(step(T + "F: End на выбранной последней строке", 3_000L, mc -> this.keyEdge(InputConstants.KEY_END, true, "End, строка та же")));

        // E: явные действия по-прежнему показывают строку
        s.add(step(T + "E: вверх и клик по последней видимой строке", 3_000L, mc -> this.clickLastVisible()));
        s.add(step(T + "E: строка выбрана", 3_000L, this.k.settleThen(250L, mc -> this.selectedIs(this.rowIndex))));
        s.add(step(T + "E: клавиша «вниз» у нижней границы окна сдвигает прокрутку", 3_000L, mc -> this.keyDown()));
        s.add(step(T + "E: замена блока: дубовые доски → еловые", 10_000L, mc -> this.replaceOak()));
        s.add(step(T + "E: новая строка видна в окне", ROWS_MS, mc -> this.replacedVisible()));
        s.add(step(T + "E: откат: строка дубовых досок", 10_000L, mc -> this.revertSpruce()));
        s.add(step(T + "E: после отката строка видна в окне", ROWS_MS, mc -> this.revertedVisible()));
        s.add(step(T + "уборка", 10_000L, mc -> this.tidy()));
        return s;
    }

    void cleanup()
    {
        this.tidy();
    }

    // ===== Доступ =====

    private @Nullable Object pane()
    {
        return KProbe.fieldNamedType(this.k.gui(), "MaterialsPane");
    }

    @SuppressWarnings("unchecked")
    private @Nullable Table<MaterialLine> table()
    {
        return KProbe.fieldOfType(this.pane(), Table.class);
    }

    private @Nullable ScrollList<MaterialLine> body()
    {
        Table<MaterialLine> table = this.table();
        return table == null ? null : table.body();
    }

    private int count()
    {
        ScrollList<MaterialLine> body = this.body();
        return body == null ? 0 : body.items().size();
    }

    /** Высота строки (в таблице «Материалов» все строки одной высоты, зазора нет). */
    private int rowH()
    {
        ScrollList<MaterialLine> body = this.body();
        return body == null || body.items().isEmpty() ? Ui.ROW_H : body.contentHeight() / body.items().size();
    }

    private int maxScroll()
    {
        ScrollList<MaterialLine> body = this.body();
        return body == null ? 0 : Math.max(0, body.contentHeight() - body.h());
    }

    private boolean busy()
    {
        MaterialsJob job = KProbe.fieldOfType(this.pane(), MaterialsJob.class);
        return job == null || job.running();
    }

    private boolean flag(String name)
    {
        Object pane = this.pane();

        try
        {
            java.lang.reflect.Field field = pane.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.getBoolean(pane);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "поле " + name + ": " + e);
            return true;
        }
    }

    private boolean isHud()
    {
        Object pane = this.pane();

        try
        {
            java.lang.reflect.Field field = pane.getClass().getDeclaredField("source");
            field.setAccessible(true);
            Object source = field.get(pane);
            return source != null && source.getClass().getSimpleName().equals("Hud");
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            return false;
        }
    }

    private @Nullable MaterialLine line(String lineKey)
    {
        ScrollList<MaterialLine> body = this.body();

        if (body != null)
        {
            for (MaterialLine line : body.items())
            {
                if (line.key().equals(lineKey))
                {
                    return line;
                }
            }
        }

        return null;
    }

    private @Nullable MaterialLine disabledLine()
    {
        ScrollList<MaterialLine> body = this.body();

        if (body != null)
        {
            for (MaterialLine line : body.items())
            {
                if (line.disabled())
                {
                    return line;
                }
            }
        }

        return null;
    }

    // ===== Подготовка =====

    private boolean showGenerated()
    {
        SchematicEntry entry = this.k.generated(".litematic");
        Object gui = this.k.gui();

        if (entry == null || gui == null)
        {
            return false;
        }

        try
        {
            KProbe.call(gui, "showMaterials", entry, null);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "«Материалы» на k-generated: " + e);
        }

        return true;
    }

    private boolean rowsReady(boolean verified)
    {
        if (this.pane() == null || this.busy() || this.count() < 3 || this.isHud())
        {
            return false;
        }

        return ! verified || this.flag("verifiedRows");
    }

    private boolean place()
    {
        SchematicEntry entry = this.k.generated(".litematic");
        LitematicaSchematic schematic = KProbe.fieldOfType(this.pane(), LitematicaSchematic.class);

        if (entry == null || schematic == null)
        {
            this.k.fail(T + "размещение: нет схемы");
            return true;
        }

        this.hudBefore = LayerListConfigs.HUD_ENABLED;
        LayerListConfigs.HUD_ENABLED = true;
        this.placement = PlacementOps.placeInFront(new LoadedSchematic(entry, schematic));
        LayerCountManager.getInstance().markDirty();
        this.k.ok(T + "размещение «" + this.placement.getName() + "» поставлено");
        return true;
    }

    private boolean geometry()
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null)
        {
            this.k.fail(T + "нет таблицы");
            return true;
        }

        this.k.info(T + "строк " + body.items().size() + ", высота строки " + this.rowH() + ", окно " + body.h()
                + ", содержимое " + body.contentHeight() + ", предел прокрутки " + this.maxScroll());
        this.k.check(T + "прокручивать есть что: хватит на 4 строки", this.maxScroll() >= this.rowH() * 4);
        return true;
    }

    // ===== Ввод =====

    /** Настоящий клик по строке {@code index} в колонке чисел (не по предмету: тот открывает выбор блока). */
    private boolean clickRow(int index, boolean makeVisible)
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null || index < 0 || index >= body.items().size())
        {
            this.k.fail(T + "клик: нет строки " + index);
            return true;
        }

        int h = this.rowH();

        if (makeVisible)
        {
            int top = index * h;
            body.setScroll(Math.max(0, Math.min(top, this.maxScroll())));
        }

        int y = body.y() + index * h - body.scroll() + h / 2;
        int x = body.x() + body.rowWidth() - 40;
        this.rowIndex = index;
        this.k.info(T + "клик по строке " + index + " в (" + x + ", " + y + "), прокрутка " + body.scroll());
        // Тосты («блок включён») стоят в правом нижнем углу и перехватывают клик — убираем перед кликом
        com.aell.layerlist.ui.kit.Toasts toasts = KProbe.fieldOfType(this.k.gui(), com.aell.layerlist.ui.kit.Toasts.class);

        if (toasts != null)
        {
            toasts.clear();
        }

        this.k.info(T + "тело таблицы (" + body.x() + ", " + body.y() + ", " + body.w() + "x" + body.h() + "), строка под курсором "
                + body.indexAt(x, y) + ", видима " + body.visible() + ", экран " + this.k.gui().width + "x" + this.k.gui().height);
        KInline.realClick(x, y);
        this.k.info(T + "сразу после клика выбрана строка " + body.selectedIndex() + ", экран " + this.k.gui().getClass().getSimpleName()
                + ", источник HUD: " + this.isHud());
        return true;
    }

    private boolean selectedIs(int index)
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null || body.selectedItem() == null)
        {
            this.k.fail(T + "строка " + index + " не выбралась");
            return true;
        }

        this.key = body.selectedItem().key();
        this.k.check(T + "выбрана строка " + index, index, body.selectedIndex());
        return true;
    }

    private boolean wheel(boolean up)
    {
        GuiSchematics gui = this.k.gui();
        ScrollList<MaterialLine> body = this.body();

        if (gui == null || body == null)
        {
            return false;
        }

        int was = body.scroll();
        gui.mouseScrolled(body.x() + body.w() / 2.0, body.y() + body.h() / 2.0, 0.0, up ? 1.0 : -1.0);
        return body.scroll() != was;
    }

    /** Листать колесом, пока выбранная строка не уйдёт из окна ({@code up}: в сторону начала). */
    private boolean wheelAwayFromSelected(boolean up)
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null)
        {
            return false;
        }

        int h = this.rowH();

        for (int i = 0; i < 80; ++i)
        {
            int top = body.selectedIndex() * h;
            boolean out = top + h <= body.scroll() || top >= body.scroll() + body.h();

            if (out)
            {
                break;
            }

            if (! this.wheel(up))
            {
                break;
            }
        }

        return this.remember("колесо ушло от выбранной строки");
    }

    private boolean wheelToMiddle()
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null)
        {
            return false;
        }

        int h = this.rowH();
        int target = this.maxScroll() / 2;

        boolean up = body.scroll() > target;

        for (int i = 0; i < 80 && (up ? body.scroll() > target : body.scroll() < target); ++i)
        {
            if (! this.wheel(up))
            {
                break;
            }
        }

        int top = body.selectedIndex() * h;
        this.k.check(T + "выбранная строка вне окна", top + h <= body.scroll() || top >= body.scroll() + body.h());
        return this.remember("колесо до середины");
    }

    private boolean wheelEnd(boolean toEnd)
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null)
        {
            return false;
        }

        for (int i = 0; i < 120 && this.wheel(! toEnd); ++i)
        {
            // колесо до упора
        }

        this.k.check(T + (toEnd ? "список в конце" : "список вверху"), toEnd ? this.maxScroll() : 0, body.scroll());
        return true;
    }

    private boolean remember(String what)
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null || body.selectedItem() == null)
        {
            this.k.fail(T + what + ": нет выбранной строки");
            return true;
        }

        this.before = body.scroll();
        this.key = body.selectedItem().key();
        int h = this.rowH();
        int top = body.selectedIndex() * h;
        boolean out = top + h <= body.scroll() || top >= body.scroll() + body.h();
        this.k.info(T + what + ": прокрутка " + this.before + " из " + this.maxScroll() + ", выбрана «" + this.key + "» ("
                + body.selectedIndex() + ")");
        this.k.check(T + what + ": выбранная строка вне окна", out);
        return true;
    }

    /** Пересчёт: счёт размещений помечен устаревшим; шаг ждёт, пока таблица получит новые строки, и ещё 0,3 с. */
    private DumpSchematics.Action recalc()
    {
        Object[] mark = {null};
        long[] at = {0L, 0L};

        return mc ->
        {
            ScrollList<MaterialLine> body = this.body();

            if (body == null)
            {
                return false;
            }

            long now = Util.getMillis();

            if (at[0] == 0L)
            {
                at[0] = now;
                mark[0] = body.items().isEmpty() ? null : body.items().getFirst();
                LayerCountManager.getInstance().markDirty();
                return false;
            }

            boolean fresh = mark[0] == null || ! body.items().isEmpty() && body.items().getFirst() != mark[0];

            if (fresh && at[1] == 0L)
            {
                at[1] = now + 1_300L;
            }

            return at[1] != 0L && now >= at[1];
        };
    }

    private boolean same(String what, int tolerance)
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null)
        {
            this.k.fail(T + what + ": нет таблицы");
            return true;
        }

        int expected = Math.min(this.before, this.maxScroll());
        this.k.check(T + what + ": прокрутка не изменилась (была " + this.before + ")", Math.abs(body.scroll() - expected) <= tolerance);
        this.k.info(T + what + ": прокрутка " + body.scroll() + ", ждали " + expected + ", предел " + this.maxScroll());
        MaterialLine selected = body.selectedItem();
        this.k.check(T + what + ": выбрана та же строка по ключу", this.key, selected == null ? "—" : selected.key());
        return true;
    }

    private boolean atTop(String what)
    {
        ScrollList<MaterialLine> body = this.body();
        this.k.check(T + what + ": список остался вверху", 0, body == null ? -1 : body.scroll());
        return true;
    }

    // ===== Отключение =====

    private boolean disable(String method)
    {
        Object pane = this.pane();
        ScrollList<MaterialLine> body = this.body();

        if (pane == null || body == null || body.selectedItem() == null)
        {
            this.k.fail(T + "отключение: нет выбранной строки");
            return true;
        }

        if (this.busy())
        {
            return false;
        }

        try
        {
            KProbe.call(pane, method, body.selectedItem());
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "отключение " + method + ": " + e);
        }

        return true;
    }

    private boolean disabledAppeared(boolean expected)
    {
        if (this.busy())
        {
            return false;
        }

        boolean has = this.disabledLine() != null;

        if (has != expected)
        {
            return false;
        }

        this.k.ok(T + (expected ? "потухшая строка появилась" : "потухших строк нет"));
        return true;
    }

    private boolean enableBack()
    {
        Object pane = this.pane();
        MaterialLine line = this.disabledLine();

        if (pane == null || line == null)
        {
            this.k.fail(T + "включение: потухшей строки нет");
            return true;
        }

        if (this.busy())
        {
            return false;
        }

        try
        {
            KProbe.call(pane, "enable", line);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "включение: " + e);
        }

        return true;
    }

    // ===== «Список HUD» =====

    private boolean hudSource()
    {
        Button hud = KProbe.button(this.pane(), "layerlist.schematics.materials.source.hud");

        if (hud == null)
        {
            this.k.fail(T + "кнопки «Список HUD» нет");
            return true;
        }

        KInline.realClick(hud.x() + hud.w() / 2.0, hud.y() + hud.h() / 2.0);
        return true;
    }

    private boolean hudReady()
    {
        if (! this.isHud() || this.busy() || this.count() < 3)
        {
            return false;
        }

        ScrollList<MaterialLine> body = this.body();
        body.setScroll(0);
        this.k.info(T + "«Список HUD»: строк " + this.count() + ", предел прокрутки " + this.maxScroll());
        this.k.check(T + "«Список HUD» выше окна", this.maxScroll() >= this.rowH() * 4);
        return true;
    }

    // ===== Явные действия =====

    private boolean clickLastVisible()
    {
        ScrollList<MaterialLine> body = this.body();

        if (body == null)
        {
            return false;
        }

        body.setScroll(0);
        int last = body.h() / this.rowH() - 1;
        return this.clickRow(last, false);
    }

    private boolean keyDown()
    {
        ScrollList<MaterialLine> body = this.body();
        Table<MaterialLine> table = this.table();
        GuiSchematics gui = this.k.gui();

        if (body == null || table == null || gui == null)
        {
            this.k.fail(T + "E: нет таблицы");
            return true;
        }

        int was = body.scroll();
        int index = body.selectedIndex();
        table.setFocused(true);
        KProbe.press(gui, InputConstants.KEY_DOWN);
        int h = this.rowH();
        int top = body.selectedIndex() * h;
        this.k.check(T + "E: «вниз» выбрало следующую строку", index + 1, body.selectedIndex());
        this.k.check(T + "E: прокрутка сдвинулась (" + was + " → " + body.scroll() + ")", body.scroll() > was);
        this.k.check(T + "E: следующая строка целиком в окне", top >= body.scroll() && top + h <= body.scroll() + body.h());
        return true;
    }

    /** Home / End: выбрана первая или последняя строка, и она целиком в окне — в том числе когда выбор не менялся. */
    private boolean keyEdge(int code, boolean last, String what)
    {
        ScrollList<MaterialLine> body = this.body();
        Table<MaterialLine> table = this.table();
        GuiSchematics gui = this.k.gui();

        if (body == null || table == null || gui == null)
        {
            this.k.fail(T + "F: нет таблицы");
            return true;
        }

        int was = body.scroll();
        table.setFocused(true);
        KProbe.press(gui, code);
        int h = this.rowH();
        int top = body.selectedIndex() * h;
        this.k.check(T + "F: " + what + " — выбрана " + (last ? "последняя" : "первая"), last ? this.count() - 1 : 0, body.selectedIndex());
        this.k.check(T + "F: " + what + " — строка целиком в окне (" + was + " → " + body.scroll() + ")",
                top >= body.scroll() && top + h <= body.scroll() + body.h());
        return true;
    }

    private boolean replaceOak()
    {
        Object pane = this.pane();
        ScrollList<MaterialLine> body = this.body();
        MaterialLine oak = this.line(DumpSchematics.id(net.minecraft.world.item.Items.OAK_PLANKS));

        if (pane == null || body == null || oak == null)
        {
            this.k.fail(T + "E: нет строки дубовых досок");
            return true;
        }

        if (this.busy())
        {
            return false;
        }

        this.oakIndex = body.items().indexOf(oak);
        // Список — к противоположному краю, чтобы новая строка (на месте дубовых досок) была вне окна
        body.setScroll(this.oakIndex * this.rowH() < this.maxScroll() / 2 ? this.maxScroll() : 0);
        this.k.info(T + "E: дубовые доски — строка " + this.oakIndex + ", прокрутка " + body.scroll());

        try
        {
            KProbe.call(pane, "replaceRow", oak, Blocks.SPRUCE_PLANKS);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "E: replaceRow: " + e);
        }

        return true;
    }

    private boolean visible(@Nullable MaterialLine line, String what)
    {
        ScrollList<MaterialLine> body = this.body();
        int index = line == null || body == null ? -1 : body.items().indexOf(line);

        if (index < 0)
        {
            return false;
        }

        int h = this.rowH();
        int top = index * h;
        this.k.info(T + what + ": строка " + index + ", прокрутка " + body.scroll() + ", окно " + body.h());
        this.k.check(T + what + ": строка целиком в окне", top >= body.scroll() && top + h <= body.scroll() + body.h());
        return true;
    }

    private boolean replacedVisible()
    {
        MaterialLine spruce = this.line(DumpSchematics.id(net.minecraft.world.item.Items.SPRUCE_PLANKS));

        if (this.busy() || spruce == null || spruce.replacedFrom().isEmpty())
        {
            return false;
        }

        return this.visible(spruce, "E: после замены");
    }

    private boolean revertSpruce()
    {
        Object pane = this.pane();
        ScrollList<MaterialLine> body = this.body();
        MaterialLine spruce = this.line(DumpSchematics.id(net.minecraft.world.item.Items.SPRUCE_PLANKS));

        if (pane == null || body == null || spruce == null)
        {
            this.k.fail(T + "E: нет строки еловых досок");
            return true;
        }

        if (this.busy())
        {
            return false;
        }

        body.setScroll(this.oakIndex * this.rowH() < this.maxScroll() / 2 ? this.maxScroll() : 0);

        try
        {
            KProbe.call(pane, "revertRow", spruce);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "E: revertRow: " + e);
        }

        return true;
    }

    private boolean revertedVisible()
    {
        MaterialLine oak = this.line(DumpSchematics.id(net.minecraft.world.item.Items.OAK_PLANKS));

        if (this.busy() || oak == null || ! oak.replacedFrom().isEmpty()
                || this.line(DumpSchematics.id(net.minecraft.world.item.Items.SPRUCE_PLANKS)) != null)
        {
            return false;
        }

        return this.visible(oak, "E: после отката");
    }

    // ===== Уборка =====

    private boolean tidy()
    {
        Object pane = this.pane();

        try
        {
            MaterialLine off = pane == null ? null : this.disabledLine();
            MaterialLine spruce = pane == null ? null : this.line(DumpSchematics.id(net.minecraft.world.item.Items.SPRUCE_PLANKS));

            if (off != null)
            {
                KProbe.call(pane, "enable", off);
            }

            if (spruce != null && ! spruce.replacedFrom().isEmpty())
            {
                KProbe.call(pane, "revertRow", spruce);
            }
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.info(T + "уборка правок: " + e);
        }

        if (this.placement != null && PlacementOps.all().contains(this.placement))
        {
            PlacementOps.remove(this.placement);
        }

        this.placement = null;

        if (this.hudBefore != null)
        {
            LayerListConfigs.HUD_ENABLED = this.hudBefore;
            this.hudBefore = null;
        }

        LayerCountManager.getInstance().markDirty();
        return true;
    }
}
