package com.aell.layerlist.dev;

import com.aell.layerlist.easyplace.NoAirPlace;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Счёт кликов «в воздух» для стендов {@code noair} и {@code build}: исходящие пакеты клика по блоку
 * перехватываются на сетевом канале клиента (на встроенном сервере они идут объектами).
 *
 * <p>Клик «в воздух» — пакет, у которого кликнутая клетка ПЕРЕД кликом была пустой (воздух, вода). Смотреть в мир
 * в момент пакета нельзя: клиент к этому времени уже предсказал блок в клетке. Поэтому стенд перед каждым шагом
 * снимает, что стояло вокруг рабочей клетки ({@link #snapshot}), а пакеты, ушедшие после этого шага, судит по
 * снимку на следующем ({@link #drain}).
 */
@Environment(EnvType.CLIENT)
final class AirClicks extends ChannelOutboundHandlerAdapter
{
    private static final String NAME = "dev_airclicks";

    private final ConcurrentLinkedQueue<BlockHitResult> seen = new ConcurrentLinkedQueue<>();
    private Map<BlockPos, Boolean> before = new HashMap<>();
    private Channel channel;

    /** Кликов по блокам с последнего {@link #reset}. */
    int clicks;
    /** Из них по клетке, которая перед кликом была пустой. */
    int air;
    /** Из них по клетке вне снимка: судили по миру на момент разбора (клик «в воздух» там мог потеряться). */
    int outside;

    void install(Minecraft mc)
    {
        try
        {
            Connection connection = mc.getConnection().getConnection();

            for (Field field : Connection.class.getDeclaredFields())
            {
                if (field.getType() == Channel.class)
                {
                    field.setAccessible(true);
                    this.channel = (Channel) field.get(connection);
                }
            }

            if (this.channel.pipeline().get(NAME) != null)
            {
                this.channel.pipeline().remove(NAME);
            }

            this.channel.pipeline().addBefore("packet_handler", NAME, this);
            CovOut.log("[airclicks] перехват пакетов клика поставлен");
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            CovOut.log("[airclicks] перехват пакетов не поставить: " + e);
        }
    }

    void remove()
    {
        try
        {
            if (this.channel != null && this.channel.pipeline().get(NAME) != null)
            {
                this.channel.pipeline().remove(NAME);
            }
        }
        catch (RuntimeException ignored)
        {
        }
    }

    void reset()
    {
        this.clicks = 0;
        this.air = 0;
        this.outside = 0;
        this.before = new HashMap<>();
        this.seen.clear();
    }

    /** Что стоит в клетке и вокруг неё (на {@code radius} клеток) сейчас, перед кликом. */
    void snapshot(Level level, BlockPos cell, int radius)
    {
        this.before = new HashMap<>();

        for (BlockPos pos : BlockPos.betweenClosed(cell.offset(-radius, -radius, -radius), cell.offset(radius, radius, radius)))
        {
            this.before.put(pos.immutable(), NoAirPlace.clickable(level, pos));
        }
    }

    /**
     * Пакеты, ушедшие с прошлого шага. {@code log} — строка на каждый пакет либо {@code null}.
     *
     * <p>Между шагами стенда может уйти два клика: первый ставит блок, второй бьёт уже по нему (вторая свеча,
     * доводка люка, вторая половина плиты). Снимок старше обоих, и второй клик выглядел бы кликом в воздух —
     * поэтому клетки, куда мог лечь блок от более раннего пакета той же пачки, считаются занятыми.
     */
    void drain(Level level, @Nullable Consumer<String> log)
    {
        BlockHitResult hit;
        Set<BlockPos> filled = new HashSet<>();

        while ((hit = this.seen.poll()) != null)
        {
            BlockPos at = hit.getBlockPos();
            Boolean was = this.before.get(at);
            boolean real = (was != null ? was : NoAirPlace.clickable(level, at)) || filled.contains(at);
            ++this.clicks;
            filled.add(at);
            filled.add(at.relative(hit.getDirection()));

            if (! real)
            {
                ++this.air;
            }

            if (was == null)
            {
                ++this.outside;
            }

            if (log != null)
            {
                log.accept("клик по " + at.toShortString() + " грань " + hit.getDirection()
                        + (real ? " — настоящий блок" : " — ПУСТАЯ клетка") + (was == null ? " (вне снимка)" : ""));
            }
        }
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception
    {
        if (msg instanceof ServerboundUseItemOnPacket packet)
        {
            this.seen.add(packet.getHitResult());
        }

        super.write(ctx, msg, promise);
    }
}
