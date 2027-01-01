package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostMeshes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.ChunkMeshDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.world.ChunkSchematicState;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Сборка колонки в фоновом потоке ({@link GhostMeshes}): чего там делать нельзя — откладывается на поток рендера. */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRendererSchematicVbo.class, remap = false)
public abstract class MixinChunkRendererSchematicWorker
{
    @Inject(method = "addBlockEntity", at = @At("HEAD"), cancellable = true)
    private void layerlist$entityLater(BlockState state, BlockPos pos, ChunkMeshDataSchematic meshes, CallbackInfo ci)
    {
        if (GhostMeshes.onWorker())
        {
            GhostMeshes.laterEntity(pos);
            ci.cancel();
        }
    }

    /** Отметку «чанк нарисован» в мире схем ставит поток рендера. */
    @WrapOperation(method = "rebuildChunk", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/render/IWorldSchematicRenderer;getChunkSchematicState(II)Lfi/dy/masa/litematica/world/ChunkSchematicState;"))
    private ChunkSchematicState layerlist$stateLater(IWorldSchematicRenderer renderer, int chunkX, int chunkZ,
            Operation<ChunkSchematicState> original)
    {
        return GhostMeshes.onWorker() ? ChunkSchematicState.NEW : original.call(renderer, chunkX, chunkZ);
    }
}
