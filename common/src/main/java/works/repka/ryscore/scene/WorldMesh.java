package works.repka.ryscore.scene;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import works.repka.ryscore.RYSCore;

/**
 * Блоковая сцена, нарисованная прямо в мире на своём месте (с 1.20): голограмма постройки, призрак структуры. Та же
 * геометрия, что у {@link SceneView} (модели модов, жидкости, соседние грани отсекаются, показ по слоям), строится в фоне,
 * пока прежняя картинка остаётся на экране.
 * <p>
 * Рисовать на потоке отрисовки из события этапа мира загрузчика (у NeoForge {@code RenderLevelStageEvent}, этап после
 * прозрачных блоков или частиц): {@link #drawGhost} берёт матрицы вида и проекции этого события и позицию камеры.
 * Призрак полупрозрачный и красится множителем цвета: через него видно мир. Видна его ближняя поверхность (проход
 * глубины), по желанию весь насквозь.
 * По окончании вызвать {@link #close}.
 */
public final class WorldMesh implements AutoCloseable {
    /** Прозрачные грани пересортировываются, когда камера ушла на столько блоков. */
    private static final double SORT_STEP = 1.0;

    private static final class Slot {
        @Nullable
        CompletableFuture<SceneMesh.Compiled> pending;
        @Nullable
        BlockScene pendingFor;
        @Nullable
        SceneMesh mesh;
        boolean stale;
        boolean failed;
        @Nullable
        Vec3 sortedAt;
    }

    private BlockScene scene;
    private final Map<Integer, Slot> slots = new HashMap<>();
    private int generation = SceneHooks.generation();
    private boolean closed;

    public WorldMesh(BlockScene scene) {
        this.scene = scene;
    }

    public BlockScene scene() {
        return scene;
    }

    /** Сменить сцену (поставили блок, сменился вариант). Старая картинка видна, пока новая строится. */
    public void setScene(BlockScene next) {
        if (next == scene) return;
        scene = next;
        for (Slot slot : slots.values()) {
            slot.stale = true;
            slot.failed = false;
        }
    }

    /** Есть ли что рисовать для этого слоя (сетка готова, пусть и от прежней сцены). */
    public boolean ready(@Nullable Integer layer) {
        Slot slot = slots.get(layer);
        return slot != null && slot.mesh != null;
    }

    /**
     * Рисует сцену призраком: блок сцены {@code p} встаёт в мире в клетку {@code origin + p} (обычно
     * {@code origin = scene.origin()}). {@code layer}: один слой, считая от низа сцены, или вся сцена при {@code null}.
     * {@code argb}: множитель цвета, его альфа это прозрачность призрака. Возвращает false, пока сетка не готова.
     */
    public boolean drawGhost(Matrix4f modelView, Matrix4f projection, Vec3 camera, BlockPos origin, @Nullable Integer layer, int argb) {
        return drawGhost(modelView, projection, camera, origin, layer, argb, true);
    }

    /**
     * То же, с выбором: {@code occlude} true (по умолчанию) сначала пишет глубину призрака, и видна только его ближняя
     * поверхность, как у стекла; глубина остаётся в кадре, поэтому рёбра и метки, нарисованные после, за призраком
     * прячутся. false: призрак весь насквозь и глубину не трогает (бледная подложка под ярким слоем).
     */
    public boolean drawGhost(Matrix4f modelView, Matrix4f projection, Vec3 camera, BlockPos origin, @Nullable Integer layer, int argb, boolean occlude) {
        if (closed) return false;
        RenderSystem.assertOnRenderThread();
        if (generation != SceneHooks.generation()) {
            freeSlots();
            generation = SceneHooks.generation();
        }
        Slot slot = slot(layer, camera, origin);
        poll(slot);
        if (slot.failed || slot.mesh == null) return false;
        float ox = (float) (origin.getX() - camera.x), oy = (float) (origin.getY() - camera.y), oz = (float) (origin.getZ() - camera.z);
        if (slot.sortedAt == null || slot.sortedAt.distanceToSqr(camera) > SORT_STEP * SORT_STEP) {
            slot.mesh.resort(sorting(camera, origin));
            slot.sortedAt = camera;
        }
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 0xFF) / 255f, g = (argb >> 8 & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
        slot.mesh.drawGhost(modelView, projection, ox, oy, oz, r, g, b, a, occlude);
        return true;
    }

    private Slot slot(@Nullable Integer layer, Vec3 camera, BlockPos origin) {
        Slot slot = slots.computeIfAbsent(layer, k -> new Slot());
        if ((slot.mesh == null || slot.stale) && slot.pending == null && !slot.failed) {
            VertexSorting sorting = sorting(camera, origin);
            BlockScene building = scene;
            slot.pendingFor = building;
            slot.stale = false;
            slot.sortedAt = camera;
            slot.pending = CompletableFuture.supplyAsync(() -> SceneMesh.compile(building, layer, sorting), Util.backgroundExecutor());
        }
        return slot;
    }

    private void poll(Slot slot) {
        if (slot.pending == null || !slot.pending.isDone()) return;
        CompletableFuture<SceneMesh.Compiled> done = slot.pending;
        boolean current = slot.pendingFor == scene;
        slot.pending = null;
        slot.pendingFor = null;
        try {
            SceneMesh.Compiled compiled = done.join();
            if (!current) {
                compiled.release();
                slot.stale = true;
                return;
            }
            if (slot.mesh != null) slot.mesh.close();
            slot.mesh = new SceneMesh(compiled);
        } catch (RuntimeException e) {
            slot.failed = true;
            RYSCore.LOG.warn("World scene not built: {}", e.toString());
        }
    }

    private static VertexSorting sorting(Vec3 camera, BlockPos origin) {
        return VertexSorting.byDistance(new Vector3f((float) (camera.x - origin.getX()), (float) (camera.y - origin.getY()), (float) (camera.z - origin.getZ())));
    }

    private void freeSlots() {
        for (Slot slot : slots.values()) {
            if (slot.mesh != null) slot.mesh.close();
            if (slot.pending != null) {
                slot.pending.whenComplete((compiled, error) -> {
                    if (compiled != null) compiled.release();
                });
            }
        }
        slots.clear();
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        freeSlots();
    }
}
