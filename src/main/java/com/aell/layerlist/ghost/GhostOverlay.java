package com.aell.layerlist.ghost;

import com.aell.layerlist.mixin.ghost.IMixinChunkRenderGpuBuffers;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.ChunkRenderBatchDrawSimple;
import fi.dy.masa.litematica.render.schematic.buffers.ChunkRenderGpuBuffers;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Queue;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Голограммы и их подсветка одним проходом (26.4). Litematica 0.30 открывает отдельный проход отрисовки на каждый столбец
 * чанка и каждый его слой — на большой схеме это сотни проходов за кадр. Порядок, буферы и конвейеры те же, меняется
 * только число проходов: один на блоки каждой группы и один на подсветку.
 */
@Environment(EnvType.CLIENT)
public final class GhostOverlay
{
    private record Piece(RenderPipeline pipeline, GpuBuffer vertices, @Nullable GpuBuffer indices, IndexType type, int count) {}

    private GhostOverlay() {}

    /** Блоки схемы: очередь одной группы слоёв. */
    public static void blocks(Queue<ChunkRenderBatchDrawSimple.Entry> queue, IWorldSchematicRenderer renderer, RenderTarget target)
    {
        List<Piece> pieces = new ArrayList<>();
        List<DynamicGpuData.Transform> places = new ArrayList<>();
        Matrix4f view = RenderSystem.getModelViewMatrixCopy();

        for (ChunkRenderBatchDrawSimple.Entry entry = queue.poll(); entry != null; entry = queue.poll())
        {
            BlockPos origin = entry.origin();
            float alpha = entry.renderAsTranslucent() ? (float) Configs.Visuals.GHOST_BLOCK_ALPHA.getDoubleValue() : 1.0F;

            if (add(pieces, entry.pipeline(), renderer.getChunkRendererGpuDispatcher().addOrGetUploader(origin.getX() >> 4, origin.getZ() >> 4)
                    .buffersOrNull(entry.layer())))
            {
                places.add(new DynamicGpuData.Transform(new Matrix4f(view), new Vector4f(1.0F, 1.0F, 1.0F, alpha),
                        new Vector3f((float) (origin.getX() - entry.cameraX()), (float) (origin.getY() - entry.cameraY()),
                                (float) (origin.getZ() - entry.cameraZ())), new Matrix4f()));
            }
        }

        if (pieces.isEmpty())
        {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        GpuTextureView atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView();
        renderer.getLegacyTerrainFixUniform().updateBuffer(atlas.getWidth(0), atlas.getHeight(0), 1.0F);
        GpuBufferSlice terrain = renderer.getLegacyTerrainFixUniform().getCurrentBufferSlice();
        draw("Material HUD: schematic blocks", pieces, places, target, pass -> {
            pass.setUniform("LegacyTerrainFix", terrain);
            pass.setUniform("Sampler0", atlas, renderer.getGpuSampler());
            pass.setUniform("Sampler2", mc.gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        });
    }

    /** Подсветка: «блока нет», «не тот блок», «лишний». */
    public static void overlay(Queue<ChunkRenderBatchDrawSimple.OverlayEntry> queue, IWorldSchematicRenderer renderer, RenderTarget target)
    {
        List<Piece> pieces = new ArrayList<>();
        List<DynamicGpuData.Transform> places = new ArrayList<>();
        Matrix4f view = RenderSystem.getModelViewMatrixCopy();

        for (ChunkRenderBatchDrawSimple.OverlayEntry entry = queue.poll(); entry != null; entry = queue.poll())
        {
            BlockPos origin = entry.origin();

            if (add(pieces, entry.pipeline(), OverlayKinds.buffers(renderer.getChunkRendererGpuDispatcher()
                    .addOrGetUploader(origin.getX() >> 4, origin.getZ() >> 4), entry)))
            {
                places.add(new DynamicGpuData.Transform(new Matrix4f(view).translate((float) (origin.getX() - entry.cameraX()),
                        (float) (origin.getY() - entry.cameraY()), (float) (origin.getZ() - entry.cameraZ())), new Vector4f(1.0F), new Vector3f(), new Matrix4f()));
            }
        }

        if (! pieces.isEmpty())
        {
            draw("Material HUD: schematic overlay", pieces, places, target, pass -> { });
        }
    }

    private static boolean add(List<Piece> pieces, RenderPipeline pipeline, @Nullable ChunkRenderGpuBuffers buffers)
    {
        if (buffers == null || buffers.isClosed())
        {
            return false;
        }

        IMixinChunkRenderGpuBuffers mesh = (IMixinChunkRenderGpuBuffers) buffers;

        if (mesh.layerlist$count() <= 0)
        {
            return false;
        }

        pieces.add(new Piece(pipeline, mesh.layerlist$vertices(), mesh.layerlist$indices(), mesh.layerlist$type(), mesh.layerlist$count()));

        return true;
    }

    private static void draw(String name, List<Piece> pieces, List<DynamicGpuData.Transform> places, RenderTarget target,
            java.util.function.Consumer<RenderPass> uniforms)
    {
        int longest = 0;

        for (Piece piece : pieces)
        {
            longest = piece.indices() == null ? Math.max(longest, piece.count()) : longest;
        }

        // Общий буфер индексов берём до прохода и сразу под самый длинный столбец: внутри прохода расти он не может
        RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer shared = longest == 0 ? null : order.getBuffer(longest);
        GpuBufferSlice[] transforms = RenderSystem.getDynamicUniforms().writeTransforms(places.toArray(new DynamicGpuData.Transform[0]));

        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> name, RenderPassLayouts.COLOR_DEPTH,
                target.getColorTextureView(), Optional.empty(), target.hasDepth() ? target.getDepthTextureView() : null, OptionalDouble.empty()))
        {
            RenderPipeline current = null;

            for (int i = 0; i < pieces.size(); ++i)
            {
                Piece piece = pieces.get(i);

                if (piece.pipeline() != current)
                {
                    current = piece.pipeline();
                    pass.setPipeline(RenderSystem.getCompiledPipeline(current, pass.activeSubpass()));
                    RenderSystem.bindDefaultUniforms(pass);
                    uniforms.accept(pass);
                }

                pass.setUniform("DynamicTransforms", transforms[i]);
                pass.setVertexBuffer(0, piece.vertices().slice());
                pass.setIndexBuffer(piece.indices() == null ? shared : piece.indices(), piece.indices() == null ? order.type() : piece.type());
                pass.drawIndexed(piece.count(), 1, 0, 0, 0);
            }
        }
    }
}
