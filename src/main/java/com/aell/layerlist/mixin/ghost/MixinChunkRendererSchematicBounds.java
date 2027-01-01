package com.aell.layerlist.mixin.ghost;

import com.aell.layerlist.ghost.GhostBounds;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.malilib.util.position.IntBoundingBox;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Коробка столбца — по высоте схем в нём ({@link GhostBounds}). */
@Environment(EnvType.CLIENT)
@Mixin(value = ChunkRendererSchematicVbo.class, remap = false)
public abstract class MixinChunkRendererSchematicBounds
{
    @Shadow
    @Final
    protected List<IntBoundingBox> boxes;

    @Shadow
    protected volatile ChunkRenderDataSchematic chunkRenderData;

    @Unique
    private @Nullable AABB layerlist$tight;

    @Shadow
    protected abstract boolean needsUpdate();

    @Shadow
    public abstract AABB getBoundingBox();

    /** Коробки схем взяты заново — и наша мера с ними. */
    @Inject(method = "rebuildWorldView", at = @At("TAIL"), require = 0)
    private void layerlist$measure(CallbackInfo ci)
    {
        this.layerlist$tight = null;
        this.layerlist$tight = GhostBounds.tight(this.getBoundingBox(), this.boxes);
    }

    /** Столбец переехал в другой чанк: прежняя мера не о нём. */
    @Inject(method = "setPosition", at = @At("HEAD"), require = 0)
    private void layerlist$moved(int x, int y, int z, CallbackInfo ci)
    {
        this.layerlist$tight = null;
    }

    /**
     * Полная коробка остаётся, пока столбец ждёт пересборки: схему могли сдвинуть выше, а в работу столбец попадёт, только
     * если «виден». И когда в нём есть блоки, которые рисуются на любом расстоянии (луч маяка).
     */
    @ModifyReturnValue(method = "getBoundingBox", at = @At("RETURN"), require = 0)
    private AABB layerlist$tightBox(AABB full)
    {
        AABB tight = this.layerlist$tight;

        return tight == null || ! GhostBounds.on() || this.needsUpdate()
                || ((GhostBounds.AnyDistance) this.chunkRenderData.getMeshDataCache()).layerlist$anyDistance() ? full : tight;
    }
}
