package com.aell.layerlist.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Environment(EnvType.CLIENT)
public class StorageIndex
{
    private static final Logger LOGGER = LoggerFactory.getLogger("layerlist");
    // Без отступов: файл индекса — тысячи сундуков, и красивый формат удваивает его и время записи
    private static final Gson GSON = new GsonBuilder().create();
    private static final long FLUSH_TIMEOUT_MS = 5000L;
    private static final Type DATA_TYPE = new TypeToken<Map<String, Rec>>(){}.getType();
    /** Глубина вложенности хранилищ в предметах: шалкер → мешочек → мешочек… */
    private static final int NESTED_DEPTH = 4;

    private static final StorageIndex INSTANCE = new StorageIndex();

    private final Map<String, Rec> records = new LinkedHashMap<>();

    /*
     * Запись файла — в своём потоке. Индекс копится годами (у игрока на серверах — 3,7 тыс. сундуков,
     * 1,3 МБ), и запись целиком в игровом потоке при каждом открытии и закрытии сундука давала фриз.
     * Игровой поток только снимает копию записей (Rec после вставки не меняются — update кладёт новый);
     * подряд идущие сохранения склеиваются в одно, пишется последняя копия.
     */
    private final java.util.concurrent.ExecutorService writer = java.util.concurrent.Executors.newSingleThreadExecutor(r ->
    {
        Thread thread = new Thread(r, "layerlist-storage-save");
        thread.setDaemon(true);
        return thread;
    });
    private final java.util.concurrent.atomic.AtomicReference<Map<String, Rec>> pending =
            new java.util.concurrent.atomic.AtomicReference<>();
    private boolean dirty;
    /** Кандидаты прошлой проверки {@link #dropVanished}: ключ записи → куда переехать, {@code null} — убрать. */
    private final Map<String, BlockPos> suspects = new HashMap<>();
    /**
     * Мир клиента и записи, чьи хранилища в нём стоят на своих местах. За прокси-сервером (хаб, выживание, ресурсный мир)
     * адрес и измерение у разных миров одни: пустая клетка на тех же координатах в чужом мире — не сломанный сундук.
     */
    private java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> seenIn = new java.lang.ref.WeakReference<>(null);
    private final Map<String, BlockPos> seen = new HashMap<>();
    /** Ключи, впервые записанные уже в этом мире: о том, что он — тот самый, они не говорят. */
    private final Set<String> born = new HashSet<>();
    /** Папки миров одиночной игры, для которых записи по названию мира в этом запуске уже подхвачены. */
    private static final Set<String> adopted = new HashSet<>();
    /** Растёт при каждой перемене записей: списки, которые вычитают склад, по нему узнают, что пора пересобраться. */
    private long revision;

    public static StorageIndex getInstance()
    {
        return INSTANCE;
    }

    public long revision()
    {
        return this.revision;
    }

    /** Записи те же, но сменились правила счёта (выбранные сундуки, эндер-сундук): склад пора пересчитать. */
    public void touch()
    {
        ++this.revision;
    }


    public static class Rec
    {
        public String scope;
        public int x;
        public int y;
        public int z;
        public Map<String, Integer> counts;
        /**
         * Те же предметы, у которых есть данные (узор флага, черепки, профиль головы, уровень света), — по ключу
         * {@code DataItems.dataId}; они входят и в {@link #counts} по id. {@code null} — запись сделана до 1.0.32
         * и состава не знает: предметы с данными в ней не найти, пока хранилище не откроют заново.
         */
        public @org.jetbrains.annotations.Nullable Map<String, Integer> data;
        public long updatedAt;

        public BlockPos pos()
        {
            return new BlockPos(this.x, this.y, this.z);
        }
    }

    private static Path filePath()
    {
        return FabricLoader.getInstance().getConfigDir().resolve("layerlist_storage.json");
    }

    public void load()
    {
        Path path = filePath();

        if (! Files.exists(path))
        {
            return;
        }

        try (BufferedReader reader = Files.newBufferedReader(path))
        {
            Map<String, Rec> loaded = GSON.fromJson(reader, DATA_TYPE);
            this.records.clear();

            if (loaded != null)
            {
                for (Map.Entry<String, Rec> entry : loaded.entrySet())
                {
                    Rec rec = entry.getValue();

                    if (rec != null && rec.scope != null && rec.counts != null)
                    {
                        this.records.put(entry.getKey(), rec);
                    }
                }
            }

            ++this.revision;
        }
        catch (Exception e)
        {
            LOGGER.warn("Could not load storage index {}", path, e);
        }
    }

    /** Сохранить, если с прошлого раза что-то изменилось; файл пишется в фоне. */
    public void save()
    {
        if (! this.dirty)
        {
            return;
        }

        this.dirty = false;

        if (this.pending.getAndSet(new LinkedHashMap<>(this.records)) == null)
        {
            this.writer.execute(this::drain);
        }
    }

    /** Дождаться записи — при выходе из игры, чтобы последнее открытие не потерялось. */
    public void flush()
    {
        this.save();

        try
        {
            this.writer.submit(() -> {}).get(FLUSH_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        catch (Exception e)
        {
            LOGGER.warn("Storage index was not written in time", e);
        }
    }

    private void drain()
    {
        Map<String, Rec> snapshot;

        while ((snapshot = this.pending.getAndSet(null)) != null)
        {
            write(snapshot);
        }
    }

    private static void write(Map<String, Rec> snapshot)
    {
        Path path = filePath();
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");

        try
        {
            Files.createDirectories(path.getParent());

            try (BufferedWriter writer = Files.newBufferedWriter(tmp))
            {
                GSON.toJson(snapshot, DATA_TYPE, writer);
            }

            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        }
        catch (Exception e)
        {
            LOGGER.warn("Could not save storage index {}", path, e);

            try { Files.deleteIfExists(tmp); } catch (Exception ignored) {}
        }
    }

    public boolean update(String scope, BlockPos pos, AbstractContainerMenu menu, int storageSlots)
    {
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> data = new LinkedHashMap<>();

        for (int slot = 0; slot < storageSlots && slot < menu.slots.size(); ++slot)
        {
            ItemStack stack = menu.getSlot(slot).getItem();

            if (! stack.isEmpty())
            {
                note(counts, data, stack);
                // Шалкер или мешочек в контейнере — его содержимое тоже в счёт: маркер встаёт над самим
                // контейнером, а не только над слотом шалкера, когда контейнер уже открыт
                forEachInside(stack, inner -> note(counts, data, inner));
            }
        }

        String key = scope + "|" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
        Rec previous = this.records.get(key);

        if (previous == null)
        {
            this.enterLevel(Minecraft.getInstance().level);
            this.born.add(key);
        }

        // Запись без состава (до 1.0.32) переписывается и при том же счёте по id — иначе она так и не узнает узоров
        if (previous != null && previous.counts.equals(counts) && data.equals(previous.data))
        {
            return false;
        }

        Rec rec = new Rec();
        rec.scope = scope;
        rec.x = pos.getX();
        rec.y = pos.getY();
        rec.z = pos.getZ();
        rec.counts = counts;
        rec.data = data;
        rec.updatedAt = System.currentTimeMillis();
        this.records.put(key, rec);
        this.dirty = true;
        ++this.revision;
        return true;
    }

    /** Другой мир клиента (вход, измерение, переход за прокси) — всё, что видели в прежнем, больше не доказательство. */
    private void enterLevel(net.minecraft.client.multiplayer.@org.jetbrains.annotations.Nullable ClientLevel level)
    {
        if (this.seenIn.get() != level)
        {
            this.seenIn = new java.lang.ref.WeakReference<>(level);
            this.seen.clear();
            this.born.clear();
            this.suspects.clear();
        }
    }

    /**
     * Хранилище открыли: в этом мире клиента оно стоит на своём месте. Сломают его раньше следующей сверки — запись уйдёт
     * сразу, а не останется навсегда. Свидетелем для соседних записей только что записанное не становится ({@link #born}).
     */
    public void sawHere(net.minecraft.client.multiplayer.ClientLevel level, String scope, BlockPos pos)
    {
        this.enterLevel(level);
        this.seen.put(scope + "|" + pos.getX() + "," + pos.getY() + "," + pos.getZ(), pos.immutable());
    }

    /**
     * Мир точно тот, где записано это хранилище: само оно в нём уже попадалось либо рядом на своём месте стоит другое,
     * записанное раньше. Иначе запись остаётся — лучше лишняя строка, чем потерянный склад.
     */
    private boolean homeWorld(String key, BlockPos pos, double maxDistanceSq)
    {
        if (this.seen.containsKey(key))
        {
            return true;
        }

        for (Map.Entry<String, BlockPos> other : this.seen.entrySet())
        {
            if (! this.born.contains(other.getKey()) && other.getValue().distSqr(pos) <= maxDistanceSq)
            {
                return true;
            }
        }

        return false;
    }

    public boolean has(String scope, BlockPos pos)
    {
        return this.records.containsKey(scope + "|" + pos.getX() + "," + pos.getY() + "," + pos.getZ());
    }

    /**
     * Запись хранилища: своя или, если своей нет или она старее, из памяти Chest Tracker
     * ({@link com.aell.layerlist.compat.ChestTracker}).
     */
    public Rec get(String scope, BlockPos pos)
    {
        String key = scope + "|" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
        return newer(this.records.get(key), com.aell.layerlist.compat.ChestTracker.get(key));
    }

    private static @org.jetbrains.annotations.Nullable Rec newer(@org.jetbrains.annotations.Nullable Rec own,
            @org.jetbrains.annotations.Nullable Rec foreign)
    {
        return foreign == null || (own != null && own.updatedAt >= foreign.updatedAt) ? own : foreign;
    }

    /** Ключ записи в индексе: {@code область|x,y,z}. */
    public static String key(Rec rec)
    {
        return rec.scope + "|" + rec.x + "," + rec.y + "," + rec.z;
    }

    /**
     * Запись по готовому списку предметов (для чужих источников — Chest Tracker): счёт по id и по данным, с содержимым
     * шалкеров и мешочков, как при открытии хранилища ({@link #update}). В индекс не кладётся.
     */
    public static Rec recordOf(String scope, BlockPos pos, Iterable<ItemStack> items, long updatedAt)
    {
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> data = new LinkedHashMap<>();

        for (ItemStack stack : items)
        {
            if (stack != null && ! stack.isEmpty())
            {
                note(counts, data, stack);
                forEachInside(stack, inner -> note(counts, data, inner));
            }
        }

        Rec rec = new Rec();
        rec.scope = scope;
        rec.x = pos.getX();
        rec.y = pos.getY();
        rec.z = pos.getZ();
        rec.counts = counts;
        rec.data = data;
        rec.updatedAt = updatedAt;
        return rec;
    }

    public boolean removeNonCanonical(String scope, BlockPos canonical, List<BlockPos> physical)
    {
        boolean changed = false;

        for (BlockPos part : physical)
        {
            if (! part.equals(canonical))
            {
                changed |= this.records.remove(
                        scope + "|" + part.getX() + "," + part.getY() + "," + part.getZ()) != null;
            }
        }

        this.dirty |= changed;
        this.revision += changed ? 1 : 0;
        return changed;
    }

    /**
     * Записи рядом с игроком приводятся к миру: хранилище сломали или заменили другим блоком — запись убирается, иначе
     * унесённое считалось бы вечно; к сундуку приставили вторую половину, и канонической стала она — запись переезжает
     * туда вместе с отметкой выбора. Действие — только со второй проверки подряд: блок, который клиент сломал или
     * поставил раньше ответа сервера, может ещё вернуться.
     */
    public void dropVanished(Minecraft mc, double maxDistanceSq)
    {
        if (mc.level == null || mc.player == null)
        {
            return;
        }

        this.enterLevel(mc.level);
        String scope = scope(mc);
        Vec3 eye = mc.player.position();
        Map<String, BlockPos> before = new HashMap<>(this.suspects);
        Map<String, BlockPos> confirmed = new LinkedHashMap<>();
        this.suspects.clear();

        for (Rec rec : this.records.values())
        {
            if (! scope.equals(rec.scope))
            {
                continue;
            }

            BlockPos pos = rec.pos();

            // Открытый сейчас сундук пишет ContainerObserver по прежней клетке — после переезда счёт удвоился бы
            if (eye.distanceToSqr(Vec3.atCenterOf(pos)) > maxDistanceSq || ! mc.level.isLoaded(pos)
                    || ContainerObserver.isOpen(scope, pos))
            {
                continue;
            }

            BlockPos target = isRecordable(mc, pos) ? canonicalPos(mc, pos) : null;
            String key = key(rec);

            if (target != null)
            {
                this.seen.put(key, pos);
            }

            if (pos.equals(target) || (target == null && ! this.homeWorld(key, pos, maxDistanceSq)))
            {
                continue;
            }

            (before.containsKey(key) && Objects.equals(before.get(key), target) ? confirmed : this.suspects).put(key, target);
        }

        if (confirmed.isEmpty())
        {
            return;
        }

        for (Map.Entry<String, BlockPos> entry : confirmed.entrySet())
        {
            Rec rec = this.records.remove(entry.getKey());
            BlockPos to = entry.getValue();

            if (to != null)
            {
                String key = scope + "|" + to.getX() + "," + to.getY() + "," + to.getZ();
                this.records.put(key, moved(rec, this.records.get(key), to));
                ChosenStorages.getInstance().canonicalize(scope, to, List.of(rec.pos(), to));
            }
        }

        this.dirty = true;
        ++this.revision;
        this.save();
        StorageSearch.getInstance().requestRefresh();
    }

    /** Запись на новой клетке; там уже своя (половины открывали порознь) — содержимое складывается. */
    private static Rec moved(Rec from, @org.jetbrains.annotations.Nullable Rec there, BlockPos to)
    {
        // Записи после вставки не меняются (их копию пишет поток сохранения) — только новая
        Rec rec = new Rec();
        rec.scope = from.scope;
        rec.x = to.getX();
        rec.y = to.getY();
        rec.z = to.getZ();
        rec.counts = new LinkedHashMap<>(from.counts);
        rec.data = from.data;
        rec.updatedAt = from.updatedAt;

        if (there != null)
        {
            there.counts.forEach((id, count) -> rec.counts.merge(id, count, Integer::sum));
            // Состав неизвестен хотя бы у одной половины — неизвестен и у общей записи
            rec.data = from.data == null || there.data == null ? null : new LinkedHashMap<>(from.data);

            if (rec.data != null)
            {
                there.data.forEach((id, count) -> rec.data.merge(id, count, Integer::sum));
            }

            rec.updatedAt = Math.max(from.updatedAt, there.updatedAt);
        }

        return rec;
    }

    public static int expectedContainerSize(Minecraft mc, BlockPos pos)
    {
        if (mc.level == null)
        {
            return 0;
        }

        BlockState state = mc.level.getBlockState(pos);
        Block block = state.getBlock();

        if (block instanceof ChestBlock)
        {
            return state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    ? 54 : 27;
        }

        if (block instanceof BarrelBlock || block instanceof ShulkerBoxBlock)
        {
            return 27;
        }

        // Полка — Container, но окна у неё нет: открыть и узнать содержимое нельзя
        if (block instanceof CrafterBlock || block instanceof ChiseledBookShelfBlock || block instanceof ShelfBlock
                || block instanceof JukeboxBlock || block instanceof DecoratedPotBlock
                || block instanceof CampfireBlock || block instanceof LecternBlock)
        {
            return 0;
        }

        return mc.level.getBlockEntity(pos) instanceof Container container
                ? container.getContainerSize() : 0;
    }

    public static boolean isRecordable(Minecraft mc, BlockPos pos)
    {
        return expectedContainerSize(mc, pos) > 0;
    }

    /**
     * Все известные хранилища области: свои записи и память Chest Tracker, если он стоит и в счёте (заявка #2); одно и
     * то же хранилище в обоих — более свежая запись.
     */
    public List<Rec> recordsInScope(String scope)
    {
        ArrayList<Rec> result = new ArrayList<>();
        List<Rec> foreign = com.aell.layerlist.compat.ChestTracker.records(scope);

        for (Rec rec : this.records.values())
        {
            if (scope.equals(rec.scope))
            {
                result.add(foreign.isEmpty() ? rec : newer(rec, com.aell.layerlist.compat.ChestTracker.get(key(rec))));
            }
        }

        for (Rec rec : foreign)
        {
            if (! this.records.containsKey(key(rec)))
            {
                result.add(rec);
            }
        }

        return result;
    }

    public static String itemId(ItemStack stack)
    {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static void note(Map<String, Integer> counts, Map<String, Integer> data, ItemStack stack)
    {
        counts.merge(itemId(stack), stack.getCount(), Integer::sum);
        String dataId = com.aell.layerlist.core.DataItems.dataId(stack);

        if (dataId != null)
        {
            data.merge(dataId, stack.getCount(), Integer::sum);
        }
    }

    /**
     * Сколько таких предметов в записи хранилища. Предмет с данными (узорный флаг, расписной горшок, голова игрока,
     * свет своего уровня) — только с теми же данными; «обычный» предмет того же вида — без тех, что с данными: обычный
     * флаг не закрывает узорный и наоборот (жалоба 19.11.2026: «С учётом склада» прятал все недостающие флаги). Запись
     * без состава ({@link Rec#data} пуст): с данными — 0, обычные — весь счёт по id, как раньше.
     */
    public static long stored(@org.jetbrains.annotations.Nullable Rec rec, ItemStack stack)
    {
        return stack.isEmpty() ? 0L : stored(rec, itemId(stack), com.aell.layerlist.core.DataItems.dataId(stack),
                com.aell.layerlist.core.DataItems.canCarry(stack));
    }

    /**
     * То же по готовым ключам предмета — когда записей тысячи, а предмет один: {@code id} — {@link #itemId},
     * {@code dataId} — {@code DataItems.dataId} (нет данных — {@code null}), {@code carry} — у вида бывают данные.
     */
    public static long stored(@org.jetbrains.annotations.Nullable Rec rec, String id, @org.jetbrains.annotations.Nullable String dataId,
            boolean carry)
    {
        if (rec == null || rec.counts == null)
        {
            return 0L;
        }

        if (dataId != null)
        {
            return rec.data == null ? 0L : Math.max(0, rec.data.getOrDefault(dataId, 0));
        }

        long all = Math.max(0, rec.counts.getOrDefault(id, 0));

        if (all == 0L || rec.data == null || rec.data.isEmpty() || ! carry)
        {
            return all;
        }

        String prefix = id + "#";

        for (Map.Entry<String, Integer> entry : rec.data.entrySet())
        {
            // Обычная ваза в записях до 1.0.48 значилась предметом с данными — она и есть «обычная», не вычитаем
            if (entry.getKey() != null && entry.getValue() != null && entry.getKey().startsWith(prefix)
                    && ! entry.getKey().equals(com.aell.layerlist.core.DataItems.LEGACY_PLAIN_POT))
            {
                all -= entry.getValue();
            }
        }

        return Math.max(0L, all);
    }

    /**
     * Всё, что лежит внутри предмета-хранилища: шалкер (и любой предмет с содержимым контейнера) или мешочек,
     * вложенные тоже — мешочек в шалкере, мешочек в мешочке, не глубже {@link #NESTED_DEPTH}. Сам предмет не
     * передаётся, только содержимое.
     */
    public static void forEachInside(ItemStack stack, java.util.function.Consumer<ItemStack> action)
    {
        forEachInside(stack, action, 0);
    }

    private static void forEachInside(ItemStack stack, java.util.function.Consumer<ItemStack> action, int depth)
    {
        if (depth >= NESTED_DEPTH)
        {
            return;
        }

        net.minecraft.core.NonNullList<ItemStack> contents;

        try
        {
            if (fi.dy.masa.malilib.util.InventoryUtils.shulkerBoxHasItems(stack))
            {
                contents = fi.dy.masa.malilib.util.InventoryUtils.getStoredItems(stack);
            }
            else if (stack.getItem() instanceof net.minecraft.world.item.BundleItem
                    && fi.dy.masa.malilib.util.InventoryUtils.bundleHasItems(stack))
            {
                contents = fi.dy.masa.malilib.util.InventoryUtils.getBundleItems(stack);
            }
            else
            {
                return;
            }
        }
        catch (RuntimeException | LinkageError e)
        {
            return;
        }

        for (ItemStack inner : contents)
        {
            if (! inner.isEmpty())
            {
                action.accept(inner);
                forEachInside(inner, action, depth + 1);
            }
        }
    }

    public static String scope(Minecraft mc)
    {
        if (mc.level == null)
        {
            return "";
        }

        return server(mc) + "|" + mc.level.dimension().identifier();
    }

    private static String server(Minecraft mc)
    {
        if (mc.getCurrentServer() != null)
        {
            return mc.getCurrentServer().ip;
        }

        MinecraftServer own = mc.getSingleplayerServer();

        if (own == null)
        {
            return "local";
        }

        // Названия миров повторяются (два «Новый мир»), а папка у каждого своя
        String folder = own.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString();

        if (adopted.add(folder))
        {
            String from = "sp:" + own.getWorldData().getLevelName() + "|";
            INSTANCE.adopt(from, "spw:" + folder + "|");
            ChosenStorages.getInstance().adopt(from, "spw:" + folder + "|");
        }

        return "spw:" + folder;
    }

    /**
     * Область прежнего вида (мир одиночной игры — по названию) для того, что уже записано по ней и к складу не
     * относится: группы размещений ({@code PlacementGroups}).
     */
    public static String nameScope(Minecraft mc)
    {
        if (mc.level == null)
        {
            return "";
        }

        String server = mc.getCurrentServer() == null && mc.getSingleplayerServer() != null
                ? "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName() : server(mc);
        return server + "|" + mc.level.dimension().identifier();
    }

    /** Область принадлежит миру с приставкой {@code prefix}: после неё только измерение или эндер-сундук. */
    static boolean inWorld(String scope, String prefix)
    {
        return scope.startsWith(prefix) && scope.indexOf('|', prefix.length()) < 0;
    }

    /**
     * Записи, сделанные до ключа по папке мира, переезжают к первому миру с этим названием, в который зашли, — один раз:
     * после переезда по названию ничего не остаётся.
     */
    private void adopt(String from, String to)
    {
        List<Rec> old = new ArrayList<>();

        for (Rec rec : this.records.values())
        {
            if (inWorld(rec.scope, from))
            {
                old.add(rec);
            }
        }

        if (old.isEmpty())
        {
            return;
        }

        for (Rec rec : old)
        {
            this.records.remove(key(rec));
            Rec copy = new Rec();
            copy.scope = to + rec.scope.substring(from.length());
            copy.x = rec.x;
            copy.y = rec.y;
            copy.z = rec.z;
            copy.counts = rec.counts;
            copy.data = rec.data;
            copy.updatedAt = rec.updatedAt;
            Rec there = this.records.get(key(copy));

            if (there == null || there.updatedAt < copy.updatedAt)
            {
                this.records.put(key(copy), copy);
            }
        }

        LOGGER.info("[layerlist] склад: записей перенесено на ключ по папке мира — {}", old.size());
        this.dirty = true;
        ++this.revision;
        this.save();
    }

    /**
     * Позиция записи эндер-сундука: у него одно содержимое на игрока, где бы ни стоял блок, поэтому запись одна на
     * {@link #enderScope область} и лежит в нуле.
     */
    public static final BlockPos ENDER_POS = BlockPos.ZERO;

    /**
     * Область эндер-сундука: сервер и игрок, без измерения — содержимое общее для всех измерений и всех эндер-сундуков
     * мира, но своё у каждого аккаунта. С областями сундуков ({@link #scope}) не пересекается: там после сервера идёт
     * измерение, здесь {@code ender:}.
     */
    public static String enderScope(Minecraft mc)
    {
        if (mc.level == null || mc.player == null)
        {
            return "";
        }

        return server(mc) + "|ender:" + mc.player.getUUID();
    }

    public static boolean isEnderChest(Minecraft mc, BlockPos pos)
    {
        return mc.level != null && mc.level.getBlockState(pos).getBlock() instanceof EnderChestBlock;
    }

    public static boolean isStorage(Minecraft mc, BlockPos pos)
    {
        if (mc.level == null)
        {
            return false;
        }

        Block block = mc.level.getBlockState(pos).getBlock();
        return block instanceof ChestBlock || block instanceof BarrelBlock
                || block instanceof ShulkerBoxBlock
                || mc.level.getBlockEntity(pos) instanceof Container;
    }

    public static BlockPos canonicalPos(Minecraft mc, BlockPos pos)
    {
        if (mc.level == null)
        {
            return pos.immutable();
        }

        BlockState state = mc.level.getBlockState(pos);

        if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
        {
            BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
            return compare(pos, other) <= 0 ? pos.immutable() : other.immutable();
        }

        return pos.immutable();
    }

    public static List<BlockPos> physicalBlocks(Minecraft mc, BlockPos canonical)
    {
        ArrayList<BlockPos> positions = new ArrayList<>();
        positions.add(canonical);

        if (mc.level != null)
        {
            BlockState state = mc.level.getBlockState(canonical);

            if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                    && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            {
                positions.add(ChestBlock.getConnectedBlockPos(canonical, state));
            }
        }

        return positions;
    }

    private static int compare(BlockPos first, BlockPos second)
    {
        int x = Integer.compare(first.getX(), second.getX());
        if (x != 0) { return x; }
        int y = Integer.compare(first.getY(), second.getY());
        return y != 0 ? y : Integer.compare(first.getZ(), second.getZ());
    }
}
