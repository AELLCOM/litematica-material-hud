package com.aell.layerlist.dev;

import com.aell.layerlist.schematics.export.PreviewPoster;
import com.aell.layerlist.schematics.gui.GuiSchematics;
import com.aell.layerlist.schematics.gui.export.ExportFormat;
import com.aell.layerlist.schematics.gui.export.ExportSource;
import com.aell.layerlist.schematics.gui.export.ExportWindow;
import com.aell.layerlist.schematics.gui.export.ExportsFolder;
import com.aell.layerlist.schematics.library.SchematicEntry;
import com.aell.layerlist.ui.kit.Layers;
import com.aell.layerlist.ui.kit.Toasts;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/**
 * {@code LL_K_ONLY=post} — снимки для поста о схемах. Для каждого файла из {@code LL_K_EXTRA}: «Библиотека» с
 * выбранной схемой, вкладка «Материалы» (GUI 3 и 2) и штатная выгрузка «Картинка» — постер с объёмной моделью
 * ({@link PreviewPoster}) и страницы списка. Картинки выгрузки — в {@code <выход>/post/<имя схемы>/}.
 *
 * <p>В «Библиотеке» виден список соседних файлов игрока: такой снимок в пост не годится, он — для проверки глазами.
 */
@Environment(EnvType.CLIENT)
final class KPost
{
    /** Таблица «Материалов» пересчитывается под новую схему — не снять строки прежней. */
    private static final long ROWS_SETTLE_MS = 2_500L;
    private static final long READY_SETTLE_MS = 400L;

    private final DumpSchematics k;
    private @Nullable ExportWindow window;
    private @Nullable Path before;
    private long readyAt;

    KPost(DumpSchematics k)
    {
        this.k = k;
    }

    List<DumpSchematics.Step> steps(List<SchematicEntry> listed, DumpSchematics.Action openMaterials)
    {
        List<DumpSchematics.Step> s = new ArrayList<>();
        Set<String> wanted = wanted();
        int n = 0;

        for (SchematicEntry entry : listed)
        {
            if (! wanted.contains(entry.fileName()))
            {
                continue;
            }

            String id = "post" + ++n;
            String what = "пост: " + entry.fileName() + ": ";
            s.add(new DumpSchematics.Step(what + "окно 2000×1090, GUI 3", 8_000L, this.k.window(2000, 1090, 3)));
            s.add(new DumpSchematics.Step(what + "«Библиотека»", 3_000L, mc -> this.k.setTab("LIBRARY")));
            s.add(new DumpSchematics.Step(what + "выбор", 5_000L, mc -> this.k.selectEntry(entry)));
            s.add(new DumpSchematics.Step(what + "модель", 90_000L, mc -> this.k.previewReadyFor(entry)));
            s.add(new DumpSchematics.Step(what + "снимок «Библиотеки»", 5_000L, this.k.settleShot(id + "-library")));
            s.add(new DumpSchematics.Step(what + "вкладка «Материалы»", 5_000L, openMaterials));
            s.add(new DumpSchematics.Step(what + "строки", 40_000L, this.rows()));
            s.add(new DumpSchematics.Step(what + "снимок «Материалов»", 5_000L, this.k.settleShot(id + "-materials-gui3")));
            s.add(new DumpSchematics.Step(what + "GUI 2", 8_000L, this.k.window(2000, 1090, 2)));
            s.add(new DumpSchematics.Step(what + "снимок «Материалов», GUI 2", 5_000L, this.k.settleShot(id + "-materials-gui2")));
            s.add(new DumpSchematics.Step(what + "снова «Библиотека»", 3_000L, mc -> this.k.setTab("LIBRARY")));
            s.add(new DumpSchematics.Step(what + "окно «Картинка»", 5_000L, mc -> this.open(entry)));
            s.add(new DumpSchematics.Step(what + "Enter, когда строки посчитаны", 60_000L, this::press));
            s.add(new DumpSchematics.Step(what + "выгрузка записана", 300_000L, mc -> this.written(entry)));
            s.add(new DumpSchematics.Step(what + "окно закрыто", 3_000L, this.k::closeExportDialog));
        }

        this.k.check("пост: схем из LL_K_EXTRA найдено", (long) wanted.size(), (long) n);
        return s;
    }

    /** Имена файлов из {@code LL_K_EXTRA} (папка или файлы через «;»), как их скопировал стенд. */
    private static Set<String> wanted()
    {
        Set<String> names = new HashSet<>();
        String extra = System.getenv("LL_K_EXTRA");

        for (String part : extra == null ? new String[0] : extra.split(";"))
        {
            Path source = Path.of(part.trim());

            try (Stream<Path> files = Files.isDirectory(source) ? Files.list(source) : Stream.of(source))
            {
                files.filter(file -> file.toString().endsWith(".litematic")).forEach(file -> names.add(file.getFileName().toString()));
            }
            catch (IOException e)
            {
                CovOut.log("пост: LL_K_EXTRA не читается: " + e);
            }
        }

        return names;
    }

    private DumpSchematics.Action rows()
    {
        long[] at = {0L};

        return mc ->
        {
            long now = Util.getMillis();
            at[0] = at[0] == 0L ? now : at[0];
            int rows = KProbe.materialRows(KProbe.fieldNamedType(this.k.gui(), "MaterialsPane"));

            if (rows <= 0 || now - at[0] < ROWS_SETTLE_MS)
            {
                return false;
            }

            this.k.info("пост: строк в «Материалах» — " + rows);
            return true;
        };
    }

    private boolean open(SchematicEntry entry)
    {
        GuiSchematics gui = this.k.gui();
        Layers layers = KProbe.fieldOfType(gui, Layers.class);
        Toasts toasts = KProbe.fieldOfType(gui, Toasts.class);

        if (gui == null || layers == null || toasts == null)
        {
            this.k.fail("пост: нет экрана «Схемы»");
            return true;
        }

        this.before = ExportsFolder.TestHooks.lastFile();
        this.readyAt = 0L;
        this.window = ExportWindow.open(new ExportWindow.Host(layers, toasts, () -> this.k.gui() == gui), title(entry), title(entry),
                List.of(ExportSource.schematic(entry)), 0, ExportFormat.PNG);
        return true;
    }

    private boolean press(Minecraft mc)
    {
        ExportWindow open = this.window;
        GuiSchematics gui = this.k.gui();

        if (open == null || gui == null)
        {
            this.k.fail("пост: окна выгрузки нет");
            return true;
        }

        if (! ExportWindow.TestHooks.sourceReady(open))
        {
            return false;
        }

        long now = Util.getMillis();
        this.readyAt = this.readyAt == 0L ? now : this.readyAt;

        if (now - this.readyAt < READY_SETTLE_MS)
        {
            return false;
        }

        KProbe.press(gui, InputConstants.KEY_RETURN);
        this.k.check("пост: выгрузка началась", ExportWindow.TestHooks.busy(open)
                || ! Objects.equals(this.before, ExportsFolder.TestHooks.lastFile()));
        return true;
    }

    private boolean written(SchematicEntry entry)
    {
        Path folder = ExportsFolder.TestHooks.lastFile();

        if (folder == null || folder.equals(this.before))
        {
            return false;
        }

        Path target = this.k.outDir().resolve("post").resolve(title(entry));
        int pictures = 0;

        try (Stream<Path> files = Files.list(folder))
        {
            Files.createDirectories(target);

            for (Path file : files.filter(path -> path.toString().endsWith(".png")).toList())
            {
                Files.copy(file, target.resolve(file.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                ++pictures;
            }
        }
        catch (IOException e)
        {
            this.k.fail("пост: выгрузка не скопирована: " + e);
            return true;
        }

        this.k.check("пост: постер на месте", Files.isRegularFile(target.resolve(PreviewPoster.FILE_NAME)));
        this.k.check("пост: список на месте", Files.isRegularFile(target.resolve("1.png")));
        this.k.info("пост: " + pictures + " картинок → " + target);
        return true;
    }

    private static String title(SchematicEntry entry)
    {
        return entry.fileName().replaceFirst("\\.litematic$", "");
    }
}
