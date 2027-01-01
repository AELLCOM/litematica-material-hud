package com.aell.layerlist.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Память сверок сущностей схемы: что клиент видел на месте сущности, когда она в последний раз была в радиусе, где
 * сервер присылает сущности ({@link EntityReach}). То же, что {@link VerifyCache} для блоков: дальше радиуса и в
 * незагруженном чанке сверять не с чем, и счёт берёт последнюю сверку вблизи.
 *
 * <p>С 06.12.2026 память пишется на диск (рядом с кэшем проверки блоков, свой файл на мир и измерение) и
 * переживает перезаход: без этого поставленные подушки и вагонетки после каждого входа в игру снова считались бы
 * недостающими, пока игрок не подойдёт к каждой.
 *
 * <p>Только клиентский поток.
 */
@Environment(EnvType.CLIENT)
public final class EntityMemory
{
    private static final int LIMIT = 16384;
    private static final long SAVE_INTERVAL_MS = 10_000L;
    /** «Стояло, а теперь нет» пишется, когда подтвердилось повторной сверкой не раньше чем через столько. */
    private static final long CONFIRM_MS = 1_000L;
    /** Неподтверждённое понижение старше этого забывается: следующая такая сверка снова первая. */
    private static final long CONFIRM_EXPIRE_MS = 15_000L;
    private static final SchematicEntities.Status[] STATUSES = SchematicEntities.Status.values();

    /** {@code twin} — {@link SchematicEntities.Wanted#twin()}: у двух сущностей в одной точке память своя. */
    private record Seen(EntityType<?> type, Vec3 pos, int twin) {}

    private static final Map<Seen, List<SchematicEntities.Status>> SEEN = new HashMap<>();
    /** Записи приблизительной сверки (без голограммы: только тип и место) — их точная сверка заменяет, а они её нет. */
    private static final Set<Seen> APPROX = new HashSet<>();
    /** Понижения, ждущие подтверждения: когда сверка впервые сказала хуже записанного. */
    private static final Map<Seen, Long> PENDING = new HashMap<>();
    private static @Nullable Object level;
    private static String worldKey = "";
    private static boolean dirty;
    private static long lastSave;

    private EntityMemory() {}

    /**
     * Последняя сверка вблизи или {@code null}, если её не было. Сверка с другим числом предметов (у рамки
     * отключили или вернули содержимое) к нынешней сущности не относится — её как не было.
     */
    public static @Nullable List<SchematicEntities.Status> get(Minecraft mc, SchematicEntities.Wanted wanted)
    {
        if (! ensure(mc))
        {
            return null;
        }

        List<SchematicEntities.Status> seen = SEEN.get(new Seen(wanted.type(), wanted.pos(), wanted.twin()));

        return seen != null && seen.size() == wanted.items().size() ? seen : null;
    }

    /**
     * Запомнить сверку. {@code exact} — сверено с голограммой (или на месте пусто); приблизительная сверка точную
     * запись не затирает. Понижение («стояло» → «нет» или «не то») пишется не сразу, а когда повторится не раньше
     * чем через секунду: сущности приходят с сервера на пару тиков позже чанка, и пролетевший мимо игрок иначе
     * записал бы «пусто» про то, что стоит.
     */
    public static void put(Minecraft mc, SchematicEntities.Wanted wanted, List<SchematicEntities.Status> statuses, boolean exact)
    {
        if (! ensure(mc))
        {
            return;
        }

        Seen key = new Seen(wanted.type(), wanted.pos(), wanted.twin());
        List<SchematicEntities.Status> old = SEEN.get(key);

        // Запись с другим числом предметов (у рамки отключили или вернули содержимое) — уже не про эту сущность
        if (! exact && old != null && old.size() == statuses.size() && ! APPROX.contains(key))
        {
            return;
        }

        List<SchematicEntities.Status> copy = List.copyOf(statuses);

        if (old != null && worse(copy, old))
        {
            // Монотонные часы: настенные в WSL и на ноутбуках прыгают на секунды при синхронизации
            long now = Util.getMillis();
            Long since = PENDING.get(key);

            if (since == null || now - since > CONFIRM_EXPIRE_MS)
            {
                PENDING.put(key, now);
                return;
            }

            if (now - since < CONFIRM_MS)
            {
                return;
            }
        }

        PENDING.remove(key);

        if (old == null && SEEN.size() >= LIMIT)
        {
            SEEN.clear();
            APPROX.clear();
            PENDING.clear();
        }

        boolean changed = ! copy.equals(SEEN.put(key, copy));
        changed |= exact ? APPROX.remove(key) : APPROX.add(key);

        if (changed)
        {
            dirty = true;
        }
    }

    /** Новая сверка хуже записанной: где было «на месте», стало «нет» или «не то». */
    private static boolean worse(List<SchematicEntities.Status> now, List<SchematicEntities.Status> before)
    {
        if (now.size() != before.size())
        {
            return false;
        }

        for (int i = 0; i < now.size(); ++i)
        {
            if (before.get(i) == SchematicEntities.Status.OK && now.get(i) != SchematicEntities.Status.OK)
            {
                return true;
            }
        }

        return false;
    }

    /** Раз в тик: записать накопленное, не чаще раза в {@link #SAVE_INTERVAL_MS}. */
    public static void tick()
    {
        save(false);
    }

    /** Вышли из мира: записать и забыть — следующий мир прочитает свой файл. */
    public static void close()
    {
        save(true);
        SEEN.clear();
        APPROX.clear();
        PENDING.clear();
        level = null;
        worldKey = "";
    }

    /** Мир или измерение сменились — записать прежнее, прочитать своё. {@code false} — мира нет. */
    private static boolean ensure(Minecraft mc)
    {
        if (mc.level == null)
        {
            return false;
        }

        if (mc.level == level)
        {
            return true;
        }

        save(true);
        SEEN.clear();
        APPROX.clear();
        PENDING.clear();
        level = mc.level;
        worldKey = VerifyCache.worldKey(mc);
        dirty = false;
        lastSave = Util.getMillis();
        load();

        return true;
    }

    private static Path file()
    {
        return VerifyCache.cacheFile(worldKey + "-entities");
    }

    private static void save(boolean force)
    {
        if (! dirty || worldKey.isEmpty())
        {
            return;
        }

        long now = Util.getMillis();

        if (! force && now - lastSave < SAVE_INTERVAL_MS)
        {
            return;
        }

        lastSave = now;
        dirty = false;

        try
        {
            ListTag list = new ListTag();

            for (Map.Entry<Seen, List<SchematicEntities.Status>> entry : SEEN.entrySet())
            {
                CompoundTag tag = new CompoundTag();
                byte[] statuses = new byte[entry.getValue().size()];

                for (int i = 0; i < statuses.length; ++i)
                {
                    statuses[i] = (byte) entry.getValue().get(i).ordinal();
                }

                tag.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(entry.getKey().type()).toString());
                tag.putDouble("x", entry.getKey().pos().x);
                tag.putDouble("y", entry.getKey().pos().y);
                tag.putDouble("z", entry.getKey().pos().z);
                tag.putByteArray("statuses", statuses);

                if (entry.getKey().twin() > 0)
                {
                    tag.putInt("twin", entry.getKey().twin());
                }

                if (APPROX.contains(entry.getKey()))
                {
                    tag.putBoolean("approx", true);
                }

                list.add(tag);
            }

            CompoundTag root = new CompoundTag();
            root.put("entities", list);
            Path file = file();
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(root, file);
        }
        catch (Exception e) {}
    }

    private static void load()
    {
        try
        {
            Path file = file();

            if (! Files.exists(file))
            {
                return;
            }

            CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());

            for (Tag tag : root.getListOrEmpty("entities"))
            {
                if (! (tag instanceof CompoundTag entry) || SEEN.size() >= LIMIT)
                {
                    continue;
                }

                Identifier id = Identifier.tryParse(entry.getStringOr("type", ""));
                EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
                byte[] raw = entry.getByteArray("statuses").orElse(new byte[0]);

                if (type == null || raw.length == 0)
                {
                    continue;
                }

                List<SchematicEntities.Status> statuses = new ArrayList<>(raw.length);

                for (byte ordinal : raw)
                {
                    statuses.add(STATUSES[Math.floorMod(ordinal, STATUSES.length)]);
                }

                Seen key = new Seen(type, new Vec3(entry.getDoubleOr("x", 0.0D), entry.getDoubleOr("y", 0.0D),
                        entry.getDoubleOr("z", 0.0D)), entry.getIntOr("twin", 0));
                SEEN.put(key, List.copyOf(statuses));

                if (entry.getBooleanOr("approx", false))
                {
                    APPROX.add(key);
                }
            }
        }
        catch (Exception e)
        {
            SEEN.clear();
            APPROX.clear();
        }
    }
}
