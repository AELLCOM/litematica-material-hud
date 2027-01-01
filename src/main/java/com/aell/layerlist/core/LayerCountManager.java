package com.aell.layerlist.core;

import com.aell.layerlist.api.CountScope;
import com.aell.layerlist.api.LayerListApi;
import com.aell.layerlist.config.LayerListConfigs;
import com.aell.layerlist.party.PartyCells;
import com.aell.layerlist.party.Parties;
import com.aell.layerlist.easyplace.GrowingPlants;
import com.aell.layerlist.easyplace.ItemData;
import com.aell.layerlist.easyplace.Potting;
import com.aell.layerlist.ghost.GhostSupport;
import com.aell.layerlist.schematics.materials.Availability;
import com.aell.layerlist.schematics.materials.BlockReplacements;
import com.aell.layerlist.schematics.materials.SchematicMaterials;
import com.aell.layerlist.storage.StorageIndex;
import com.aell.layerlist.storage.StorageSearch;
import com.google.common.collect.ArrayListMultimap;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.PositionUtils;
import fi.dy.masa.litematica.util.SchematicUtils;
import fi.dy.masa.litematica.util.WorldUtils;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.malilib.util.LayerMode;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.IntBoundingBox;
import fi.dy.masa.malilib.util.LayerRange;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

@Environment(EnvType.CLIENT)
public class LayerCountManager
{
    /**
     * Что считает счётчик (1.0.18). HUD — все включённые размещения в слоях Litematica и области аддона, с поиском
     * по сундукам и закреплением между измерениями. Вкладка «Материалы» — размещения своей схемы целиком: без слоёв,
     * без области, без побочных действий, со своим кэшем проверки ({@link #forPlacements}). Сверка с миром одна и та
     * же — числа таблицы и HUD считаются одним кодом.
     *
     * @param placements какие размещения считать, включённые или нет; {@code null} — все включённые
     * @param layers     резать по слоям Litematica
     * @param scope      резать по области аддона ({@link CountScope})
     * @param hud        это HUD: поиск по сундукам, закрепление, «только недостающее» в списке
     */
    public record Target(@Nullable Predicate<SchematicPlacement> placements, boolean layers, boolean scope, boolean hud)
    {
        public static final Target HUD = new Target(null, true, true, true);
    }

    private static final LayerCountManager INSTANCE = new LayerCountManager(Target.HUD, VerifyCache.getInstance());
    /** Сколько живут найденные опоры вне слоя, если подпись счёта не менялась (правку схемы на месте она не видит). */
    private static final long SUPPORTS_TTL_MS = 10_000L;
    /**
     * Срок годности решённых вердиктов опоры: мир меняется и мимо наших крючков (догрузка чанка, кэш Bobby). У каждого
     * чанка срок свой — от одного до двух таких: вердикты устаревают вразбивку, а не все разом (слой из десятков тысяч
     * ковров иначе раз в срок решался бы заново целиком).
     */
    private static final long STAND_TTL_MS = 30_000L;
    /**
     * Во сколько клеток счёта обходится один шаг проверки опоры ({@link GhostSupport#takeStandWork}) — платится из
     * бюджета тика. Замер 19.11.2026 (listperf, слой 192×192 ковров): при 24 первый расчёт давал тики до 80 мс.
     */
    private static final long STAND_WORK_COST = 96L;
    /** Клетка ближе стольких блоков к незагруженному чанку: её опора может стоять там — «не поставить» не утверждаем. */
    private static final int UNLOADED_MARGIN = 2;
    /**
     * Сколько тик счёта HUD может занять поток рендера, нс (28.12.2026). Тик идёт в кадре: пока он считает, мышь стоит.
     * Проверяется между чанками: один чанк досчитывается всегда.
     */
    private static final long TICK_NANOS = 2_000_000L;
    /** Готовый счёт чанка ({@link #tallies}) живёт столько, если в нём ничего не менялось; у игрока под ногами — меньше:
     *  узор флага и черепки горшка меняются без смены блока. */
    private static final long TALLY_TTL_MS = 30_000L;
    private static final long TALLY_NEAR_TTL_MS = 5_000L;
    /** Рядом поставили блок, но не у самой границы: чанк решится заново не сразу, а через столько. */
    private static final long NEIGHBOUR_MS = 3_000L;
    /** Блоки менялись — новый счёт не чаще, чем раз в столько тиков. */
    private static final int BLOCKS_GAP_TICKS = 4;
    /** Готовый чанк в бюджете тика — как столько клеток. */
    private static final long TALLY_COST = 512L;

    /** Строки на экране: {@link #allEntries} за вычетом склада, если он учитывается ({@link #syncStock}). */
    private List<MaterialListEntry> entries = Collections.emptyList();
    /** Все строки последнего счёта — для таблицы «Список HUD», API и закладок поиска. */
    private List<MaterialListEntry> allEntries = Collections.emptyList();
    /** Party последней публикации списка HUD ({@link Parties#hud}). */
    private Parties.@Nullable HudShare partyShare;
    /** Склад, по которому отобраны {@link #entries}; {@code null} — склад не вычитается. */
    private @Nullable Availability stock;
    /** Сколько строк спрятано складом. */
    private int stockHidden;
    /** Подпись того, по чему отобран склад ({@link #stockSignature}): сменилась — отобрать заново, без пересчёта. */
    private long stockSignature = Long.MIN_VALUE;
    /**
     * Блоки схемы целиком — для опор вне слоя: блок слоя, которому не на чем держаться без клетки
     * соседнего слоя (табличка, факел, лоза…), тянет эту клетку в список. Есть, только пока опоры ищутся
     * заново (см. {@link #supports}); в режиме «всё» опоры и так внутри подсчёта.
     */
    private @Nullable SchematicBlocks schematicBlocks;
    /** Счёт идёт по слоям — опоры вне слоя нужны: ищутся заново ({@link #schematicBlocks}) или берутся готовыми. */
    private boolean supportsActive;
    /**
     * Опоры вне слоя по чанкам слоя: клетка и блок схемы в ней. Зависят только от схемы и слоя, не от мира, — ищутся
     * один раз на подпись ({@link #supportsSignature}) и потом берутся готовыми, а мир сверяется в каждом пересчёте
     * (14.10.2026: слой из 36 864 ковров пересчитывался 33 мс против 7 мс у камня — раз в секунду и на каждый блок).
     */
    private Long2ObjectOpenHashMap<SupportCells> supports = new Long2ObjectOpenHashMap<>();
    /** Опоры, найденные в идущем проходе; станут {@link #supports}, когда проход дойдёт до конца. */
    private @Nullable Long2ObjectOpenHashMap<SupportCells> supportsBuilding;
    private String supportsSignature = "";
    private long supportsBuiltAt;
    private boolean supportsReady;
    /**
     * «Скрывать блоки без опоры» действует и на список (правило владельца 19.11.2026): клетка, которую не поставить
     * ни сейчас, ни после опор из схемы ({@link GhostSupport.Stand#NEVER}), в счёт не идёт вовсе — ни «всего», ни
     * «не хватает». Только у панели HUD: вкладка «Материалы» и выгрузки считают постройку целиком.
     */
    private boolean hideMode;
    /** При {@link #hideMode}: включена «Опора с соседнего слоя» — опора вне слоя строится в этой работе и идёт в счёт. */
    private boolean hideFromLayers;
    /** Блоки схем для вердиктов {@link GhostSupport#stand}; есть, только пока идёт проход в {@link #hideMode}. */
    private @Nullable SchematicBlocks hideView;
    /**
     * Скрытые клетки загруженных чанков, решённые по миру: годны, пока в чанке и у соседей ничего не менялось
     * ({@link #onWorldBlockChanged}), подпись счёта та же и не вышел срок. Без этого слой из тысяч ковров или рельсов
     * перепроверял бы опоры каждую секунду и на каждый поставленный блок.
     */
    private final Long2ObjectOpenHashMap<LongOpenHashSet> standKnown = new Long2ObjectOpenHashMap<>();
    /** Когда решён чанк из {@link #standKnown} ({@code Util.getMillis}). */
    private final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap standKnownAt = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
    private String standSignature = "";
    /**
     * Готовый счёт чанков прошлого прохода (28.12.2026, жалоба владельца: «задержка между мышкой и игрой» при стройке).
     * Раньше каждый поставленный блок пересчитывал всю схему: на 118 слоях — до 50 мс в кадре. Годен, пока в чанке ничего
     * не менялось ({@link #onWorldBlockChanged}), сам чанк и подпись счёта те же и не вышел срок. Только у панели HUD.
     */
    private final Long2ObjectOpenHashMap<Tally> tallies = new Long2ObjectOpenHashMap<>();
    private String tallySignature = "";
    /** Для самопроверки: чанков последнего прохода взято готовыми. */
    private int talliesReused;
    /** Для самопроверки: считать всё заново, без готовых чанков. */
    public static boolean forceFull;
    /** Скрытых клеток в идущем проходе и в последнем опубликованном. */
    private long hiddenCounting;
    private long blocksHidden;
    /** Для самопроверки: в скольких чанках последнего прохода опора решалась по миру заново, а не бралась готовой. */
    private int standChunksComputed;
    private long blocksTotal;
    private long blocksMissing;
    private int unverifiedChunks;
    private int cachedChunks;
    private boolean hasData;
    private int page;

    private boolean counting;
    /** Мир, по которому идёт проход: сменился (портал, другой сервер) — чанки нового досчитывать в прежний счёт нельзя. */
    private @Nullable Object countingLevel;
    private ArrayListMultimap<ChunkPos, ChunkBox> boxesInChunks = ArrayListMultimap.create();
    private final ArrayDeque<ChunkPos> pendingChunks = new ArrayDeque<>();
    private int unverifiedCounting;
    private int cachedCounting;
    private Object2IntOpenHashMap<BlockState> countsTotal = new Object2IntOpenHashMap<>();
    private Object2IntOpenHashMap<BlockState> countsMissing = new Object2IntOpenHashMap<>();
    private Object2IntOpenHashMap<BlockState> countsMismatch = new Object2IntOpenHashMap<>();
    // Клетки, где предмет задаётся данными блока (узор баннера, черепки горшка), — своим ключом,
    // иначе все узоры слипаются в один «баннер». См. DataItems.
    private Object2IntOpenHashMap<DataItems.Key> dataTotal = new Object2IntOpenHashMap<>();
    private Object2IntOpenHashMap<DataItems.Key> dataMissing = new Object2IntOpenHashMap<>();
    private Object2IntOpenHashMap<DataItems.Key> dataMismatch = new Object2IntOpenHashMap<>();
    // Сущности схемы (стойки, подушки, рамки, картины…) — по чанкам, а счёт по предмету, которым
    // сущность ставится. Итог берётся из данных схемы, как у блоков; сверка — в загруженных чанках.
    private final ArrayListMultimap<ChunkPos, SchematicEntities.Wanted> entitiesInChunks = ArrayListMultimap.create();
    /** Регионы схем с Party в этом счёте: по ним опоры вне слоя и сущности узнают, чьи они ({@link PartyCells}). */
    private final List<PartyRegion> partyRegions = new ArrayList<>();
    private Object2IntOpenHashMap<DataItems.Key> entityTotal = new Object2IntOpenHashMap<>();
    private Object2IntOpenHashMap<DataItems.Key> entityMissing = new Object2IntOpenHashMap<>();
    private Object2IntOpenHashMap<DataItems.Key> entityMismatch = new Object2IntOpenHashMap<>();

    private String lastRangeSignature = "";
    private int idleTicks;
    private boolean dirty = true;
    /** Поменялись блоки у схемы: пересчитать, но не на каждый блок отдельно ({@link #BLOCKS_GAP_TICKS}). */
    private boolean blocksDirty;

    /** Счёт одного чанка — ровно то, что он добавил в общий. */
    private static final class Tally
    {
        private final Object2IntOpenHashMap<BlockState> total;
        private final Object2IntOpenHashMap<BlockState> missing;
        private final Object2IntOpenHashMap<BlockState> mismatch;
        private final Object2IntOpenHashMap<DataItems.Key> dataTotal;
        private final Object2IntOpenHashMap<DataItems.Key> dataMissing;
        private final Object2IntOpenHashMap<DataItems.Key> dataMismatch;
        private final long hidden;
        /** Чанк мира или запись кэша проверки, по которым считали: сменились — счёт не годится. */
        private final java.lang.ref.WeakReference<Object> source;
        private final boolean hasSource;
        private long expires;

        private Tally(LayerCountManager from, long hidden, @Nullable Object source, long expires)
        {
            this.total = from.countsTotal;
            this.missing = from.countsMissing;
            this.mismatch = from.countsMismatch;
            this.dataTotal = from.dataTotal;
            this.dataMissing = from.dataMissing;
            this.dataMismatch = from.dataMismatch;
            this.hidden = hidden;
            this.source = new java.lang.ref.WeakReference<>(source);
            this.hasSource = source != null;
            this.expires = expires;
        }

        private boolean fits(@Nullable Object now, long time)
        {
            return time < this.expires && (this.hasSource ? this.source.get() == now && now != null : now == null);
        }
    }

    /**
     * Снимок последнего честного счёта. Litematica хранит размещения по измерениям, поэтому
     * в другом измерении считать нечего и нечем — а список нужен: ходить по складу в
     * Оверворлде и собирать материалы для стройки в Незере. Итоги в снимке заморожены,
     * колонка «есть в инвентаре» пересчитывается по текущему инвентарю при каждой публикации.
     * Виден в пакете: {@link MaterialRows#publishedEntityTotals()} читает из него счёт сущностей.
     */
    record Snapshot(Object2IntOpenHashMap<BlockState> total,
                    Object2IntOpenHashMap<BlockState> missing,
                    Object2IntOpenHashMap<BlockState> mismatch,
                    Object2IntOpenHashMap<DataItems.Key> dataTotal,
                    Object2IntOpenHashMap<DataItems.Key> dataMissing,
                    Object2IntOpenHashMap<DataItems.Key> dataMismatch,
                    Object2IntOpenHashMap<DataItems.Key> entityTotal,
                    Object2IntOpenHashMap<DataItems.Key> entityMissing,
                    Object2IntOpenHashMap<DataItems.Key> entityMismatch,
                    long blocksTotal, long blocksMissing, long blocksHidden,
                    String placements, String dimension) {}

    private final LinkedHashSet<String> placementNames = new LinkedHashSet<>();
    private final Target target;
    private final VerifyCache cache;
    // Снимок, из которого собран опубликованный список; пишется только здесь
    Snapshot pinned;
    private boolean showingPinned;

    private LayerCountManager(Target target, VerifyCache cache)
    {
        this.target = target;
        this.cache = cache;
    }

    public static LayerCountManager getInstance()
    {
        return INSTANCE;
    }

    /**
     * Свой счётчик для размещений {@code placements} целиком (вкладка «Материалы»): тикать его самому
     * ({@link #onClientTick}), HUD он не трогает. Кэш проверки дальних чанков — свой, на диске под своей подписью.
     */
    public static LayerCountManager forPlacements(Predicate<SchematicPlacement> placements)
    {
        return new LayerCountManager(new Target(placements, false, false, false), new VerifyCache("-materials"));
    }

    /** Счёт сущностей по предмету в опубликованном списке — отличить строку «только сущности» от блочной. Копия. */
    public Object2IntOpenHashMap<DataItems.Key> entityTotals()
    {
        return this.pinned == null ? new Object2IntOpenHashMap<>() : new Object2IntOpenHashMap<>(this.pinned.entityTotal());
    }

    /** Имена посчитанных размещений (последний проход). */
    public List<String> countedPlacements()
    {
        return List.copyOf(this.placementNames);
    }

    public boolean isHudEnabled()
    {
        return LayerListConfigs.HUD_ENABLED;
    }

    public boolean toggleHud()
    {
        LayerListConfigs.HUD_ENABLED = ! LayerListConfigs.HUD_ENABLED;
        this.dirty = true;
        return LayerListConfigs.HUD_ENABLED;
    }

    public void markDirty()
    {
        this.dirty = true;
    }

    public boolean hasData()
    {
        return this.hasData;
    }

    /** Идёт проход по чанкам (данных ещё может не быть): вкладка «Материалы» отличает «считаю» от «считать нечего». */
    public boolean isCounting()
    {
        return this.counting;
    }

    public List<MaterialListEntry> getEntries()
    {
        this.syncStock();
        return this.entries;
    }

    /** Все строки счёта, без вычета склада: «Список HUD» в таблице, API аддонов. */
    public List<MaterialListEntry> getAllEntries()
    {
        return this.allEntries;
    }

    /** Party в опубликованном списке HUD: чья доля показана или почему список общий; {@code null} — Party нет. */
    public Parties.@Nullable HudShare getPartyShare()
    {
        Parties.HudShare share = this.partyShare;

        return share == null || (share.applied() == null && ! share.several()) ? null : share;
    }

    /** Строк спрятано «С учётом склада»: всё нужное уже есть в инвентаре и известных сундуках. */
    public int getStockHidden()
    {
        this.syncStock();
        return this.stockHidden;
    }

    /** Склад сейчас вычитается из списка на экране. */
    public boolean isStockApplied()
    {
        this.syncStock();
        return this.stock != null;
    }

    /**
     * Сколько ещё не хватает по строке: недостающее минус инвентарь, а «С учётом склада» — минус и известные
     * сундуки. Строка с данными (узор, черепки) покрывается только предметами с теми же данными, обычная — без
     * узорных ({@code StorageIndex.stored}); записи сундуков старше 1.0.32 состава не знают — для строк с данными там 0.
     */
    public int getShortfall(MaterialListEntry entry)
    {
        this.syncStock();
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, this.shortfall(entry)));
    }

    private long inStock(MaterialListEntry entry)
    {
        // Склад сверяет и данные предмета: узорный флаг — только с тем же узором, обычный — без узорных
        Availability stock = this.stock;
        return stock == null ? 0L : stock.inChests(entry.getStack());
    }

    /**
     * Отобрать строки по складу, если с прошлого раза сменилось то, от чего отбор зависит: тумблер, записи
     * сундуков или открытое хранилище. Пока открыт контейнер, список полный — иначе «Перенести всё необходимое»
     * не забрал бы как раз то, что лежит в этом сундуке. Вызывается и при чтении списка: кнопка переноса может
     * спросить страницу в тот же тик, когда открылось окно.
     */
    private void syncStock()
    {
        long signature = this.stockSignature();

        if (signature == this.stockSignature)
        {
            return;
        }

        this.stockSignature = signature;
        this.applyStock(signature != -1L);
        this.syncSearchToPage();
    }

    private long stockSignature()
    {
        if (! this.target.hud() || ! LayerListConfigs.USE_STOCK.getBooleanValue() || storageScreenOpen())
        {
            return -1L;
        }

        return StorageIndex.getInstance().revision();
    }

    private static boolean storageScreenOpen()
    {
        Screen screen = Minecraft.getInstance().screen;
        return screen instanceof AbstractContainerScreen<?> && ! (screen instanceof InventoryScreen)
                && ! (screen instanceof CreativeModeInventoryScreen);
    }

    private void applyStock(boolean active)
    {
        List<MaterialListEntry> all = this.allEntries;

        if (! active || all.isEmpty())
        {
            this.stock = active ? Availability.capture() : null;
            this.entries = all;
            this.stockHidden = 0;
        }
        else
        {
            this.stock = Availability.capture();
            List<MaterialListEntry> shown = new ArrayList<>(all.size());

            for (MaterialListEntry entry : all)
            {
                // Готовая строка («Только недостающее» выкл.) — не нужда, её склад не прячет
                if (entry.getCountMissing() <= 0 || this.shortfall(entry) > 0L)
                {
                    shown.add(entry);
                }
            }

            this.stockHidden = all.size() - shown.size();
            this.entries = shown;
        }

        int perPage = Math.max(1, LayerListConfigs.ITEMS_PER_PAGE.getIntegerValue());
        int pages = Math.max(1, (this.entries.size() + perPage - 1) / perPage);
        this.page = Math.min(this.page, pages - 1);
    }

    private long shortfall(MaterialListEntry entry)
    {
        return (long) entry.getCountMissing() - entry.getCountAvailable() - this.inStock(entry);
    }

    public long getBlocksTotal()
    {
        return this.blocksTotal;
    }

    public long getBlocksMissing()
    {
        return this.blocksMissing;
    }

    /**
     * Клетки, убранные из счёта режимом «Скрывать блоки без опоры»: поставить их пока нельзя. Их нет ни во «всего», ни
     * в «не хватает», но постройка с ними не закончена — панель об этом говорит, а аддоны видят их через API.
     */
    public long getBlocksHidden()
    {
        return this.blocksHidden;
    }

    public int getUnverifiedChunks()
    {
        return this.unverifiedChunks;
    }

    public int getCachedChunks()
    {
        return this.cachedChunks;
    }

    /** Список на экране — закреплённый снимок из другого измерения, а не живой счёт. */
    public boolean isShowingPinned()
    {
        return this.showingPinned;
    }

    /** Идентификатор измерения, в котором снят закреплённый список, например {@code minecraft:the_nether}. */
    public String getPinnedDimension()
    {
        return this.pinned != null ? this.pinned.dimension() : "";
    }

    /** Имена размещений, вошедших в закреплённый список, через запятую. */
    public String getPinnedPlacements()
    {
        return this.pinned != null ? this.pinned.placements() : "";
    }

    public int getPage()
    {
        return this.page;
    }

    public List<MaterialListEntry> getPageEntries()
    {
        this.syncStock();
        List<MaterialListEntry> list = this.entries;
        int perPage = Math.max(1, LayerListConfigs.ITEMS_PER_PAGE.getIntegerValue());
        int pages = Math.max(1, (list.size() + perPage - 1) / perPage);
        int page = Math.min(this.page, pages - 1);
        int start = page * perPage;
        int end = Math.min(start + perPage, list.size());

        return start < end ? List.copyOf(list.subList(start, end)) : Collections.emptyList();
    }

    public void scrollPage(int direction)
    {
        this.syncStock();
        int perPage = Math.max(1, LayerListConfigs.ITEMS_PER_PAGE.getIntegerValue());
        int pages = Math.max(1, (this.entries.size() + perPage - 1) / perPage);
        this.page = Math.floorMod(this.page + direction, pages);
        this.syncSearchToPage();
    }

    /** Что ищет поиск страницы: вся область аддона ({@link CountScope#searchWholeScope}) или страница панели. */
    public List<MaterialListEntry> searchEntries()
    {
        this.syncStock();
        CountScope scope = LayerListApi.getCountScope();

        return scope != null && scope.isActive() && scope.searchWholeScope() ? this.entries : this.getPageEntries();
    }

    private void syncSearchToPage()
    {
        // Поиск по сундукам следует только за HUD
        if (! this.target.hud())
        {
            return;
        }

        CountScope scope = LayerListApi.getCountScope();

        if (scope != null && scope.isActive() && scope.searchWholeScope())
        {
            StorageSearch.getInstance().followPage(this.entries);
            return;
        }

        if (LayerListConfigs.SEARCH_FOLLOWS_PAGE.getBooleanValue())
        {
            StorageSearch.getInstance().followPage(this.getPageEntries());
        }
    }

    public void reset()
    {
        this.entries = Collections.emptyList();
        this.allEntries = Collections.emptyList();
        this.partyShare = null;
        this.stock = null;
        this.stockHidden = 0;
        this.stockSignature = Long.MIN_VALUE;
        this.hasData = false;
        this.blocksTotal = 0L;
        this.blocksMissing = 0L;
        this.blocksHidden = 0L;
        // Другой мир или измерение: вердикты опоры прежнего мира к его чанкам не относятся
        this.standKnown.clear();
        this.standKnownAt.clear();
        this.standSignature = "";
        this.tallies.clear();
        this.tallySignature = "";
        this.hideView = null;
        this.unverifiedChunks = 0;
        this.cachedChunks = 0;
        this.page = 0;
        this.pinned = null;
        this.showingPinned = false;
        this.abortCounting();
        this.dirty = true;
        this.lastRangeSignature = "";
        this.supports = new Long2ObjectOpenHashMap<>();
        this.supportsSignature = "";
        this.supportsReady = false;
        this.cache.save(true);
    }

    private void abortCounting()
    {
        this.counting = false;
        this.countingLevel = null;
        this.schematicBlocks = null;
        this.hideView = null;
        this.hiddenCounting = 0L;
        this.supportsActive = false;
        this.supportsBuilding = null;
        this.pendingChunks.clear();
        this.boxesInChunks.clear();
        this.unverifiedCounting = 0;
        this.cachedCounting = 0;
        this.countsTotal.clear();
        this.countsMissing.clear();
        this.countsMismatch.clear();
        this.dataTotal.clear();
        this.dataMissing.clear();
        this.dataMismatch.clear();
        this.entitiesInChunks.clear();
        this.entityTotal.clear();
        this.entityMissing.clear();
        this.entityMismatch.clear();
    }

    public void onClientTick(Minecraft mc)
    {
        if (mc.level == null || mc.player == null)
        {
            EntityMemory.close();
            EntityReach.clear();
            // Идущий первый проход тоже держит прежний мир (блоки схемы для опор)
            if (this.hasData || this.counting) { this.reset(); }
            return;
        }

        EntityMemory.tick();

        if (this.hasData)
        {
            this.syncStock();
        }

        String sig = this.rangeSignature();

        if (! sig.equals(this.lastRangeSignature))
        {
            this.lastRangeSignature = sig;
            this.dirty = true;

            if (this.counting)
            {
                this.abortCounting();
            }
        }

        // Снимок не трогаем: в другом измерении он и покажется закреплённым
        if (this.counting && mc.level != this.countingLevel)
        {
            this.abortCounting();
            this.dirty = true;
        }

        if (this.counting)
        {
            this.processChunks(mc);
            return;
        }

        ++this.idleTicks;

        if (this.dirty || (this.blocksDirty && this.idleTicks >= BLOCKS_GAP_TICKS)
                || this.idleTicks >= LayerListConfigs.REFRESH_INTERVAL.getIntegerValue())
        {
            this.startRecount(mc);
        }
    }

    /**
     * Счётчик без слоёв (вкладка «Материалы») с включённым «Считать до Y»: считает до этой высоты, как панель.
     * До 1.0.32 граница действовала только на счёт по файлу схемы — у схемы, размещённой в мире (счёт сверен с
     * миром), тумблер во вкладке ничего не менял.
     */
    private boolean cutoffOnly()
    {
        return ! this.target.layers() && LayerListConfigs.MATERIAL_CUTOFF.getBooleanValue();
    }

    private String rangeSignature()
    {
        if (! this.target.scope() && ! this.target.layers())
        {
            // Размещения целиком: ни слои, ни область счёт не меняют — только «Считать до Y»
            return this.cutoffOnly() ? "whole:y" + LayerListConfigs.MATERIAL_CUTOFF_Y.getIntegerValue() : "whole";
        }

        CountScope scope = this.target.scope() ? LayerListApi.getCountScope() : null;

        if (scope != null && scope.isActive())
        {
            return "scope:" + scope.getSignature()
                    + (scope.applyLayerRange() ? "+" + getLayerSignature() : "");
        }

        return getLayerSignature();
    }

    private static String getLayerSignature()
    {
        LayerRange range = MaterialCutoff.countRange();
        return range.getLayerMode().ordinal() + ":" + range.getAxis().ordinal() + ":"
                + range.getLayerMin() + ":" + range.getLayerMax();
    }

    private void startRecount(Minecraft mc)
    {
        this.dirty = false;
        this.blocksDirty = false;
        this.idleTicks = 0;

        CountScope scope = this.target.scope() ? LayerListApi.getCountScope() : null;
        boolean scopeActive = scope != null && scope.isActive();
        List<Box> scopeBoxes = scopeActive ? scope.getBoxes() : List.of();

        this.abortCounting();
        this.placementNames.clear();
        this.partyRegions.clear();

        LayerRange range = MaterialCutoff.countRange();
        boolean useLayers = (this.target.layers() || this.cutoffOnly()) && (! scopeActive || scope.applyLayerRange())
                && range.getLayerMode() != LayerMode.ALL;
        Predicate<SchematicPlacement> only = this.target.placements();
        // Опоры зависят и от того, чего нет в подписи кэша: поворот и отражение размещения при той же рамке, сам объект схемы
        StringBuilder supportSig = new StringBuilder();

        StringBuilder cacheSig = new StringBuilder(this.lastRangeSignature);
        cacheSig.append('|').append(Configs.Generic.MATERIAL_LIST_IGNORE_STATE.getBooleanValue());
        // Версия правил сверки: поменялись — старые записи кэша проверки не годятся (gp1 — лозы и полки, 0.0.23)
        cacheSig.append("|gp1");
        // sp1 — опоры вне слоя считаются по схеме и лежат в счёте чанка (13.10.2026)
        cacheSig.append("|sp1");
        // sn1 — слой снега в мире на месте другого блока считается пустой клеткой (13.11.2026)
        cacheSig.append("|sn1");
        // dm1 — статуя медного голема в другой позе — построено; обычный флаг, горшок, голова, а в мире с данными —
        // «стоит не то» (19.11.2026)
        cacheSig.append("|dm1");
        // rp1 — растёкшаяся вода и лава как в схеме построены; трава и прочее заменяемое на месте блока — пустая клетка
        // (24.12.2026)
        cacheSig.append("|rp1");
        // hu — «Скрывать блоки без опоры» убирает клетки из счёта (19.11.2026): свой счёт и свои записи кэша, с
        // «Опорой с соседнего слоя» — третьи. Без режима подпись прежняя — старые записи кэша годятся.
        // hu2 (24.11.2026): опора с соседнего слоя — только вплотную к слою и только та, что ставится сама; столбик
        // подвесных табличек друг под другом за слоем больше не «встанет после опоры» — записи hu1 не годятся
        this.hideMode = this.target.hud() && mc.level != null && GhostSupport.hideUnsupported();
        this.hideFromLayers = this.hideMode && GhostSupport.supportFromLayers();

        if (this.hideMode)
        {
            cacheSig.append(this.hideFromLayers ? "|hu2L" : "|hu2");
        }

        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements())
        {
            // HUD — только включённые размещения; вкладка «Материалы» считает и выключенное (голограмма скрыта, а
            // сверить постройку с миром всё равно можно: блоки сверяются по файлу схемы, не по голограмме)
            if ((only == null && ! placement.isEnabled()) || (only != null && ! only.test(placement)))
            {
                continue;
            }

            this.placementNames.add(placement.getName());
            LitematicaSchematic schematic = placement.getSchematic();
            supportSig.append('|').append(placement.getName()).append(':').append(placement.getRotation()).append(':')
                    .append(placement.getMirror()).append(':').append(System.identityHashCode(schematic));
            // Замена блоков в схеме (0.0.27) — другой набор блоков: кэш дальних чанков от прежнего не годится
            cacheSig.append(BlockReplacements.signature(schematic));
            // Party: в счёт идут только клетки показанного участника — свой счёт и свои записи кэша
            PartyCells.Mine mine = PartyCells.mine(schematic);

            if (mine != null)
            {
                cacheSig.append(mine.signature());
                // ps1 — опора за слоем у клетки напарника (28.12.2026): прежние записи кэша её не знают
                cacheSig.append("|ps1");
            }

            // У выключенного размещения Litematica не отдаёт подобластей «размещение включено» — вкладке нужны любые,
            // кроме подобластей, выключенных игроком по отдельности (эту часть строить не надо)
            SubRegionPlacement.RequiredEnabled required = only == null
                    ? SubRegionPlacement.RequiredEnabled.PLACEMENT_ENABLED : SubRegionPlacement.RequiredEnabled.ANY;

            for (Map.Entry<String, Box> regionEntry : placement.getSubRegionBoxes(required).entrySet())
            {
                String regionName = regionEntry.getKey();
                LitematicaBlockStateContainer container = schematic.getSubRegionContainer(regionName);
                SubRegionPlacement subRegion = placement.getRelativeSubRegionPlacement(regionName);

                if (container == null || subRegion == null || ! subRegion.isEnabled())
                {
                    continue;
                }

                supportSig.append('/').append(regionName).append(':').append(subRegion.getRotation()).append(':')
                        .append(subRegion.getMirror());
                List<Box> worldBoxes = scopeActive
                        ? intersectWithScope(regionEntry.getValue(), scopeBoxes, regionName)
                        : List.of(regionEntry.getValue());

                if (worldBoxes.isEmpty())
                {
                    continue;
                }

                cacheSig.append('|').append(placement.getName()).append(':').append(regionName);

                for (Box worldBox : worldBoxes)
                {
                    cacheSig.append(':').append(worldBox.getPos1()).append('>').append(worldBox.getPos2());
                }

                byte[] owners = mine == null ? null : mine.owners().of(regionName, container);
                RegionRef region = new RegionRef(placement, subRegion, schematic, regionName, container,
                        schematic.getBlockEntityMapForRegion(regionName), owners, mine == null ? - 1 : mine.member());

                if (mine != null)
                {
                    this.partyRegions.add(new PartyRegion(region, List.copyOf(worldBoxes), mine));
                }
                BiConsumer<ChunkPos, IntBoundingBox> collector = (pos, box) -> this.clampAndAddBox(pos, box, region);

                if (useLayers)
                {
                    PositionUtils.getLayerRangeClampedPerChunkBoxes(worldBoxes, range, collector);
                }
                else
                {
                    PositionUtils.getPerChunkBoxes(worldBoxes, collector);
                }
            }
        }

        if (LayerListConfigs.COUNT_ENTITIES.getBooleanValue() && mc.level != null)
        {
            for (SchematicEntities.Wanted wanted : SchematicEntities.collect(mc.level, only))
            {
                BlockPos at = wanted.blockPos();

                if ((useLayers && ! range.isPositionWithinRange(at)) || (scopeActive && ! inScope(scopeBoxes, at)))
                {
                    continue;
                }

                // Party: сущность считает только тот участник, за кем она (по месту и предмету)
                PartyRegion party = this.partyRegionAt(at);

                if (party != null && ! wanted.items().isEmpty() && ! party.mine().entity(wanted.items().get(0), at))
                {
                    continue;
                }

                this.entitiesInChunks.put(new ChunkPos(at.getX() >> 4, at.getZ() >> 4), wanted);
            }
        }

        if (this.boxesInChunks.isEmpty() && this.entitiesInChunks.isEmpty())
        {
            if (this.target.hud() && this.publishPinned(mc))
            {
                return;
            }

            // Считать нечего в том же измерении, где снят снимок: размещение выключили или
            // убрали намеренно — снимок больше не про что, иначе он всплыл бы в соседнем мире.
            this.pinned = null;
            this.showingPinned = false;
            this.entries = Collections.emptyList();
            // И полный список: «Список HUD» в таблице и API аддонов показывали бы строки убранного размещения
            this.allEntries = Collections.emptyList();
            this.partyShare = null;
            this.hasData = false;
            this.blocksTotal = 0L;
            this.blocksMissing = 0L;
            this.blocksHidden = 0L;
            this.unverifiedChunks = 0;
            this.cachedChunks = 0;
            // Схем больше нет — поиск должен разжать старый набор предметов, иначе
            // отметки из прошлой схемы (или другого измерения) продолжают висеть
            // над сундуками. Сам поиск остаётся включённым и подхватит новую схему.
            this.syncSearchToPage();
            return;
        }

        // «Скрывать блоки без опоры» без «Опоры с соседнего слоя»: опоры вне слоя в счёт не идут — и не ищутся
        // «Считать до Y» у вкладки «Материалы» (счёт без слоёв) опор выше границы в счёт не тянет: граница — про высоту
        this.supportsActive = this.target.layers() && useLayers && mc.level != null
                && (! this.hideMode || this.hideFromLayers);

        if (this.supportsActive)
        {
            String signature = cacheSig + "#" + supportSig;
            boolean fresh = this.supportsReady && signature.equals(this.supportsSignature)
                    && Util.getMillis() - this.supportsBuiltAt < SUPPORTS_TTL_MS;

            if (! fresh)
            {
                // Опоры — заново: сменился слой, размещения или замены, либо вышел срок
                this.schematicBlocks = new SchematicBlocks(
                        DataManager.getSchematicPlacementManager().getAllSchematicsPlacements(), mc.level);
                this.supportsBuilding = new Long2ObjectOpenHashMap<>();
                this.supportsSignature = signature;
                this.supportsReady = false;
            }
        }

        this.standChunksComputed = 0;

        if (this.hideMode)
        {
            this.hideView = this.schematicBlocks != null ? this.schematicBlocks
                    : new SchematicBlocks(DataManager.getSchematicPlacementManager().getAllSchematicsPlacements(), mc.level);
            String standSig = dimensionId(mc) + "#" + cacheSig + "#" + supportSig;

            if (! standSig.equals(this.standSignature))
            {
                this.standKnown.clear();
                this.standKnownAt.clear();
                this.standSignature = standSig;
            }
        }
        else
        {
            this.standKnown.clear();
            this.standKnownAt.clear();
            this.standSignature = "";
        }

        String tallySig = dimensionId(mc) + "#" + cacheSig + "#" + supportSig + "#" + Shortfall.current();

        if (! this.target.hud() || forceFull || ! tallySig.equals(this.tallySignature))
        {
            this.tallies.clear();
            this.tallySignature = tallySig;
        }

        this.talliesReused = 0;
        this.cache.ensure(mc, cacheSig.toString());
        this.pendingChunks.addAll(this.boxesInChunks.keySet());

        for (ChunkPos pos : this.entitiesInChunks.keySet())
        {
            if (! this.boxesInChunks.containsKey(pos))
            {
                this.pendingChunks.add(pos);
            }
        }

        this.counting = true;
        this.countingLevel = mc.level;
    }

    private static boolean inScope(List<Box> scopeBoxes, BlockPos pos)
    {
        for (Box box : scopeBoxes)
        {
            if (box.getPos1() == null || box.getPos2() == null)
            {
                continue;
            }

            BlockPos min = PositionUtils.getMinCorner(box.getPos1(), box.getPos2());
            BlockPos max = PositionUtils.getMaxCorner(box.getPos1(), box.getPos2());

            if (pos.getX() >= min.getX() && pos.getX() <= max.getX() && pos.getY() >= min.getY()
                    && pos.getY() <= max.getY() && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ())
            {
                return true;
            }
        }

        return false;
    }

    private static List<Box> intersectWithScope(Box regionBox, List<Box> scopeBoxes, String regionName)
    {
        if (regionBox.getPos1() == null || regionBox.getPos2() == null)
        {
            return Collections.emptyList();
        }

        BlockPos regionMin = PositionUtils.getMinCorner(regionBox.getPos1(), regionBox.getPos2());
        BlockPos regionMax = PositionUtils.getMaxCorner(regionBox.getPos1(), regionBox.getPos2());
        ArrayList<Box> result = new ArrayList<>();

        for (Box scopeBox : scopeBoxes)
        {
            if (scopeBox.getPos1() == null || scopeBox.getPos2() == null)
            {
                continue;
            }

            BlockPos scopeMin = PositionUtils.getMinCorner(scopeBox.getPos1(), scopeBox.getPos2());
            BlockPos scopeMax = PositionUtils.getMaxCorner(scopeBox.getPos1(), scopeBox.getPos2());

            int minX = Math.max(regionMin.getX(), scopeMin.getX());
            int minY = Math.max(regionMin.getY(), scopeMin.getY());
            int minZ = Math.max(regionMin.getZ(), scopeMin.getZ());
            int maxX = Math.min(regionMax.getX(), scopeMax.getX());
            int maxY = Math.min(regionMax.getY(), scopeMax.getY());
            int maxZ = Math.min(regionMax.getZ(), scopeMax.getZ());

            if (minX > maxX || minY > maxY || minZ > maxZ)
            {
                continue;
            }

            result.add(new Box(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ), regionName));
        }

        return result;
    }

    private void clampAndAddBox(ChunkPos pos, IntBoundingBox box, RegionRef region)
    {
        Minecraft mc = Minecraft.getInstance();

        if (mc.level != null)
        {
            box = PositionUtils.clampBoxToWorldHeightRange(box, mc.level);

            if (box != null)
            {
                this.boxesInChunks.put(pos, new ChunkBox(box, region));
            }
        }
    }

    private void processChunks(Minecraft mc)
    {
        if (mc.level == null)
        {
            this.abortCounting();
            return;
        }

        CountScope scope = this.target.scope() ? LayerListApi.getCountScope() : null;
        // Тот же диапазон, что у отбора боксов и сущностей в startRecount: с «Считать до Y» — от низа мира до этой
        // высоты, а не текущий слой рендера (иначе блоки считались только на слое, а сущности — до высоты)
        LayerRange range = MaterialCutoff.countRange();
        boolean rangeAll = ! (this.target.layers() || this.cutoffOnly()) || range.getLayerMode() == LayerMode.ALL
                || (scope != null && scope.isActive() && ! scope.applyLayerRange());
        boolean ignoreState = Configs.Generic.MATERIAL_LIST_IGNORE_STATE.getBooleanValue();
        Shortfall shortfall = Shortfall.current();
        BlockPos.MutableBlockPos posMutable = new BlockPos.MutableBlockPos();
        long budget = LayerListConfigs.BLOCKS_PER_TICK.getIntegerValue();
        VerifyCache cache = this.cache;
        // Голограммы сущностей — для сверки рамок и стоек в загруженных чанках. Блоки и их данные
        // (узор баннера, черепки горшка) берутся только из файла схемы: от прорисовки счёт не зависит.
        WorldSchematic schematicWorld = SchematicWorldHandler.getSchematicWorld();
        RegistryAccess registries = mc.level.registryAccess();
        SchematicBlocks blocks = this.schematicBlocks;
        // Опоры для этой подписи уже найдены — берутся готовыми; иначе ищутся в этом проходе (blocks != null)
        Long2ObjectOpenHashMap<SupportCells> knownSupports = this.supportsActive && blocks == null ? this.supports : null;
        Direction.Axis axis = range.getAxis();
        Direction layerUp = axis != null ? Direction.get(Direction.AxisDirection.POSITIVE, axis) : Direction.UP;
        Direction[] outBelow = {layerUp.getOpposite()};
        Direction[] outAbove = {layerUp};
        Direction[] outBoth = {layerUp, layerUp.getOpposite()};
        // «Скрывать блоки без опоры»: что из схемы строится в этой работе — клетки самого счёта (слой, область
        // аддона) и, при «Опоре с соседнего слоя», клетка вплотную к слою по его оси, если она ставится сама (как у
        // голограмм). Дальше от слоя опору не ищем: её с этого слоя не поставить (GhostSupport.layerReach)
        final boolean hide = this.hideMode && this.hideView != null;
        final SchematicBlocks hideView = this.hideView;
        final boolean scopeOn = scope != null && scope.isActive();
        final List<Box> scopeBoxes = hide && scopeOn ? scope.getBoxes() : List.of();
        final boolean outsideAllowed = this.hideFromLayers && ! rangeAll && axis != null;
        final GhostSupport.Reach reach = ! hide ? null : GhostSupport.layerReach(range, rangeAll,
                outsideAllowed ? axis : null, scopeOn ? near -> inScope(scopeBoxes, near) : null);
        // В режиме в список идёт только сама опора с соседнего слоя: то, на чём держится она, уже обязано стоять в мире
        final boolean deepSupports = ! this.hideMode;
        GhostSupport.takeStandWork();
        final long standNow = Util.getMillis();
        // Таблица «Материалы» считает на своём открытом экране — ей быстрее важнее, чем ровный кадр
        final boolean smooth = this.target.hud();
        final long deadline = System.nanoTime() + TICK_NANOS;
        boolean first = true;

        while (budget > 0 && ! this.pendingChunks.isEmpty() && (! smooth || first || System.nanoTime() < deadline))
        {
            first = false;
            ChunkPos pos = this.pendingChunks.poll();
            long chunkKey = chunkKey(pos);
            boolean verified = WorldUtils.isClientChunkLoaded(mc.level, pos.x(), pos.z());
            // Кэш-чанк Bobby — снимок блоков: сущностей в нём нет, сущностей блоков может не быть (no-block-entities).
            // Узор, черепки и профиль там не сверяются (только состояние), сущности схемы — как в незагруженном чанке
            boolean snapshot = verified && bobbyChunk(mc, pos);
            VerifyCache.ChunkCounts cached = verified ? null : cache.get(chunkKey);

            if (! verified)
            {
                if (cached != null)
                {
                    ++this.cachedCounting;
                }
                else
                {
                    ++this.unverifiedCounting;
                }
            }

            Object source = verified ? mc.level.getChunkSource().getChunk(pos.x(), pos.z(),
                    net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) : cached;
            // Идёт поиск опор вне слоя — чанк нужен целиком: опоры в готовом счёте не записаны
            Tally ready = smooth && blocks == null ? this.tallies.get(chunkKey) : null;

            if (ready != null && ready.fits(source, standNow))
            {
                this.add(ready);
                ++this.talliesReused;
                budget -= TALLY_COST;
                List<SchematicEntities.Wanted> readyEntities = this.entitiesInChunks.get(pos);

                if (! readyEntities.isEmpty())
                {
                    this.countEntities(mc, readyEntities, verified ? schematicWorld : null, verified && ! snapshot, shortfall);
                }

                continue;
            }

            // Чанк считается в свои пустые счётчики, а в общие уходит в конце — так его счёт можно запомнить
            final Tally whole = new Tally(this, this.hiddenCounting, null, 0L);
            this.countsTotal = new Object2IntOpenHashMap<>();
            this.countsMissing = new Object2IntOpenHashMap<>();
            this.countsMismatch = new Object2IntOpenHashMap<>();
            this.dataTotal = new Object2IntOpenHashMap<>();
            this.dataMissing = new Object2IntOpenHashMap<>();
            this.dataMismatch = new Object2IntOpenHashMap<>();
            this.hiddenCounting = 0L;

            Object2IntOpenHashMap<BlockState> chunkMissing = verified ? new Object2IntOpenHashMap<>() : null;
            Object2IntOpenHashMap<BlockState> chunkMismatch = verified ? new Object2IntOpenHashMap<>() : null;
            Object2IntOpenHashMap<DataItems.Key> chunkMissingData = verified ? new Object2IntOpenHashMap<>() : null;
            Object2IntOpenHashMap<DataItems.Key> chunkMismatchData = verified ? new Object2IntOpenHashMap<>() : null;
            // «Не тот блок» (27.11.2026) — часть «стоит не то»: клетка занята блоком другого типа или тем же блоком
            // с другими данными предмета (узор, черепки, профиль). Остальное «не то» — не то состояние
            Object2IntOpenHashMap<BlockState> chunkWrong = verified ? new Object2IntOpenHashMap<>() : null;
            Object2IntOpenHashMap<DataItems.Key> chunkWrongData = verified ? new Object2IntOpenHashMap<>() : null;
            // Кэш проверки ключуется по состоянию: клетки с данными складываем в него по состоянию же,
            // чтобы чанк, выпавший из прорисовки, считался так же, как считался бы без данных.
            Object2IntOpenHashMap<BlockState> foldMissing = verified ? new Object2IntOpenHashMap<>() : null;
            Object2IntOpenHashMap<BlockState> foldMismatch = verified ? new Object2IntOpenHashMap<>() : null;
            Object2IntOpenHashMap<BlockState> foldWrong = verified ? new Object2IntOpenHashMap<>() : null;
            // Чанк из кэша: клетки с данными по ключам и состояниям — разложить по ним недостачу кэша (она по
            // состоянию). Один ключ бывает в нескольких состояниях: баннер с узором стоя и на стене, в разные стороны
            HashMap<DataItems.Key, Object2IntOpenHashMap<BlockState>> cachedData = cached != null ? new HashMap<>() : null;
            // Опоры, найденные в чанке в этом проходе, — в supportsBuilding после чанка
            LongArrayList foundCells = blocks != null ? new LongArrayList() : null;
            ArrayList<BlockState> foundStates = blocks != null ? new ArrayList<>() : null;
            // Клетка слоя, которой нужна опора: скрытая клетка свою опору в счёт не тянет
            LongArrayList foundOwners = blocks != null ? new LongArrayList() : null;
            // Скрытые клетки чанка: уже решённые (загруженный чанк — пока рядом ничего не менялось, незагруженный —
            // что запомнил кэш проверки) или решаемые в этом проходе по миру
            LongOpenHashSet hiddenKnown = null;
            LongOpenHashSet hiddenFound = null;
            boolean hiddenUnsure = false;

            if (hide)
            {
                if (verified)
                {
                    hiddenKnown = this.standKnown.get(chunkKey);

                    if (hiddenKnown != null && standNow - this.standKnownAt.get(chunkKey) >= standTtl(chunkKey))
                    {
                        hiddenKnown = null;
                    }

                    hiddenFound = hiddenKnown == null ? new LongOpenHashSet() : null;
                }
                else
                {
                    this.standKnown.remove(chunkKey);
                    this.standKnownAt.remove(chunkKey);
                    hiddenKnown = cached != null ? cached.hidden() : null;
                }
            }

            for (ChunkBox chunkBox : this.boxesInChunks.get(pos))
            {
                IntBoundingBox bb = chunkBox.box();
                RegionRef region = chunkBox.region();

                IntBoundingBox span = layerClamp(bb, range, rangeAll);

                if (span == null)
                {
                    continue;
                }

                int startX = span.minX();
                int startY = span.minY();
                int startZ = span.minZ();
                int endX = span.maxX();
                int endY = span.maxY();
                int endZ = span.maxZ();

                // Края куска вдоль оси слоёв, за которыми уже не слой: там блоку может понадобиться опора
                boolean lowOut = false;
                boolean highOut = false;
                int axisMin = 0;
                int axisMax = 0;

                if (blocks != null && axis != null)
                {
                    axisMin = axis.choose(startX, startY, startZ);
                    axisMax = axis.choose(endX, endY, endZ);
                    lowOut = ! GhostSupport.rawWithinRange(range, startX - (axis == Direction.Axis.X ? 1 : 0),
                            startY - (axis == Direction.Axis.Y ? 1 : 0), startZ - (axis == Direction.Axis.Z ? 1 : 0));
                    highOut = ! GhostSupport.rawWithinRange(range, endX + (axis == Direction.Axis.X ? 1 : 0),
                            endY + (axis == Direction.Axis.Y ? 1 : 0), endZ + (axis == Direction.Axis.Z ? 1 : 0));
                }

                posMutable.set(startX, startY, startZ);
                BlockPos base = SchematicUtils.getSchematicContainerPositionFromWorldPosition(posMutable,
                        region.schematic(), region.regionName(), region.placement(), region.subRegion(), region.container());

                if (base == null)
                {
                    continue;
                }

                int stepXx = 0;
                int stepXz = 0;
                int stepZx = 0;
                int stepZz = 0;
                int stepYy = 1;

                if (endX > startX)
                {
                    posMutable.set(startX + 1, startY, startZ);
                    BlockPos probe = SchematicUtils.getSchematicContainerPositionFromWorldPosition(posMutable,
                            region.schematic(), region.regionName(), region.placement(), region.subRegion(), region.container());

                    if (probe == null)
                    {
                        continue;
                    }

                    stepXx = probe.getX() - base.getX();
                    stepXz = probe.getZ() - base.getZ();
                }

                if (endZ > startZ)
                {
                    posMutable.set(startX, startY, startZ + 1);
                    BlockPos probe = SchematicUtils.getSchematicContainerPositionFromWorldPosition(posMutable,
                            region.schematic(), region.regionName(), region.placement(), region.subRegion(), region.container());

                    if (probe == null)
                    {
                        continue;
                    }

                    stepZx = probe.getX() - base.getX();
                    stepZz = probe.getZ() - base.getZ();
                }

                if (endY > startY)
                {
                    posMutable.set(startX, startY + 1, startZ);
                    BlockPos probe = SchematicUtils.getSchematicContainerPositionFromWorldPosition(posMutable,
                            region.schematic(), region.regionName(), region.placement(), region.subRegion(), region.container());

                    if (probe == null)
                    {
                        continue;
                    }

                    stepYy = probe.getY() - base.getY();
                }

                Rotation mainRotation = region.placement().getRotation();
                Rotation rotationCombined = mainRotation.getRotated(region.subRegion().getRotation());
                Mirror mirrorMain = region.placement().getMirror();
                Mirror mirrorSub = region.subRegion().getMirror();

                if (mirrorSub != Mirror.NONE
                        && (mainRotation == Rotation.CLOCKWISE_90 || mainRotation == Rotation.COUNTERCLOCKWISE_90))
                {
                    mirrorSub = mirrorSub == Mirror.FRONT_BACK ? Mirror.LEFT_RIGHT : Mirror.FRONT_BACK;
                }

                // У некоторых схем заявленный размер региона больше фактического контейнера;
                // Litematica клампит base к контейнеру, а наша экстраполяция по шагам — нет,
                // поэтому без проверки границ индекс уезжает за конец LitematicaBitArray.
                Vec3i containerSize = region.container().getSize();
                int sizeX = containerSize.getX();
                int sizeY = containerSize.getY();
                int sizeZ = containerSize.getZ();

                for (int y = startY; y <= endY; ++y)
                {
                    int containerY = base.getY() + (y - startY) * stepYy;

                    if (containerY < 0 || containerY >= sizeY)
                    {
                        continue;
                    }

                    for (int z = startZ; z <= endZ; ++z)
                    {
                        int rowX = base.getX() + (z - startZ) * stepZx;
                        int rowZ = base.getZ() + (z - startZ) * stepZz;
                        int length = endX - startX + 1;

                        for (int step = nextBlock(region.container(), 0, length, rowX, containerY, rowZ, stepXx, stepXz); step < length;
                                step = nextBlock(region.container(), step + 1, length, rowX, containerY, rowZ, stepXx, stepXz))
                        {
                            int x = startX + step;
                            int containerX = rowX + step * stepXx;
                            int containerZ = rowZ + step * stepXz;
                            BlockState stateSchematic = region.container().get(containerX, containerY, containerZ);

                            // Party: клетка другого участника — не моя часть, в счёт не идёт. Но опора за слоем у неё может быть
                            // моей (28.12.2026): раньше такую опору не считал никто — я не смотрел чужую клетку, а напарник чужую опору
                            boolean foreign = false;

                            if (region.owners() != null)
                            {
                                long cellIndex = ((long) containerY * sizeZ + containerZ) * sizeX + containerX;
                                foreign = cellIndex < region.owners().length && region.owners()[(int) cellIndex] != region.member();

                                if (foreign && ! lowOut && ! highOut)
                                {
                                    continue;
                                }
                            }

                            if (mirrorMain != Mirror.NONE)
                            {
                                stateSchematic = stateSchematic.mirror(mirrorMain);
                            }

                            if (mirrorSub != Mirror.NONE)
                            {
                                stateSchematic = stateSchematic.mirror(mirrorSub);
                            }

                            if (rotationCombined != Rotation.NONE)
                            {
                                stateSchematic = stateSchematic.rotate(rotationCombined);
                            }

                            if (lowOut || highOut)
                            {
                                int along = axis.choose(x, y, z);
                                boolean below = lowOut && along == axisMin;
                                boolean above = highOut && along == axisMax;

                                if (below || above)
                                {
                                    // Опоры зависят только от схемы и слоя и живут дольше прохода ({@link #supports}),
                                    // поэтому запоминаются у любой клетки, а в счёт идут после чанка — см. ниже
                                    final long owner = BlockPos.asLong(x, y, z);
                                    LayerSupports.collect(stateSchematic, new BlockPos(x, y, z),
                                            below && above ? outBoth : below ? outBelow : outAbove, blocks, deepSupports, cell ->
                                            {
                                                BlockState wanted = blocks.getBlockState(BlockPos.of(cell));

                                                if (! wanted.isAir())
                                                {
                                                    foundCells.add(cell);
                                                    foundStates.add(wanted);
                                                    foundOwners.add(owner);
                                                }
                                            });
                                }
                            }

                            if (foreign)
                            {
                                continue;
                            }

                            if (hiddenKnown != null || hiddenFound != null)
                            {
                                long cellKey = BlockPos.asLong(x, y, z);
                                boolean never;

                                if (hiddenKnown != null)
                                {
                                    never = hiddenKnown.contains(cellKey);
                                }
                                else
                                {
                                    posMutable.set(x, y, z);
                                    never = GhostSupport.stand(stateSchematic, mc.level.getBlockState(posMutable), posMutable,
                                            mc.level, hideView, reach) == GhostSupport.Stand.NEVER;

                                    // У края загруженного мира опора может стоять в соседнем, ещё не присланном чанке:
                                    // там мир отвечает пустотой. Клетку показываем и вердикт чанка не запоминаем
                                    if (never && nearUnloaded(mc, x, z))
                                    {
                                        never = false;
                                        hiddenUnsure = true;
                                    }

                                    if (never)
                                    {
                                        hiddenFound.add(cellKey);
                                    }
                                }

                                if (never)
                                {
                                    ++this.hiddenCounting;
                                    continue;
                                }
                            }

                            DataItems.Key dataKey = null;

                            if (region.blockEntities() != null && ItemData.matters(stateSchematic))
                            {
                                CompoundData tag = region.blockEntities().get(new BlockPos(containerX, containerY, containerZ));
                                ItemStack required = tag != null ? SchematicMaterials.withData(stateSchematic, tag, registries) : null;

                                if (required != null && DataItems.hasData(required))
                                {
                                    dataKey = new DataItems.Key(required);
                                }
                            }

                            // Невидимый свет: уровень — в данных предмета «Свет», а строки Litematica
                            // слипают все 16 уровней в одну (24.10.2026). Сущности блока у него нет
                            if (dataKey == null && stateSchematic.getBlock() instanceof net.minecraft.world.level.block.LightBlock)
                            {
                                dataKey = new DataItems.Key(ItemData.lightStack(stateSchematic));
                            }

                            if (dataKey != null)
                            {
                                this.dataTotal.addTo(dataKey, 1);
                            }
                            else
                            {
                                this.countsTotal.addTo(stateSchematic, 1);
                            }

                            if (! verified)
                            {
                                if (cached == null)
                                {
                                    if (dataKey != null)
                                    {
                                        this.dataMissing.addTo(dataKey, 1);
                                    }
                                    else
                                    {
                                        this.countsMissing.addTo(stateSchematic, 1);
                                    }
                                }
                                else if (dataKey != null)
                                {
                                    cachedData.computeIfAbsent(dataKey, key -> new Object2IntOpenHashMap<>())
                                            .addTo(stateSchematic, 1);
                                }

                                continue;
                            }

                            posMutable.set(x, y, z);
                            BlockState stateClient = mc.level.getBlockState(posMutable);

                            if (dataKey != null)
                            {
                                if (emptyCell(stateSchematic, stateClient))
                                {
                                    chunkMissingData.addTo(dataKey, 1);
                                    foldMissing.addTo(stateSchematic, 1);
                                }
                                else
                                {
                                    // Ваза с одним и тем же черепком на всех сторонах: поворот не важен
                                    boolean stateDiffers = differs(ItemData.potFacingOf(stateSchematic, stateClient,
                                            ItemData.sameSides(ItemData.sherds(dataKey.sample()))), stateClient, ignoreState);
                                    boolean otherBlock = stateDiffers && stateClient.getBlock() != stateSchematic.getBlock();
                                    // Блок тот, а узор (черепки, профиль) — другой: стоит не то, что в схеме.
                                    // У блока другого типа предмет другой заведомо — данные не читаем
                                    boolean otherItem = ! otherBlock && ! snapshot
                                            && ! ItemData.same(ItemData.required(mc.level, posMutable, stateClient),
                                                    dataKey.sample());

                                    if (stateDiffers || otherItem)
                                    {
                                        chunkMismatchData.addTo(dataKey, 1);
                                        foldMismatch.addTo(stateSchematic, 1);

                                        if (otherBlock || otherItem)
                                        {
                                            chunkWrongData.addTo(dataKey, 1);
                                            foldWrong.addTo(stateSchematic, 1);
                                        }
                                    }
                                }

                                continue;
                            }

                            if (emptyCell(stateSchematic, stateClient))
                            {
                                chunkMissing.addTo(stateSchematic, 1);
                            }
                            else if (Potting.needsPlant(stateSchematic, stateClient))
                            {
                                // Пустой горшок на месте горшка с цветком — не «не тот блок», а
                                // недостроенный: горшок готов, нужен только цветок (сажается кликом)
                                chunkMissing.addTo(Potting.plantState(stateSchematic), 1);
                            }
                            else
                            {
                                // Клетка без данных — ваза здесь обычная, без узора: как её ни поверни, поставлена верно
                                boolean stateDiffers = differs(ItemData.potFacingOf(stateSchematic, stateClient, true),
                                        stateClient, ignoreState);
                                boolean otherBlock = stateDiffers && stateClient.getBlock() != stateSchematic.getBlock();
                                // Схема просит обычный флаг (горшок, голову), а стоит узорный того же вида: состояние
                                // то же, предмет — другой. Клетки с данными сверяются выше, обычные — здесь
                                boolean otherItem = ! otherBlock && ! snapshot && region.blockEntities() != null
                                        && ItemData.matters(stateSchematic)
                                        && DataItems.hasData(ItemData.required(mc.level, posMutable, stateClient));

                                if (stateDiffers || otherItem)
                                {
                                    chunkMismatch.addTo(stateSchematic, 1);

                                    if (otherBlock || otherItem)
                                    {
                                        chunkWrong.addTo(stateSchematic, 1);
                                    }
                                }
                            }
                        }
                    }
                }

                budget -= (long) (endX - startX + 1) * (endY - startY + 1) * (endZ - startZ + 1);
            }

            LongOpenHashSet hiddenNow = hiddenKnown != null ? hiddenKnown : hiddenFound;
            SupportCells chunkSupports = null;

            if (knownSupports != null)
            {
                chunkSupports = knownSupports.get(chunkKey);
            }
            else if (foundCells != null && ! foundCells.isEmpty())
            {
                chunkSupports = new SupportCells(foundCells.toLongArray(), foundStates.toArray(new BlockState[0]),
                        foundOwners.toLongArray());

                if (this.supportsBuilding != null)
                {
                    this.supportsBuilding.put(chunkKey, chunkSupports);
                }
            }

            // Без режима — как с 13.10.2026: опора вне слоя в счёте всегда. В режиме «скрывать без опоры» она строится
            // в этой работе только при «Опоре с соседнего слоя», и только для клетки, которая сама в счёте
            if (chunkSupports != null && (! hide || this.hideFromLayers))
            {
                for (int i = 0; i < chunkSupports.cells().length; ++i)
                {
                    if (hiddenNow != null && hiddenNow.contains(chunkSupports.owners()[i]))
                    {
                        continue;
                    }

                    // Party: опора нужна клетке напарника. Скрыта ли та клетка, в моём счёте не записано — решаем здесь
                    if (hide && verified && ! this.partyRegions.isEmpty() && ! this.partyCellMine(chunkSupports.owners()[i])
                            && neverStands(mc, hideView, chunkSupports.owners()[i], reach))
                    {
                        continue;
                    }

                    // В режиме: опору, которой в мире ещё нет и которая сама не встанет, с этого слоя не поставить —
                    // в список она не идёт (блок слоя держится тогда на другой своей опоре). 24.11.2026
                    if (hide && verified && unplaceableSupport(mc, hideView, chunkSupports.wanted()[i],
                            chunkSupports.cells()[i], chunkSupports.owners()[i]))
                    {
                        continue;
                    }

                    if (! this.partyCellMine(chunkSupports.cells()[i]))
                    {
                        continue;
                    }

                    this.countSupport(mc, chunkSupports.wanted()[i], chunkSupports.cells()[i], verified, cached, ignoreState,
                            chunkMissing, chunkMismatch, chunkWrong);
                }
            }

            if (hiddenFound != null)
            {
                // Проверки опоры дороже простой сверки клетки — платим ими из бюджета тика, чтобы большой слой
                // с опорами разложился на несколько тиков, а не подвесил один
                budget -= GhostSupport.takeStandWork() * STAND_WORK_COST;
                ++this.standChunksComputed;

                if (! hiddenUnsure)
                {
                    this.standKnown.put(chunkKey, hiddenFound);
                    this.standKnownAt.put(chunkKey, standNow);
                }
                else
                {
                    this.standKnown.remove(chunkKey);
                    this.standKnownAt.remove(chunkKey);
                }
            }

            List<SchematicEntities.Wanted> chunkEntities = this.entitiesInChunks.get(pos);

            if (! chunkEntities.isEmpty())
            {
                this.countEntities(mc, chunkEntities, verified ? schematicWorld : null, verified && ! snapshot, shortfall);
            }

            if (verified)
            {
                accumulate(this.countsMissing, this.countsMismatch, chunkMissing, chunkMismatch, chunkWrong, shortfall);
                accumulate(this.dataMissing, this.dataMismatch, chunkMissingData, chunkMismatchData, chunkWrongData,
                        shortfall);
                cache.put(chunkKey, merged(chunkMissing, foldMissing), merged(chunkMismatch, foldMismatch),
                        merged(chunkWrong, foldWrong),
                        new VerifyCache.DataCounts(chunkMissingData, chunkMismatchData, chunkWrongData,
                                foldMissing, foldMismatch, foldWrong),
                        hide ? hiddenNow : null);
            }
            else if (cached != null)
            {
                this.addCached(cached, cachedData, shortfall);
            }

            boolean near = mc.player != null && Math.abs((mc.player.getBlockX() >> 4) - pos.x()) <= 1
                    && Math.abs((mc.player.getBlockZ() >> 4) - pos.z()) <= 1;
            long expires = near && ! this.dataTotal.isEmpty() ? standNow + TALLY_NEAR_TTL_MS
                    : standNow + TALLY_TTL_MS + Math.floorMod(chunkKey * 0x9E3779B97F4A7C15L >>> 20, TALLY_TTL_MS);

            if (hide && verified && this.standKnownAt.containsKey(chunkKey))
            {
                expires = Math.min(expires, this.standKnownAt.get(chunkKey) + standTtl(chunkKey));
            }

            Tally done = new Tally(this, this.hiddenCounting, source, expires);
            this.restore(whole);
            this.add(done);

            if (smooth && ! hiddenUnsure && ! forceFull)
            {
                this.tallies.put(chunkKey, done);
            }
            else
            {
                this.tallies.remove(chunkKey);
            }
        }

        if (this.pendingChunks.isEmpty())
        {
            this.publishResults(mc);
        }
    }

    /**
     * Следующий непустой блок ряда схемы, начиная с {@code from}; {@code length} — дальше пусто. Отдельным методом не для
     * красоты: внутри {@link #processChunks} этот перебор Java компилировала подолгу и бросала, и чанк стоил 7 мс вместо 1.
     */
    private static int nextBlock(LitematicaBlockStateContainer container, int from, int length, int rowX, int y, int rowZ,
            int stepX, int stepZ)
    {
        Vec3i size = container.getSize();
        int sizeX = size.getX();
        int sizeZ = size.getZ();

        for (int step = from; step < length; ++step)
        {
            int x = rowX + step * stepX;
            int z = rowZ + step * stepZ;

            if (x < 0 || x >= sizeX || z < 0 || z >= sizeZ)
            {
                continue;
            }

            BlockState state = container.get(x, y, z);

            if (! state.isAir() && state.getBlock() != Blocks.STRUCTURE_VOID)
            {
                return step;
            }
        }

        return length;
    }

    /** Вернуть общие счётчики прохода, отложенные на время чанка. */
    private void restore(Tally whole)
    {
        this.countsTotal = whole.total;
        this.countsMissing = whole.missing;
        this.countsMismatch = whole.mismatch;
        this.dataTotal = whole.dataTotal;
        this.dataMissing = whole.dataMissing;
        this.dataMismatch = whole.dataMismatch;
        this.hiddenCounting = whole.hidden;
    }

    private void add(Tally chunk)
    {
        pour(this.countsTotal, chunk.total);
        pour(this.countsMissing, chunk.missing);
        pour(this.countsMismatch, chunk.mismatch);
        pour(this.dataTotal, chunk.dataTotal);
        pour(this.dataMissing, chunk.dataMissing);
        pour(this.dataMismatch, chunk.dataMismatch);
        this.hiddenCounting += chunk.hidden;
    }

    private static <K> void pour(Object2IntOpenHashMap<K> into, Object2IntOpenHashMap<K> part)
    {
        for (var it = part.object2IntEntrySet().fastIterator(); it.hasNext(); )
        {
            var entry = it.next();
            into.addTo(entry.getKey(), entry.getIntValue());
        }
    }

    private void publishResults(Minecraft mc)
    {
        if (this.supportsBuilding != null)
        {
            // Проход дошёл до конца — найденные опоры годятся для следующих пересчётов с той же подписью
            this.supports = this.supportsBuilding;
            this.supportsBuilding = null;
            this.supportsBuiltAt = Util.getMillis();
            this.supportsReady = true;
        }

        long total = 0L;
        long missing = 0L;

        for (BlockState state : this.countsTotal.keySet())
        {
            total += this.countsTotal.getInt(state);
        }

        for (BlockState state : this.countsMissing.keySet())
        {
            missing += this.countsMissing.getInt(state);
        }

        for (DataItems.Key key : this.dataTotal.keySet())
        {
            total += this.dataTotal.getInt(key);
        }

        for (DataItems.Key key : this.dataMissing.keySet())
        {
            missing += this.dataMissing.getInt(key);
        }

        for (DataItems.Key key : this.entityTotal.keySet())
        {
            total += this.entityTotal.getInt(key);
        }

        for (DataItems.Key key : this.entityMissing.keySet())
        {
            missing += this.entityMissing.getInt(key);
        }

        Object2IntOpenHashMap<BlockState> countsTotal = this.countsTotal;
        Object2IntOpenHashMap<BlockState> countsMissing = this.countsMissing;

        List<MaterialListEntry> list = MaterialRows.build(
                new MaterialRows.Counts<>(countsTotal, countsMissing, this.countsMismatch),
                new MaterialRows.Counts<>(this.dataTotal, this.dataMissing, this.dataMismatch),
                new MaterialRows.Counts<>(this.entityTotal, this.entityMissing, this.entityMismatch),
                mc.player);

        this.pinned = new Snapshot(new Object2IntOpenHashMap<>(countsTotal),
                new Object2IntOpenHashMap<>(countsMissing),
                new Object2IntOpenHashMap<>(this.countsMismatch),
                new Object2IntOpenHashMap<>(this.dataTotal),
                new Object2IntOpenHashMap<>(this.dataMissing),
                new Object2IntOpenHashMap<>(this.dataMismatch),
                new Object2IntOpenHashMap<>(this.entityTotal),
                new Object2IntOpenHashMap<>(this.entityMissing),
                new Object2IntOpenHashMap<>(this.entityMismatch),
                total, missing, this.hiddenCounting, String.join(", ", this.placementNames), dimensionId(mc));
        this.showingPinned = false;
        this.publish(list, total, missing, this.hiddenCounting, this.unverifiedCounting, this.cachedCounting);
    }

    /**
     * Размещений в этом измерении нет, но закрепление включено и снимок снят в другом
     * измерении — показываем его. Итоги схемы заморожены, «есть в инвентаре» — живое.
     * Кэш проверки здесь не трогаем: он ключуется по миру и измерению, а мы в чужом.
     */
    private boolean publishPinned(Minecraft mc)
    {
        Snapshot snap = this.pinned;

        if (snap == null || ! LayerListConfigs.PIN_ACROSS_DIMENSIONS.getBooleanValue()
                || snap.dimension().equals(dimensionId(mc)))
        {
            return false;
        }

        List<MaterialListEntry> list = MaterialRows.build(
                new MaterialRows.Counts<>(snap.total(), snap.missing(), snap.mismatch()),
                new MaterialRows.Counts<>(snap.dataTotal(), snap.dataMissing(), snap.dataMismatch()),
                new MaterialRows.Counts<>(snap.entityTotal(), snap.entityMissing(), snap.entityMismatch()),
                mc.player);
        this.publish(list, snap.blocksTotal(), snap.blocksMissing(), snap.blocksHidden(), 0, 0);
        this.showingPinned = true;
        return true;
    }

    private static String dimensionId(Minecraft mc)
    {
        return mc.level != null ? mc.level.dimension().identifier().toString() : "";
    }

    private void publish(List<MaterialListEntry> list, long total, long missing, long hidden, int unverified, int cached)
    {
        // Party: список HUD — долей участника (чужие предметы уходят). Таблице «Материалы» долю ставит сама вкладка
        if (this.target.hud())
        {
            // Числа уже доля: в счёт шли только клетки участника (PartyCells), делить ещё раз нечего
            this.partyShare = Parties.hud();
        }

        // Таблице нужны и готовые строки («Всё» — вся постройка); прятать готовое — дело только HUD
        if (this.target.hud() && LayerListConfigs.ONLY_MISSING.getBooleanValue())
        {
            list.removeIf(entry -> entry.getCountMissing() <= 0);
        }

        Comparator<MaterialListEntry> byName =
                Comparator.comparing(entry -> DataItems.label(entry.getStack()));

        if (LayerListConfigs.SORT_BY_NAME.getBooleanValue())
        {
            list.sort(byName);
        }
        else
        {
            list.sort(Comparator.comparingInt(MaterialListEntry::getCountMissing).reversed().thenComparing(byName));
        }

        this.allEntries = list;
        this.stockSignature = this.stockSignature();
        this.applyStock(this.stockSignature != -1L);
        this.blocksTotal = total;
        this.blocksMissing = missing;
        this.blocksHidden = hidden;
        this.unverifiedChunks = unverified;
        this.cachedChunks = cached;
        this.hasData = true;

        this.abortCounting();
        this.idleTicks = 0;
        this.syncSearchToPage();
        this.cache.save(false);
    }

    /**
     * Сущности схемы этого чанка: итог — всегда; «не хватает» и «не то» — сверкой с миром, когда чанк клиента
     * загружен, иначе по последней сверке вблизи ({@link EntityMemory}), а без неё — «не хватает» (как блоки
     * чанка без кэша проверки). Сверка идёт с голограммой из мира схемы (там у сущности точные поворот, цвет и
     * содержимое); без голограммы — только «есть ли рядом сущность того же типа».
     */
    private void countEntities(Minecraft mc, List<SchematicEntities.Wanted> wanted, @Nullable WorldSchematic schematicWorld,
                               boolean verified, Shortfall shortfall)
    {
        Object2IntOpenHashMap<DataItems.Key> missing = new Object2IntOpenHashMap<>();
        Object2IntOpenHashMap<DataItems.Key> mismatch = new Object2IntOpenHashMap<>();

        for (SchematicEntities.Wanted entity : wanted)
        {
            List<ItemStack> items = entity.items();

            for (ItemStack item : items)
            {
                this.entityTotal.addTo(new DataItems.Key(item), 1);
            }

            if (mc.level == null)
            {
                continue;
            }

            // Чанк загружен — сверка с миром (дальше радиуса сущностей сервера — последняя сверка вблизи). Чанка у
            // клиента нет (не загружен, снимок Bobby) — только последняя сверка вблизи, как кэш проверки у блоков.
            // Сверки не было ни разу — «не хватает», как блоки чанка без кэша
            List<SchematicEntities.Status> statuses = verified ? SchematicEntities.verdict(mc, schematicWorld, entity)
                    : SchematicEntities.counted(mc, entity);

            if (statuses == null)
            {
                continue;
            }

            for (int i = 0; i < items.size() && i < statuses.size(); ++i)
            {
                if (statuses.get(i) == SchematicEntities.Status.MISSING)
                {
                    missing.addTo(new DataItems.Key(items.get(i)), 1);
                }
                else if (statuses.get(i) == SchematicEntities.Status.MISMATCH)
                {
                    mismatch.addTo(new DataItems.Key(items.get(i)), 1);
                }
            }
        }

        // У сущности «не то» — поворот, сюжет картины, содержимое рамки: проверка относит это к «не тому
        // состоянию», «не того блока» у сущностей нет
        accumulate(this.entityMissing, this.entityMismatch, missing, mismatch, null, shortfall);
    }

    /**
     * Опора вне слоя ({@link LayerSupports}) — в счёт чанка, где стоит её блок слоя: итог всегда, «не хватает»
     * и «не то» — как у клеток слоя (по миру в загруженном чанке, иначе всё недостаёт или берётся из кэша).
     * {@code wanted} — блок схемы в клетке опоры, не воздух.
     */
    /**
     * Клетка опоры в мире свободна, а сам блок опоры в ней не встанет: держаться не на чем или упадёт. Опора может
     * держаться на самом блоке слоя (лист большой бросянки — на её стебле): тогда она ставится следом за ним и в
     * список идёт, поэтому мир для проверки — с блоком слоя {@code owner} на месте.
     */
    private static boolean unplaceableSupport(Minecraft mc, net.minecraft.world.level.BlockGetter schematic, BlockState wanted, long cell,
            long owner)
    {
        BlockPos pos = BlockPos.of(cell);

        if (! emptyCell(wanted, mc.level.getBlockState(pos)))
        {
            return false;
        }

        BlockPos ownerPos = BlockPos.of(owner);
        return ! GhostSupport.standsAlone(wanted, GhostSupport.with(mc.level, ownerPos, schematic.getBlockState(ownerPos)), pos);
    }

    /** Блок схемы в клетке без опоры и в этой работе её не получит — та же проверка, что у скрытых клеток своего счёта. */
    private static boolean neverStands(Minecraft mc, SchematicBlocks schematic, long cell, GhostSupport.Reach reach)
    {
        BlockPos pos = BlockPos.of(cell);
        return GhostSupport.stand(schematic.getBlockState(pos), mc.level.getBlockState(pos), pos, mc.level, schematic, reach)
                == GhostSupport.Stand.NEVER && ! nearUnloaded(mc, pos.getX(), pos.getZ());
    }

    private void countSupport(Minecraft mc, BlockState wanted, long cell, boolean verified,
                              @Nullable VerifyCache.ChunkCounts cached, boolean ignoreState,
                              @Nullable Object2IntOpenHashMap<BlockState> chunkMissing,
                              @Nullable Object2IntOpenHashMap<BlockState> chunkMismatch,
                              @Nullable Object2IntOpenHashMap<BlockState> chunkWrong)
    {
        BlockPos pos = BlockPos.of(cell);
        this.countsTotal.addTo(wanted, 1);

        if (! verified || chunkMissing == null || chunkMismatch == null)
        {
            if (cached == null)
            {
                this.countsMissing.addTo(wanted, 1);
            }

            return;
        }

        BlockState have = mc.level.getBlockState(pos);

        if (emptyCell(wanted, have))
        {
            chunkMissing.addTo(wanted, 1);
        }
        else if (differs(wanted, have, ignoreState))
        {
            chunkMismatch.addTo(wanted, 1);

            if (chunkWrong != null && have.getBlock() != wanted.getBlock())
            {
                chunkWrong.addTo(wanted, 1);
            }
        }
    }

    /**
     * Недостача чанка из кэша. Кэш считает по состоянию, клетки с данными сложены туда же; проверенный в этой
     * игре чанк помнит и их раскладку по ключам. Чанк из файла кэша её не знает — тогда недостача состояния
     * отдаётся сначала клеткам с данными этого чанка ({@code data}), остаток — обычным.
     */
    private void addCached(VerifyCache.ChunkCounts cached, HashMap<DataItems.Key, Object2IntOpenHashMap<BlockState>> data,
                           Shortfall shortfall)
    {
        Object2IntOpenHashMap<BlockState> missing = new Object2IntOpenHashMap<>(cached.missing());
        Object2IntOpenHashMap<BlockState> mismatch = new Object2IntOpenHashMap<>(cached.mismatch());
        // «Не тот блок» — часть «не то»; чанк из файла кэша до 27.11.2026 её не знает (пусто до первой проверки)
        Object2IntOpenHashMap<BlockState> wrong = new Object2IntOpenHashMap<>(cached.wrong());
        Object2IntOpenHashMap<DataItems.Key> missingData = new Object2IntOpenHashMap<>();
        Object2IntOpenHashMap<DataItems.Key> mismatchData = new Object2IntOpenHashMap<>();
        Object2IntOpenHashMap<DataItems.Key> wrongData = new Object2IntOpenHashMap<>();
        VerifyCache.DataCounts known = cached.data();

        if (known != null)
        {
            take(missing, known.foldMissing());
            take(mismatch, known.foldMismatch());
            take(wrong, known.foldWrong());
            missingData = known.missing();
            mismatchData = known.mismatch();
            wrongData = known.wrong();
        }
        else
        {
            // Файл кэша раскладки по ключам не хранит: недостачу состояния получают клетки с данными по очереди. Очередь —
            // всегда одна и та же (по ключу предмета), иначе при каждом заходе в игру её получали бы разные строки
            List<Map.Entry<DataItems.Key, Object2IntOpenHashMap<BlockState>>> ordered = new ArrayList<>(data.entrySet());
            ordered.sort(Comparator.comparing(e -> String.valueOf(DataItems.dataId(e.getKey().sample()))));

            for (var keyEntry : ordered)
            {
                for (var entry : keyEntry.getValue().object2IntEntrySet())
                {
                    BlockState state = entry.getKey();
                    int cells = entry.getIntValue();
                    int absent = Math.min(cells, missing.getInt(state));
                    int off = Math.min(cells - absent, mismatch.getInt(state));

                    if (absent > 0)
                    {
                        missing.addTo(state, -absent);
                        missingData.addTo(keyEntry.getKey(), absent);
                    }

                    if (off > 0)
                    {
                        mismatch.addTo(state, -off);
                        mismatchData.addTo(keyEntry.getKey(), off);

                        // Из них «не тот блок» — тем же порядком: сколько его есть у состояния, столько и уходит
                        int other = Math.min(off, wrong.getInt(state));

                        if (other > 0)
                        {
                            wrong.addTo(state, -other);
                            wrongData.addTo(keyEntry.getKey(), other);
                        }
                    }
                }
            }

            missing.object2IntEntrySet().removeIf(entry -> entry.getIntValue() <= 0);
            mismatch.object2IntEntrySet().removeIf(entry -> entry.getIntValue() <= 0);
            wrong.object2IntEntrySet().removeIf(entry -> entry.getIntValue() <= 0);
        }

        accumulate(this.countsMissing, this.countsMismatch, missing, mismatch, wrong, shortfall);
        accumulate(this.dataMissing, this.dataMismatch, missingData, mismatchData, wrongData, shortfall);
    }

    /** Вычесть счёт {@code part} из {@code from}; что ушло в ноль — убрать. */
    private static void take(Object2IntOpenHashMap<BlockState> from, Object2IntOpenHashMap<BlockState> part)
    {
        for (var entry : part.object2IntEntrySet())
        {
            int left = from.getInt(entry.getKey()) - entry.getIntValue();

            if (left > 0)
            {
                from.put(entry.getKey(), left);
            }
            else
            {
                from.removeInt(entry.getKey());
            }
        }
    }

    /**
     * Долить счёт чанка в общий. Несовпадения ({@code mismatch}) идут и в «не хватает» целиком в режиме
     * {@link Shortfall#ALL}; в режиме {@link Shortfall#WRONG_BLOCKS} — только их часть «не тот блок» ({@code wrong},
     * не больше самого несовпадения по ключу; {@code null} — такой части нет); в {@link Shortfall#EMPTY} — не идут.
     */
    private static <K> void accumulate(Object2IntOpenHashMap<K> intoMissing, Object2IntOpenHashMap<K> intoMismatch,
                               Object2IntOpenHashMap<K> missing, Object2IntOpenHashMap<K> mismatch,
                               @Nullable Object2IntOpenHashMap<K> wrong, Shortfall shortfall)
    {
        for (var entry : missing.object2IntEntrySet())
        {
            intoMissing.addTo(entry.getKey(), entry.getIntValue());
        }

        for (var entry : mismatch.object2IntEntrySet())
        {
            intoMismatch.addTo(entry.getKey(), entry.getIntValue());

            if (shortfall == Shortfall.ALL)
            {
                intoMissing.addTo(entry.getKey(), entry.getIntValue());
            }
            else if (shortfall == Shortfall.WRONG_BLOCKS && wrong != null)
            {
                int other = Math.min(entry.getIntValue(), wrong.getInt(entry.getKey()));

                if (other > 0)
                {
                    intoMissing.addTo(entry.getKey(), other);
                }
            }
        }
    }

    private static Object2IntOpenHashMap<BlockState> merged(Object2IntOpenHashMap<BlockState> a, Object2IntOpenHashMap<BlockState> b)
    {
        if (b.isEmpty())
        {
            return a;
        }

        Object2IntOpenHashMap<BlockState> out = new Object2IntOpenHashMap<>(a);

        for (var entry : b.object2IntEntrySet())
        {
            out.addTo(entry.getKey(), entry.getIntValue());
        }

        return out;
    }

    /**
     * Стоит в мире не то, что в схеме. Кроме точного совпадения и «Игнорировать состояние»
     * (тот же блок), своё правило у лоз: возраст у них при установке случайный, а голова на
     * месте тела — недостроенная колонна, а не ошибка; см. {@link GrowingPlants#sameForList}.
     */
    private static boolean differs(BlockState schematic, BlockState client, boolean ignoreState)
    {
        if (client == schematic || (ignoreState && client.getBlock() == schematic.getBlock()))
        {
            return false;
        }

        // Угол ступени другой записью — та же фигура (Easy Place сам ставит так, где ваниль иначе не соберёт)
        if (com.aell.layerlist.easyplace.Stairs.sameShape(schematic, client))
        {
            return false;
        }

        // Статуя медного голема: поза и поворот — не материал (предмет тот же, позу меняет клик, поворот — как у
        // остальных блоков, по «Игнорировать состояние»). Окисленность и воск — другой блок, сюда не доходят
        if (schematic.getBlock() instanceof net.minecraft.world.level.block.CopperGolemStatueBlock
                && client.is(schematic.getBlock()))
        {
            return client.getValue(net.minecraft.world.level.block.CopperGolemStatueBlock.FACING)
                    != schematic.getValue(net.minecraft.world.level.block.CopperGolemStatueBlock.FACING)
                    || client.getValue(net.minecraft.world.level.block.CopperGolemStatueBlock.WATERLOGGED)
                    != schematic.getValue(net.minecraft.world.level.block.CopperGolemStatueBlock.WATERLOGGED);
        }

        // Полка: «запитана» и цепочка зависят от редстоуна рядом, а не от того, какую полку
        // поставили, — разница в них не про материал. Важны сторона и вода.
        if (schematic.getBlock() instanceof ShelfBlock && client.is(schematic.getBlock()))
        {
            return client.getValue(ShelfBlock.FACING) != schematic.getValue(ShelfBlock.FACING)
                    || client.getValue(ShelfBlock.WATERLOGGED) != schematic.getValue(ShelfBlock.WATERLOGGED);
        }

        return ! GrowingPlants.sameForList(schematic, client);
    }

    /**
     * Клетка «пуста» для подсчёта: воздух, жидкость, выпавший слой снега или трава и прочее, во что блок ставится
     * прямо. Ламинария и водоросли ставятся в воду — вода в их клетке значит «не поставлено», а не «стоит не то»
     * (с «Нехватка — только пустые» они иначе вовсе выпадали из нехватки).
     */
    private static boolean emptyCell(BlockState schematic, BlockState client)
    {
        if (client.isAir())
        {
            return true;
        }

        // Схема сама просит воду или лаву: такой же источник в мире — построено, а не «пусто» (1.0.22: строка
        // «Ведро воды» у фонтанов и прудов не уменьшалась никогда). Течение на месте источника — по-прежнему пусто
        if (client.getBlock() instanceof LiquidBlock)
        {
            // Растёкшаяся ровно как в схеме — тоже построено: ставить в такую клетку нечего
            return client != schematic
                    && ! (schematic.getBlock() == client.getBlock() && client.getValue(LiquidBlock.LEVEL) == 0);
        }

        // Снег, выпавший сверху, на месте блока схемы — клетка не построена, а не «стоит не то»: иначе с
        // «Только пустые места» блок пропадал из HUD (13.11.2026). Схема сама просит слой снега — сверка как обычно
        if (client.is(Blocks.SNOW) && ! schematic.is(Blocks.SNOW))
        {
            return true;
        }

        // Трава, папоротник, огонь: блок ставится прямо в них, расчищать нечего — это тоже «не поставлено».
        // Воду из схемы в водоросли не налить так, чтобы что-то изменилось, — там сверка как обычно
        return client.canBeReplaced() && client.getBlock() != schematic.getBlock()
                && ! (schematic.getBlock() instanceof LiquidBlock);
    }

    /**
     * Часть бокса, которая попадает в диапазон слоёв; null — не попадает ничего. Обрезку делает
     * malilib ({@code LayerRange.getClampedBox} с 26.2, раньше режем сами); здесь — только случаи, где его ответ расходится с
     * тем, что нужно счёту: он строит итог через {@code createProper}, то есть вывернутый бокс или
     * вывернутый диапазон не отбрасывает, а разворачивает, а без оси падает на {@code switch}.
     */
    static @Nullable IntBoundingBox layerClamp(IntBoundingBox bb, LayerRange range, boolean rangeAll)
    {
        // Бокс «наизнанку» пуст при любом диапазоне
        if (bb.minX() > bb.maxX() || bb.minY() > bb.maxY() || bb.minZ() > bb.maxZ())
        {
            return null;
        }

        // Весь объём (режим ALL или область счёта без слоёв) и диапазон без оси бокс не режут
        if (rangeAll || range.getAxis() == null)
        {
            return bb;
        }

        // LAYER_RANGE с min > max бывает только из файла настроек — в такой диапазон не попадает ничего
        int lo = range.getLayerMin();
        int hi = range.getLayerMax();

        if (lo > hi)
        {
            return null;
        }

        // malilib 0.28 (26.1.2): метода getClampedBox ещё нет — режем по оси диапазона сами, как в порте 1.21.11
        Direction.Axis axis = range.getAxis();
        int from = Math.max(bb.getMinValueForAxis(axis), lo);
        int to = Math.min(bb.getMaxValueForAxis(axis), hi);

        if (from > to)
        {
            return null;
        }

        return switch (axis)
        {
            case X -> new IntBoundingBox(from, bb.minY(), bb.minZ(), to, bb.maxY(), bb.maxZ());
            case Y -> new IntBoundingBox(bb.minX(), from, bb.minZ(), bb.maxX(), to, bb.maxZ());
            case Z -> new IntBoundingBox(bb.minX(), bb.minY(), from, bb.maxX(), bb.maxY(), to);
        };
    }

    /** Чанк клиента — кэш-чанк Bobby ({@code FakeChunk}), а не присланный сервером. */
    private static boolean bobbyChunk(Minecraft mc, ChunkPos pos)
    {
        net.minecraft.world.level.chunk.LevelChunk chunk = mc.level.getChunkSource().getChunk(pos.x(), pos.z(),
                net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
        return chunk != null && chunk.getClass().getName().equals("de.johni0702.minecraft.bobby.FakeChunk");
    }

    private static long chunkKey(ChunkPos pos)
    {
        return chunkKey(pos.x(), pos.z());
    }

    private static long chunkKey(int chunkX, int chunkZ)
    {
        return ((long) chunkZ << 32) | (chunkX & 0xFFFFFFFFL);
    }

    /** Срок годности вердиктов чанка: от одного до двух {@link #STAND_TTL_MS}, у каждого чанка свой. */
    private static long standTtl(long chunkKey)
    {
        return STAND_TTL_MS + Math.floorMod(chunkKey * 0x9E3779B97F4A7C15L >>> 20, STAND_TTL_MS);
    }

    /** Клетка стоит у границы с чанком, которого у клиента нет: что там в мире — неизвестно. */
    private static boolean nearUnloaded(Minecraft mc, int x, int z)
    {
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        int inX = x & 15;
        int inZ = z & 15;
        int sideX = inX < UNLOADED_MARGIN ? -1 : inX > 15 - UNLOADED_MARGIN ? 1 : 0;
        int sideZ = inZ < UNLOADED_MARGIN ? -1 : inZ > 15 - UNLOADED_MARGIN ? 1 : 0;

        return (sideX != 0 && ! WorldUtils.isClientChunkLoaded(mc.level, chunkX + sideX, chunkZ))
                || (sideZ != 0 && ! WorldUtils.isClientChunkLoaded(mc.level, chunkX, chunkZ + sideZ))
                || (sideX != 0 && sideZ != 0 && ! WorldUtils.isClientChunkLoaded(mc.level, chunkX + sideX, chunkZ + sideZ));
    }

    /**
     * Блок в мире сменился: вердикты опоры этого чанка и соседних больше не годятся (опору поставили или сломали —
     * клетки рядом и через границу чанка решаются заново в следующем проходе). Сам пересчёт будит {@link #markDirty}.
     */
    public void onWorldBlockChanged(BlockPos pos)
    {
        if (this.standKnown.isEmpty() && this.tallies.isEmpty())
        {
            return;
        }

        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        int inX = pos.getX() & 15;
        int inZ = pos.getZ() & 15;
        long now = Util.getMillis();

        for (int dx = -1; dx <= 1; ++dx)
        {
            for (int dz = -1; dz <= 1; ++dz)
            {
                long key = chunkKey(chunkX + dx, chunkZ + dz);

                // Свой чанк и сосед, до которого блок достаёт, — сразу. Дальше опора доходит только цепочкой (опора
                // опоры): остальные соседи решатся заново через NEIGHBOUR_MS, а не на каждый поставленный блок
                if (reaches(dx, inX) && reaches(dz, inZ))
                {
                    this.standKnown.remove(key);
                    this.standKnownAt.remove(key);
                    this.tallies.remove(key);
                    continue;
                }

                if (this.standKnownAt.containsKey(key))
                {
                    this.standKnownAt.put(key, Math.min(this.standKnownAt.get(key), now - standTtl(key) + NEIGHBOUR_MS));
                }

                Tally tally = this.tallies.get(key);

                if (tally != null && this.hideMode)
                {
                    tally.expires = Math.min(tally.expires, now + NEIGHBOUR_MS);
                }
            }
        }
    }

    private static boolean reaches(int side, int in)
    {
        return side == 0 || (side < 0 ? in < UNLOADED_MARGIN : in > 15 - UNLOADED_MARGIN);
    }

    /** Поменялись блоки (установка, ломка, клик): счёт обновится сам, но не чаще раза в {@link #BLOCKS_GAP_TICKS} тиков. */
    public void blocksChanged()
    {
        this.blocksDirty = true;
    }

    /** {@code blockEntities} — данные блоков региона из файла схемы, по координатам контейнера. */
    /**
     * {@code owners}/{@code member} — Party: участник каждой клетки контейнера и чьи клетки считать
     * ({@link PartyCells}); {@code null} — считать все.
     */
    private record RegionRef(SchematicPlacement placement, SubRegionPlacement subRegion, LitematicaSchematic schematic,
                             String regionName, LitematicaBlockStateContainer container,
                             @Nullable Map<BlockPos, CompoundData> blockEntities, byte @Nullable [] owners, int member) {}

    private record PartyRegion(RegionRef region, List<Box> boxes, PartyCells.Mine mine) {}

    /** Регион схемы с Party, в чью рамку попадает клетка мира; {@code null} — такой нет. */
    private @Nullable PartyRegion partyRegionAt(BlockPos pos)
    {
        for (PartyRegion party : this.partyRegions)
        {
            for (Box box : party.boxes())
            {
                BlockPos a = box.getPos1();
                BlockPos b = box.getPos2();

                if (a != null && b != null
                        && pos.getX() >= Math.min(a.getX(), b.getX()) && pos.getX() <= Math.max(a.getX(), b.getX())
                        && pos.getY() >= Math.min(a.getY(), b.getY()) && pos.getY() <= Math.max(a.getY(), b.getY())
                        && pos.getZ() >= Math.min(a.getZ(), b.getZ()) && pos.getZ() <= Math.max(a.getZ(), b.getZ()))
                {
                    return party;
                }
            }
        }

        return null;
    }

    /** Клетка мира (опора вне слоя) — моя по Party или вне схем с Party. */
    private boolean partyCellMine(long cell)
    {
        if (this.partyRegions.isEmpty())
        {
            return true;
        }

        BlockPos pos = BlockPos.of(cell);
        PartyRegion party = this.partyRegionAt(pos);
        RegionRef region = party == null ? null : party.region();

        if (region == null || region.owners() == null)
        {
            return true;
        }

        BlockPos at = SchematicUtils.getSchematicContainerPositionFromWorldPosition(pos, region.schematic(),
                region.regionName(), region.placement(), region.subRegion(), region.container());
        Vec3i size = region.container().getSize();

        if (at == null || at.getX() < 0 || at.getY() < 0 || at.getZ() < 0 || at.getX() >= size.getX()
                || at.getY() >= size.getY() || at.getZ() >= size.getZ())
        {
            return true;
        }

        long index = ((long) at.getY() * size.getZ() + at.getZ()) * size.getX() + at.getX();
        return index >= region.owners().length || region.owners()[(int) index] == region.member();
    }

    private record ChunkBox(IntBoundingBox box, RegionRef region) {}

    /**
     * Опоры вне слоя одного чанка слоя: клетки ({@link BlockPos#asLong}), блоки схемы в них и клетки слоя, которым
     * они нужны ({@code owners}), по порядку находки.
     */
    private record SupportCells(long[] cells, BlockState[] wanted, long[] owners) {}
}
