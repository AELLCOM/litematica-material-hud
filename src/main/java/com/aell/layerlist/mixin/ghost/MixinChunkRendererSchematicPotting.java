package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.easyplace.Potting;
import com.aell.layerlist.ghost.PotPlantRender;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.block.BlockModelRendererSchematic;
import fi.dy.masa.litematica.render.schematic.cache.ChunkCacheSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.render.schematic.block.IBlockOutputSchematic;
import fi.dy.masa.litematica.util.OverlayType;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Горшок с цветком строится в два приёма: пустой горшок, потом цветок кликом. Между ними
 * Litematica видит в клетке «не тот блок» — прячет голограмму (клетка занята) и красит горшок
 * красным оверлеем, хотя ломать его не нужно. Здесь такая клетка рисуется как недостроенная:
 * голограмма растения в стоящем горшке ({@link PotPlantRender}) и оверлей «не хватает». Только пустой
 * горшок: горшок с другим цветком — по-прежнему «не тот блок».
 */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRendererSchematicVbo.class, remap = false)
public abstract class MixinChunkRendererSchematicPotting
{
    @Shadow
    protected ChunkCacheSchematic clientWorldView;

    @Shadow
    protected ChunkCacheSchematic schematicWorldView;

    // Первое isAir в методе — у состояния мира: «клетка пуста, голограмму рисовать». Для пустого
    // горшка под цветок отвечаем «пуста», и Litematica рисует голограмму, а не прячет её.
    @ModifyExpressionValue(method = "renderBlocksAndOverlay",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;isAir()Z",
                    ordinal = 0),
            require = 0, allow = 1)
    private boolean layerlist$potAwaitsPlant(boolean clientAir,
            @Local(ordinal = 0) BlockState schematic, @Local(ordinal = 1) BlockState client)
    {
        return clientAir || Potting.needsPlant(schematic, client);
    }

    // Рисуется модель «горшок с растением» из схемы, но без граней горшка и земли
    // (PotPlantRender): растение в ней уже стоит в горшке и нужного размера
    @WrapOperation(method = "renderBlocksAndOverlay",
            at = @At(value = "INVOKE",
                    target = "Lfi/dy/masa/litematica/render/IWorldSchematicRenderer;renderBlock(Lfi/dy/masa/litematica/render/schematic/block/BlockModelRendererSchematic;Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/Vec3;Lfi/dy/masa/litematica/render/schematic/block/IBlockOutputSchematic;)Z"),
            require = 0, allow = 1)
    private boolean layerlist$plantWithoutPot(IWorldSchematicRenderer renderer, BlockModelRendererSchematic modelRenderer,
            BlockAndTintGetter world, BlockState schematic, BlockPos pos, Vec3 offset, IBlockOutputSchematic output,
            Operation<Boolean> original)
    {
        if (! Potting.needsPlant(schematic, this.clientWorldView.getBlockState(pos)))
        {
            return original.call(renderer, modelRenderer, world, schematic, pos, offset, output);
        }

        PotPlantRender.begin();

        try
        {
            return original.call(renderer, modelRenderer, world, schematic, pos, offset, output);
        }
        finally
        {
            PotPlantRender.end();
        }
    }

    /**
     * Ваза без узора (или с одним узором на всех сторонах), повёрнутая не как в схеме: выглядит она так же, и Easy
     * Place поворота для неё не подбирает — оверлей «не то состояние» на такой вазе был бы ложным (05.12.2026).
     */
    @WrapOperation(method = "renderBlocksAndOverlay",
            at = @At(value = "INVOKE",
                    target = "Lfi/dy/masa/litematica/render/schematic/ChunkRendererSchematicVbo;getOverlayType(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)Lfi/dy/masa/litematica/util/OverlayType;"),
            require = 0, allow = 1)
    private OverlayType layerlist$potAnyFacing(ChunkRendererSchematicVbo self, BlockState schematic, BlockState client,
            Operation<OverlayType> original, @Local(argsOnly = true) BlockPos pos)
    {
        if (schematic != client && client.is(schematic.getBlock())
                && com.aell.layerlist.easyplace.ItemData.potAnyFacing(this.schematicWorldView, pos, schematic))
        {
            schematic = com.aell.layerlist.easyplace.ItemData.potFacingOf(schematic, client, true);
        }

        return original.call(self, schematic, client);
    }

    @Inject(method = "getOverlayType", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist$potIsMissingNotWrong(BlockState schematic, BlockState client,
            CallbackInfoReturnable<OverlayType> cir)
    {
        if (Potting.needsPlant(schematic, client))
        {
            cir.setReturnValue(OverlayType.MISSING);
        }
    }
}
