package com.aell.layerlist.dev;

import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.schematics.area.AreaCount;
import com.aell.layerlist.schematics.gui.GuiSchematics;
import com.aell.layerlist.schematics.library.SchematicEntry;
import com.aell.layerlist.schematics.place.PlacementEditorScreen;
import com.aell.layerlist.shaded.ui.Ui;
import com.aell.layerlist.ui.kit.Button;
import com.aell.layerlist.ui.kit.Dropdown;
import com.aell.layerlist.ui.kit.Layers;
import com.aell.layerlist.ui.kit.Modal;
import com.aell.layerlist.ui.kit.ScrollList;
import com.aell.layerlist.ui.kit.Table;
import com.aell.layerlist.ui.kit.TextInput;
import com.aell.layerlist.ui.kit.Widget;
import com.mojang.blaze3d.platform.InputConstants;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.malilib.util.LayerMode;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

/**
 * Режим «k», 24.12.2026 ({@code LL_K_ONLY=review}): исправления экрана «Схемы» по ревью. Двойной щелчок настоящей мышью по
 * файлу и по размещению; Enter при раскрытом списке в окне настроек не ставит схему; клавиши поля «Разбить на зоны» не
 * уходят списку файлов; эмодзи стирается целиком; «Считать до Y» ниже постройки — пустой список; номер текущего слоя у
 * схемы, размещённой дважды; «Анализ области» честно считает непрогруженное.
 */
@Environment(EnvType.CLIENT)
final class KReview
{
    private static final String T = "ревью: ";
    private static final long MS = 5_000L;

    private final DumpSchematics k;
    private final List<SchematicPlacement> made = new ArrayList<>();
    private int before;
    private boolean cutoffWas;
    private int cutoffYWas;

    KReview(DumpSchematics k)
    {
        this.k = k;
    }

    private static DumpSchematics.Step step(String name, long timeoutMs, DumpSchematics.Action action)
    {
        return new DumpSchematics.Step(T + name, timeoutMs, action);
    }

    List<DumpSchematics.Step> steps()
    {
        List<DumpSchematics.Step> s = new ArrayList<>();
        s.add(step("«Библиотека», k-generated", MS, mc -> this.k.setTab("LIBRARY") && this.k.selectGenerated()));
        s.add(step("два медленных щелчка по файлу", MS, this.slowClicks()));
        s.add(step("медленные щелчки схему не ставят", MS, this.k.settleThen(400L, mc -> this.k.check(T + "после двух медленных щелчков размещений столько же",
                this.before, count()) | true)));
        s.add(step("двойной щелчок по файлу", MS, mc -> this.doubleClickFile()));
        s.add(step("двойной щелчок по файлу ставит схему и открывает редактор", MS, this.k.settleThen(700L, mc -> this.placedByDoubleClick())));
        s.add(step("снимок: редактор после двойного щелчка", MS, mc -> { this.k.shot(mc, "review-1-double-click"); return true; }));
        s.add(step("назад на экран", MS, mc -> this.reopen()));
        s.add(step("«Размещения»: двойной щелчок по строке", MS, this.k.settleThen(600L, mc -> this.doubleClickPlacement())));
        s.add(step("двойной щелчок по размещению открывает редактор", MS, this.k.settleThen(600L, mc -> this.editorOpened())));
        s.add(step("снова экран", MS, mc -> this.reopen()));
        s.add(step("«Библиотека», файл выбран", MS, this.k.settleThen(400L, mc -> this.k.setTab("LIBRARY") && this.k.selectGenerated())));
        s.add(step("окно «Настройки»", MS, this.k.settleThen(300L, mc -> this.openSettings())));
        s.add(step("раскрыть список в окне", MS, this.k.settleThen(400L, mc -> this.openDropdown())));
        s.add(step("Enter и Delete при раскрытом списке", MS, this.k.settleThen(400L, mc -> this.keysUnderDropdown())));
        s.add(step("снимок: список в окне настроек", MS, mc -> { this.k.shot(mc, "review-2-dropdown"); return true; }));
        s.add(step("закрыть окно", MS, mc -> this.closeLayers()));
        s.add(step("клавиши в поле зон", MS, this.k.settleThen(300L, mc -> this.zoneField())));
        s.add(step("эмодзи в поле имени", MS, this.k.settleThen(300L, mc -> this.emoji())));
        s.add(step("номер слоя у схемы, размещённой дважды", MS, mc -> this.twoCopies()));
        s.add(step("«Материалы» с «Считать до Y» ниже постройки", MS, mc -> this.cutoffBelow()));
        s.add(step("таблица пуста и говорит почему", 40_000L, mc -> this.emptyAbove()));
        s.add(step("снимок: вся постройка выше границы", MS, this.k.settleShot("review-3-above-limit")));
        s.add(step("граница выше постройки", MS, mc -> this.cutoffAbove()));
        s.add(step("строки вернулись", 40_000L, mc -> this.rowsBack()));
        s.add(step("«Анализ области» и непрогруженные чанки", MS, mc -> this.areaCount(mc)));
        s.add(step("уборка", MS, mc -> this.tidy()));
        return s;
    }

    void cleanup()
    {
        this.tidy();
    }

    private static int count()
    {
        return DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().size();
    }

    private static @Nullable SchematicPlacement last()
    {
        List<SchematicPlacement> all = DataManager.getSchematicPlacementManager().getAllSchematicsPlacements();
        return all.isEmpty() ? null : all.getLast();
    }

    private @Nullable Layers layers()
    {
        return KProbe.fieldOfType(this.k.gui(), Layers.class);
    }

    /** Точка в середине строки {@code index} списка: высоты строк — из самого списка. */
    private static int[] point(ScrollList<?> list, int index)
    {
        int[] offsets = KTrash.field(list, "offsets");
        int top = offsets == null ? index * Ui.ROW_H : offsets[index];
        return new int[] { list.x() + Math.min(60, list.w() / 2), list.y() + top - list.scroll() + 5 };
    }

    private int @Nullable [] filePoint()
    {
        ScrollList<?> list = KProbe.fieldOfType(this.k.files(), ScrollList.class);
        return list == null || list.selectedIndex() < 0 ? null : point(list, list.selectedIndex());
    }

    // ===== Двойной щелчок =====

    private DumpSchematics.Action slowClicks()
    {
        long[] first = { 0L };

        return mc ->
        {
            int[] at = this.filePoint();

            if (at == null)
            {
                return false;
            }

            long now = net.minecraft.util.Util.getMillis();

            if (first[0] == 0L)
            {
                first[0] = now;
                this.before = count();
                KInline.realClick(at[0], at[1]);
                return false;
            }

            if (now - first[0] < 450L)
            {
                return false;
            }

            KInline.realClick(at[0], at[1]);
            return true;
        };
    }

    private boolean doubleClickFile()
    {
        int[] at = this.filePoint();

        if (at == null)
        {
            this.k.fail(T + "нет выбранной строки файла");
            return true;
        }

        this.before = count();
        KInline.realClick(at[0], at[1]);
        KInline.realClick(at[0], at[1]);
        return true;
    }

    private boolean placedByDoubleClick()
    {
        this.k.check(T + "двойной щелчок поставил схему", this.before + 1, count());
        this.k.check(T + "открыт редактор размещения (" + name(screen()) + ")", screen() instanceof PlacementEditorScreen);

        if (count() > this.before && last() != null)
        {
            this.made.add(last());
        }

        return true;
    }

    private static Object screen()
    {
        return Minecraft.getInstance().gui.screen();
    }

    private static String name(@Nullable Object screen)
    {
        return screen == null ? "экрана нет" : screen.getClass().getSimpleName();
    }

    private boolean reopen()
    {
        Minecraft.getInstance().gui.setScreen(null);
        GuiSchematics.open(null);
        return true;
    }

    private boolean doubleClickPlacement()
    {
        if (this.made.isEmpty())
        {
            this.k.fail(T + "размещения нет — щёлкать не по чему");
            return true;
        }

        this.k.setTab("PLACEMENTS");
        Object pane = KProbe.fieldNamedType(this.k.gui(), "PlacementsPane");

        try
        {
            KProbe.call(pane, "reload");
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "reload(): " + e);
        }

        Table<?> table = KTrash.field(pane, "table");

        // Строки встают на место в кадре: первый проход — только показать вкладку
        if (table == null || table.body().items().isEmpty() || table.body().h() <= 0)
        {
            return false;
        }

        List<?> rows = table.body().items();

        for (int i = 0; i < rows.size(); ++i)
        {
            if (KProbe.recordComponent(rows.get(i), SchematicPlacement.class) == this.made.getFirst())
            {
                int[] at = point(table.body(), i);
                // Имя, а не столбцы с галочками: те забирают щелчок себе
                at[0] = table.body().x() + table.body().w() * 2 / 5;
                KInline.realClick(at[0], at[1]);
                KInline.realClick(at[0], at[1]);
                return true;
            }
        }

        this.k.fail(T + "строки размещения в таблице нет");
        return true;
    }

    private boolean editorOpened()
    {
        this.k.check(T + "по двойному щелчку открыт редактор (" + name(screen()) + ")", screen() instanceof PlacementEditorScreen);
        return true;
    }

    // ===== Клавиши =====

    private boolean openSettings()
    {
        Button settings = KTrash.field(this.k.gui(), "settings");
        KProbe.pressDirect(settings);
        this.k.check(T + "окно настроек открыто", this.layers() != null && this.layers().top() instanceof Modal);
        return true;
    }

    private boolean openDropdown()
    {
        Layers layers = this.layers();
        List<?> rows = layers == null ? null : KTrash.field(layers.top(), "rows");
        Dropdown<?> found = null;

        for (Object row : rows == null ? List.of() : rows)
        {
            Object widget = KProbe.recordComponent(row, Widget.class);

            if (widget instanceof Dropdown<?> dropdown)
            {
                found = dropdown;
            }
            else if (KProbe.fieldOfType(widget, Dropdown.class) instanceof Dropdown<?> inner)
            {
                found = found == null ? inner : found;
            }
            else if (KProbe.fieldOfType(widget, Widget.class) instanceof Dropdown<?> inner)
            {
                found = found == null ? inner : found;
            }
        }

        if (found == null)
        {
            this.k.fail(T + "в окне настроек нет выпадающего списка");
            return true;
        }

        KInline.realClick(found.x() + found.w() / 2, found.y() + found.h() / 2);
        return true;
    }

    private boolean keysUnderDropdown()
    {
        Layers layers = this.layers();
        Object top = layers == null ? null : layers.top();
        this.k.check(T + "список раскрыт поверх окна (" + name(top) + ")", top != null && ! (top instanceof Modal));
        int placements = count();
        KTrash.realKey(InputConstants.KEY_DELETE);
        KTrash.realKey(InputConstants.KEY_BACKSPACE);
        KTrash.realKey(InputConstants.KEY_RETURN);
        this.k.check(T + "Enter при раскрытом списке схему не поставил", placements, count());
        this.k.check(T + "экран тот же (" + name(screen()) + ")", screen() instanceof GuiSchematics);
        this.k.check(T + "Delete не открыл удаление файла", layers == null || ! (layers.top() instanceof Modal modal)
                || ! KTrash.modalTitle(modal).equals(net.minecraft.client.resources.language.I18n.get("layerlist.schematics.delete.title")));
        return true;
    }

    private boolean closeLayers()
    {
        Layers layers = this.layers();

        for (int i = 0; layers != null && layers.top() != null && i < 5; ++i)
        {
            layers.close(layers.top());
        }

        return true;
    }

    /** Поле числа зон в фокусе: цифра идёт в него, Delete и Enter списку файлов не достаются. */
    private boolean zoneField()
    {
        TextInput[] fields = KTrash.field(this.k.previewPane(), "zoneFields");
        TextInput search = KTrash.field(this.k.files(), "search");

        if (fields == null || fields[0] == null || search == null)
        {
            this.k.fail(T + "полей зон или поиска нет");
            return true;
        }

        int placements = count();
        fields[0].setText("");
        fields[0].setFocused(true);
        Minecraft.getInstance().keyboardHandler.textInput(Minecraft.getInstance().getWindow().handle(), "4");
        String typed = fields[0].text();
        KTrash.realKey(InputConstants.KEY_DELETE);
        boolean asked = this.layers() != null && this.layers().top() != null;
        this.k.check(T + "цифра попала в поле зон", "4", typed);
        this.k.check(T + "поиск по файлам пуст", "", search.text());
        this.k.check(T + "Delete в поле не предлагает удалить файл", ! asked);
        this.k.check(T + "размещений столько же", placements, count());
        fields[0].setFocused(false);
        this.closeLayers();
        return true;
    }

    private boolean emoji()
    {
        TextInput search = KTrash.field(this.k.files(), "search");

        if (search == null)
        {
            return true;
        }

        search.setText("дом😀");
        search.setFocused(true);
        KTrash.realKey(InputConstants.KEY_BACKSPACE);
        this.k.check(T + "Backspace стёр эмодзи целиком", "дом", search.text());
        search.setText("a😀b");
        KTrash.realKey(InputConstants.KEY_LEFT);
        KTrash.realKey(InputConstants.KEY_LEFT);
        KTrash.realKey(InputConstants.KEY_DELETE);
        this.k.check(T + "стрелка перешагнула эмодзи, Delete стёр его целиком", "ab", search.text());
        search.setText("");
        search.setFocused(false);

        try
        {
            KProbe.call(this.k.files(), "clearSearch");
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            // Метода может не быть: пустой текст поиска и так показывает всю папку
        }

        return true;
    }

    // ===== Слои и таблица =====

    private boolean twoCopies()
    {
        if (this.made.isEmpty())
        {
            this.k.fail(T + "нет размещения — слои не проверить");
            return true;
        }

        SchematicPlacement first = this.made.getFirst();
        LitematicaSchematic schematic = first.getSchematic();
        BlockPos up = first.getOrigin().offset(12, 3, 0);
        SchematicPlacement second = SchematicPlacement.createFor(schematic, up, "ревью: копия выше", true, true);
        var manager = DataManager.getSchematicPlacementManager();
        manager.addSchematicPlacement(second, false);
        this.made.add(second);
        manager.setSelectedSchematicPlacement(second);
        var range = DataManager.getRenderLayerRange();
        range.setAxis(Direction.Axis.Y);
        range.setLayerMode(LayerMode.SINGLE_LAYER);
        range.setLayerSingle(up.getY());

        try
        {
            Method layer = Class.forName("com.aell.layerlist.schematics.gui.LayerDisableDialog").getDeclaredMethod("currentLayer", LitematicaSchematic.class);
            layer.setAccessible(true);
            this.k.check(T + "выбрана верхняя копия — её первый слой", 1, layer.invoke(null, schematic));
            manager.setSelectedSchematicPlacement(null);
            this.k.check(T + "копии спорят, ни одна не выбрана — слой не угадываем", 0, layer.invoke(null, schematic));
            first.toggleEnabled();
            this.k.check(T + "нижняя выключена — слой верхней", 1, layer.invoke(null, schematic));
            first.toggleEnabled();
        }
        catch (ReflectiveOperationException e)
        {
            this.k.fail(T + "currentLayer: " + e);
        }

        range.setLayerMode(LayerMode.ALL);
        manager.removeSchematicPlacement(second);
        this.made.remove(second);
        return true;
    }

    private boolean showMaterials()
    {
        SchematicEntry entry = this.k.generated(".litematic");

        try
        {
            KProbe.call(this.k.gui(), "showMaterials", entry, null);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "«Материалы»: " + e);
        }

        return true;
    }

    private boolean cutoffBelow()
    {
        this.cutoffWas = LayerListConfigs.MATERIAL_CUTOFF.getBooleanValue();
        this.cutoffYWas = LayerListConfigs.MATERIAL_CUTOFF_Y.getIntegerValue();
        LayerListConfigs.MATERIAL_CUTOFF_Y.setIntegerValue(this.made.isEmpty() ? 0 : this.made.getFirst().getOrigin().getY() - 5);
        LayerListConfigs.MATERIAL_CUTOFF.setBooleanValue(true);
        return this.showMaterials();
    }

    private @Nullable Object materials()
    {
        return KProbe.fieldNamedType(this.k.gui(), "MaterialsPane");
    }

    private boolean emptyAbove()
    {
        Object pane = this.materials();
        Boolean above = KTrash.field(pane, "aboveLimit");
        List<?> lines = KTrash.field(pane, "lines");

        if (above == null || ! above)
        {
            return false;
        }

        this.k.check(T + "строк нет: вся постройка выше границы", 0, lines == null ? -1 : lines.size());

        try
        {
            this.k.check(T + "и подсчёт на экране закончился", Boolean.FALSE.equals(KProbe.call(pane, "busy")));
            String text = String.valueOf(KProbe.call(pane, "emptyText"));
            this.k.check(T + "пустая таблица объясняет: " + text, text.contains(String.valueOf(LayerListConfigs.MATERIAL_CUTOFF_Y.getIntegerValue())));
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            this.k.fail(T + "emptyText: " + e);
        }

        return true;
    }

    private boolean cutoffAbove()
    {
        LayerListConfigs.MATERIAL_CUTOFF_Y.setIntegerValue(this.made.isEmpty() ? 300 : this.made.getFirst().getOrigin().getY() + 60);
        return this.showMaterials();
    }

    private boolean rowsBack()
    {
        List<?> lines = KTrash.field(this.materials(), "lines");
        Boolean verified = KTrash.field(this.materials(), "verifiedRows");

        if (lines == null || lines.isEmpty() || verified == null || ! verified)
        {
            return false;
        }

        this.k.check(T + "граница выше постройки — строки на месте", ! lines.isEmpty());
        return true;
    }

    // ===== «Анализ области» =====

    /** Полоса на сорок чанков: рядом чанки есть, дальний конец за прорисовкой. */
    private boolean areaCount(Minecraft mc)
    {
        BlockPos from = mc.player.blockPosition();
        AreaCount job = AreaCount.start(mc.level, List.of(new BoundingBox(from.getX(), from.getY(), from.getZ(), from.getX() + 40 * 16, from.getY(), from.getZ())));

        for (int i = 0; i < 200 && ! job.tick(20_000_000L); ++i)
        {
            Thread.onSpinWait();
        }

        this.k.check(T + "«Анализ области» видит непрогруженную часть: " + job.unloaded(), job.unloaded() > 0L);
        AreaCount near = AreaCount.start(mc.level, List.of(new BoundingBox(from.getX() - 8, from.getY() - 1, from.getZ() - 8, from.getX() + 8, from.getY(), from.getZ() + 8)));

        for (int i = 0; i < 200 && ! near.tick(20_000_000L); ++i)
        {
            Thread.onSpinWait();
        }

        this.k.check(T + "рядом всё прогружено", 0L, near.unloaded());
        return true;
    }

    private boolean tidy()
    {
        for (SchematicPlacement placement : this.made)
        {
            DataManager.getSchematicPlacementManager().removeSchematicPlacement(placement);
        }

        if (! this.made.isEmpty())
        {
            LayerListConfigs.MATERIAL_CUTOFF.setBooleanValue(this.cutoffWas);
            LayerListConfigs.MATERIAL_CUTOFF_Y.setIntegerValue(this.cutoffYWas);
        }

        this.made.clear();
        DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
        return true;
    }
}
