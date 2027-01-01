package com.aell.layerlist.ghost;

import com.aell.layerlist.mixin.ghost.IMixinChunkMeshDataSchematic;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderGpuBuffers;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderGpuDispatcher;
import com.aell.layerlist.mixin.ghost.IMixinChunkRenderGpuUploader;
import com.aell.layerlist.mixin.ghost.IMixinChunkRendererSchematicVbo;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.config.Hotkeys;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuBuffers;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuDispatcher;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuUploader;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import fi.dy.masa.malilib.render.RenderUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Подсветка голограмм («блока нет», «не тот блок») одним проходом. Litematica открывает отдельный проход отрисовки на
 * каждую колонку чанка и каждый вид подсветки — на большой схеме это сотни проходов за кадр. Порядок колонок, буферы и
 * конвейер те же, меняется только число проходов: по одному на вид.
 */
@Environment(EnvType.CLIENT)
public final class GhostOverlay
{
    private record Piece(GpuBuffer vertices, @org.jetbrains.annotations.Nullable GpuBuffer indices, IndexType type, int count) {}

    private GhostOverlay() {}

    public static void draw(OverlayRenderType type, List<ChunkRendererSchematicVbo> columns, ChunkRenderGpuDispatcher gpu, Vec3 camera)
    {
        List<Piece> pieces = new ArrayList<>();
        List<DynamicGpuData.Transform> places = new ArrayList<>();
        Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrixCopy());
        int longest = 0;

        // Дальние колонки первыми, как у Litematica: подсветка полупрозрачная
        for (int i = columns.size() - 1; i >= 0; --i)
        {
            ChunkRendererSchematicVbo column = columns.get(i);
            ChunkRenderDataSchematic data = ((IMixinChunkRendererSchematicVbo) column).layerlist$data();

            if (data.isEmpty() || ! column.hasOverlay() || data.isOverlayTypeEmpty(type)
                    || ! ((IMixinChunkMeshDataSchematic) data.getMeshDataCache()).layerlist$has(type))
            {
                continue;
            }

            BlockPos origin = column.getOrigin();
            ChunkPos pos = ChunkPos.containing(origin);
            ChunkRenderGpuUploader uploader = ((IMixinChunkRenderGpuDispatcher) gpu).layerlist$uploader(pos.x(), pos.z());
            ChunkRenderGpuBuffers buffers = uploader == null ? null : ((IMixinChunkRenderGpuUploader) uploader).layerlist$buffers(type);

            if (buffers == null || buffers.isClosed())
            {
                continue;
            }

            IMixinChunkRenderGpuBuffers mesh = (IMixinChunkRenderGpuBuffers) buffers;

            if (mesh.layerlist$count() <= 0)
            {
                continue;
            }

            pieces.add(new Piece(mesh.layerlist$vertices(), mesh.layerlist$indices(), mesh.layerlist$type(), mesh.layerlist$count()));
            places.add(new DynamicGpuData.Transform(new Matrix4f(view).translate((float) (origin.getX() - camera.x),
                    (float) (origin.getY() - camera.y), (float) (origin.getZ() - camera.z)), new Vector4f(1.0F), new Vector3f(), new Matrix4f()));
            longest = mesh.layerlist$indices() == null ? Math.max(longest, mesh.layerlist$count()) : longest;
        }

        if (pieces.isEmpty())
        {
            return;
        }

        boolean through = Configs.Visuals.SCHEMATIC_OVERLAY_RENDER_THROUGH.getBooleanValue()
                || Hotkeys.RENDER_OVERLAY_THROUGH_BLOCKS.getKeybind().isKeybindHeld();
        RenderPipeline pipeline = through ? type.renderThrough() : type.pipeline();
        // Общий буфер индексов берём до прохода и сразу под самую длинную колонку: внутри прохода расти он не может
        RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(type.topology());
        GpuBuffer shared = longest == 0 ? null : order.getBuffer(longest);
        GpuBufferSlice[] transforms = RenderSystem.getDynamicUniforms().writeTransforms(places.toArray(new DynamicGpuData.Transform[0]));
        RenderTarget target = RenderUtils.mainTarget();

        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Material HUD: schematic overlay",
                target.getColorTextureView(), Optional.empty(), target.hasDepth() ? target.getDepthTextureView() : null, OptionalDouble.empty()))
        {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            RenderSystem.bindDefaultUniforms(pass);

            for (int i = 0; i < pieces.size(); ++i)
            {
                Piece piece = pieces.get(i);
                pass.setUniform("DynamicTransforms", transforms[i]);
                pass.setVertexBuffer(0, piece.vertices().slice());
                pass.setIndexBuffer(piece.indices() == null ? shared : piece.indices(), piece.indices() == null ? order.type() : piece.type());
                pass.drawIndexed(piece.count(), 1, 0, 0, 0);
            }
        }
    }
}
