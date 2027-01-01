package com.aell.layerlist.mixin.ghost;

import fi.dy.masa.litematica.world.SchematicEntityLookup;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Сущности чанка схемы — по списку этого чанка. Litematica каждый кадр и для каждого чанка перебирает все сущности всех
 * схем и каждую ищет в списке чанка: стена из тысячи рамок — это миллионы сравнений за кадр.
 */
@Environment(EnvType.CLIENT)
@Mixin(value = SchematicEntityLookup.class, remap = false)
public abstract class MixinSchematicEntityLookup<T extends EntityAccess>
{
    @Shadow
    @Final
    private ConcurrentHashMap<Integer, T> entityMap;

    @Shadow
    @Final
    private ConcurrentHashMap<UUID, Integer> uuidMap;

    @Shadow
    @Final
    private ConcurrentHashMap<Long, CopyOnWriteArrayList<UUID>> chunkMap;

    @Inject(method = "getAllByChunk", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$byChunkList(ChunkPos pos, CallbackInfoReturnable<Iterable<T>> cir)
    {
        List<UUID> ids = this.chunkMap.get(pos.toLong());

        if (ids == null || ids.isEmpty())
        {
            cir.setReturnValue(Collections.emptyList());
            return;
        }

        List<T> found = new ArrayList<>(ids.size());

        for (UUID id : ids)
        {
            Integer key = this.uuidMap.get(id);
            T entity = key == null ? null : this.entityMap.get(key);

            if (entity == null)
            {
                // Карты разошлись — пусть ищет сама Litematica
                return;
            }

            found.add(entity);
        }

        cir.setReturnValue(Collections.unmodifiableList(found));
    }
}
