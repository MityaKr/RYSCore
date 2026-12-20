package works.repka.ryscore.scene;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import works.repka.ryscore.ui.Batch;
import works.repka.ryscore.ui.Scissor;

/**
 * Рисование вне экрана в картинку (с 1.28.0): снимок окна, карточка, вид структуры для страницы. Холст это отдельный
 * буфер нужного размера, единица {@link GuiGraphics} в нём равна пикселю (масштаб задаёт сам рисующий через
 * {@code g.pose()}). Внутри холста работают обычное рисование ядра ({@code Draw}, {@code Kit}), текст и предметы игры и
 * {@link SceneView#render}: вид структуры знает о холсте и ставит свою область в его пикселях, а не в пикселях окна.
 * <p>
 * Звать на потоке отрисовки, лучше вне чужого кадра (например, в конце кадра игры). {@link SceneView} собирает сетку в
 * фоне: перед снимком дождаться {@link SceneView#ready()}, иначе на картинке будет полоса ожидания.
 */
public final class Canvas {
    /** Холст, в который сейчас идёт рисование, или null. */
    @Nullable
    private static Canvas active;

    private final int width, height;

    private Canvas(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** Ширина холста в пикселях. */
    public int width() {
        return width;
    }

    /** Высота холста в пикселях. */
    public int height() {
        return height;
    }

    /** Холст, в который сейчас рисуют, или null при рисовании на экран. */
    @Nullable
    public static Canvas active() {
        return active;
    }

    /**
     * Нарисовать {@code painter} на холсте {@code width}×{@code height} пикселей поверх заливки {@code background}
     * (ARGB) и вернуть картинку. Картинку закрывает вызывающий ({@link NativeImage#close()}). {@code opaque}: альфа
     * картинки 255 везде (для PNG без прозрачности). Ошибка рисующего возвращает состояние рисования и летит дальше.
     */
    public static NativeImage paint(int width, int height, int background, boolean opaque, Consumer<GuiGraphics> painter) {
        RenderSystem.assertOnRenderThread();
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("canvas size " + width + "x" + height);
        if (active != null) throw new IllegalStateException("canvas inside canvas");
        Minecraft mc = Minecraft.getInstance();
        // накопленное ядром рисование окна не должно попасть на холст
        Batch.flush();
        int[] box = new int[4];
        boolean scissored = Scissor.current(box);
        if (scissored) RenderSystem.disableScissor();
        TextureTarget target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        Canvas canvas = new Canvas(width, height);
        try {
            target.setClearColor(((background >> 16) & 0xFF) / 255f, ((background >> 8) & 0xFF) / 255f, (background & 0xFF) / 255f,
                ((background >>> 24) & 0xFF) / 255f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0f, width, height, 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.translation(0f, 0f, -11000f);
            RenderSystem.applyModelViewMatrix();
            active = canvas;
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            painter.accept(g);
            Batch.flush();
            g.flush();
            Batch.flush();
            NativeImage image = new NativeImage(width, height, false);
            RenderSystem.bindTexture(target.getColorTextureId());
            image.downloadTexture(0, opaque);
            image.flipY();
            return image;
        } finally {
            active = null;
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
            if (scissored) RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);
        }
    }
}
