package com.aell.layerlist.ghost;

import fi.dy.masa.litematica.render.schematic.ChunkMeshDataSchematic;
import fi.dy.masa.litematica.render.schematic.ChunkRenderBatchDrawSimple;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.buffers.ChunkRenderGpuBuffers;
import fi.dy.masa.litematica.render.schematic.buffers.MeshDataSchematic;
import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuUploader;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Виды подсветки Litematica (её {@code OverlayRenderType}) — без имени этого типа в нашем коде. В Litematica 0.30.3 он и
 * список слоёв {@code ChunkRenderLayers} переехали в другие пакеты, а сборка мода одна и на 0.30.0–0.30.2, и на 0.30.3:
 * с именем типа в описании метода миксин не ложился, и голограмма не рисовалась вовсе (жалоба 30.12.2026). Поэтому тип
 * находим при запуске, а методы, которые его принимают, зовём через {@link MethodHandle}.
 *
 * <p>Не нашли ({@link #known()} — {@code false}): сборку в фоне не включаем, рисует сама Litematica.
 */
@Environment(EnvType.CLIENT)
public final class OverlayKinds
{
    private static final String ROOT = "fi.dy.masa.litematica.render.schematic.";

    private static final @Nullable MethodHandle EMPTY;
    private static final @Nullable MethodHandle UNUSED;
    private static final @Nullable MethodHandle MESH;
    private static final @Nullable MethodHandle UPLOAD;
    private static final @Nullable MethodHandle BUFFERS;
    private static final @Nullable MethodHandle KIND_OF;
    private static final List<ChunkSectionLayer> LAYERS;
    private static final List<?> KINDS;

    static
    {
        MethodHandle empty = null;
        MethodHandle unused = null;
        MethodHandle mesh = null;
        MethodHandle upload = null;
        MethodHandle buffers = null;
        MethodHandle kindOf = null;
        List<ChunkSectionLayer> layers = List.of();
        List<?> kinds = List.of();

        try
        {
            Class<?> kind = find("overlay.OverlayRenderType", "OverlayRenderType");
            Class<?> lists = find("chunk.ChunkRenderLayers", "ChunkRenderLayers");
            empty = method(ChunkRenderDataSchematic.class, "isOverlayTypeEmpty", boolean.class, kind);
            unused = method(ChunkRenderDataSchematic.class, "setOverlayTypeUnused", void.class, kind);
            mesh = method(ChunkMeshDataSchematic.class, "getMeshDataOrNull", MeshDataSchematic.class, kind);
            upload = method(ChunkRenderGpuUploader.class, "uploadBuffersByType", void.class, kind, MeshDataSchematic.class, boolean.class);
            buffers = method(ChunkRenderGpuUploader.class, "buffersOrNull", ChunkRenderGpuBuffers.class, kind);
            kindOf = method(ChunkRenderBatchDrawSimple.OverlayEntry.class, "type", kind)
                    .asType(MethodType.methodType(Object.class, ChunkRenderBatchDrawSimple.OverlayEntry.class));
            layers = list(lists, "BLOCK_RENDER_LAYERS");
            kinds = list(lists, "TYPES");
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            kinds = List.of();
            LoggerFactory.getLogger("layerlist/holograms").warn("This Litematica version keeps its overlay types elsewhere:"
                    + " holograms are built and drawn by Litematica itself", e);
        }

        EMPTY = empty;
        UNUSED = unused;
        MESH = mesh;
        UPLOAD = upload;
        BUFFERS = buffers;
        KIND_OF = kindOf;
        LAYERS = layers;
        KINDS = kinds;
    }

    private OverlayKinds() {}

    /** Всё нашлось: можно собирать и рисовать самим. */
    public static boolean known()
    {
        return ! KINDS.isEmpty();
    }

    /** Слои блоков, как их перебирает Litematica. */
    public static List<ChunkSectionLayer> layers()
    {
        return LAYERS;
    }

    /** Виды подсветки, как их перебирает Litematica. */
    public static List<?> kinds()
    {
        return KINDS;
    }

    public static boolean empty(ChunkRenderDataSchematic data, Object kind)
    {
        try
        {
            return (boolean) EMPTY.invokeExact(data, kind);
        }
        catch (Throwable e)
        {
            throw rethrow(e);
        }
    }

    public static void unused(ChunkRenderDataSchematic data, Object kind)
    {
        try
        {
            UNUSED.invokeExact(data, kind);
        }
        catch (Throwable e)
        {
            throw rethrow(e);
        }
    }

    public static @Nullable MeshDataSchematic mesh(ChunkMeshDataSchematic meshes, Object kind)
    {
        try
        {
            return (MeshDataSchematic) MESH.invokeExact(meshes, kind);
        }
        catch (Throwable e)
        {
            throw rethrow(e);
        }
    }

    public static void upload(ChunkRenderGpuUploader uploader, Object kind, MeshDataSchematic mesh, boolean sorted)
    {
        try
        {
            UPLOAD.invokeExact(uploader, kind, mesh, sorted);
        }
        catch (Throwable e)
        {
            throw rethrow(e);
        }
    }

    /** Буферы подсветки того вида, который записан в очереди кадра. */
    public static @Nullable ChunkRenderGpuBuffers buffers(ChunkRenderGpuUploader uploader, ChunkRenderBatchDrawSimple.OverlayEntry entry)
    {
        try
        {
            Object kind = (Object) KIND_OF.invokeExact(entry);
            return (ChunkRenderGpuBuffers) BUFFERS.invokeExact(uploader, kind);
        }
        catch (Throwable e)
        {
            throw rethrow(e);
        }
    }

    private static Class<?> find(String... names) throws ClassNotFoundException
    {
        for (String name : names)
        {
            try
            {
                return Class.forName(ROOT + name, true, OverlayKinds.class.getClassLoader());
            }
            catch (ClassNotFoundException ignored)
            {
                // Пакет другой версии Litematica
            }
        }

        throw new ClassNotFoundException(ROOT + names[0]);
    }

    /** До 0.30.3 часть методов закрыта, поэтому доступ — от имени самого класса. Вид подсветки в вызове — просто Object. */
    private static MethodHandle method(Class<?> owner, String name, Class<?> result, Class<?>... takes) throws ReflectiveOperationException
    {
        MethodHandle found = MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findVirtual(owner, name, MethodType.methodType(result, takes));

        return takes.length == 0 ? found : found.asType(found.type().changeParameterType(1, Object.class));
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(Class<?> owner, String name) throws ReflectiveOperationException
    {
        return (List<T>) owner.getField(name).get(null);
    }

    private static RuntimeException rethrow(Throwable e)
    {
        if (e instanceof Error error)
        {
            throw error;
        }

        return e instanceof RuntimeException known ? known : new IllegalStateException(e);
    }
}
