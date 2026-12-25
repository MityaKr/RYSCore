package works.repka.ryscore.ui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Холст окна семьи: матрица уже приведена к единицам интерфейса, размеры экрана отвечают в них же.
 * {@link #enableScissor} принимает единицы GUI игры, как обычно: виджеты JEI считают область через матрицу.
 * Наш код задаёт область в единицах интерфейса через {@link Draw#scissor}.
 */
public final class ScaledGraphics extends GuiGraphics {
    private final double pixels;
    private final Deque<int[]> scissors = new ArrayDeque<>();
    /** Выше этого над холстом лежат списки, подсказки и окна-вопросы: к рамке окна они не относятся. */
    private static final float POPUP_Z = 300;
    private final float baseZ;
    private NoticeSpot.Box frame;

    ScaledGraphics(GuiGraphics parent, double pixels) {
        super(Minecraft.getInstance(), Minecraft.getInstance().renderBuffers().bufferSource());
        this.pixels = pixels;
        pose().last().pose().set(parent.pose().last().pose());
        pose().last().normal().set(parent.pose().last().normal());
        float k = (float) (pixels / Minecraft.getInstance().getWindow().getGuiScale());
        pose().scale(k, k, 1f);
        baseZ = pose().last().pose().m32();
    }

    /**
     * На холсте нарисована крупная панель (1.33): из них складывается рамка окна, рядом с которой встают уведомления.
     * Прокручиваемое (внутри обрезки) и всплывающее не считается.
     */
    void boxed(float x, float y, float w, float h) {
        if (!scissors.isEmpty()) return;
        var m = pose().last().pose();
        if (m.m32() - baseZ >= POPUP_Z || m.m01() != 0) return;
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        float sw = (float) (Minecraft.getInstance().getWindow().getWidth() / scale), sh = (float) (Minecraft.getInstance().getWindow().getHeight() / scale);
        float x0 = Math.max(0, m.m00() * x + m.m30()), y0 = Math.max(0, m.m11() * y + m.m31());
        float x1 = Math.min(sw, m.m00() * (x + w) + m.m30()), y1 = Math.min(sh, m.m11() * (y + h) + m.m31());
        if (x1 <= x0 || y1 <= y0) return;
        NoticeSpot.Box box = new NoticeSpot.Box(x0, y0, x1 - x0, y1 - y0);
        frame = frame == null ? box : frame.union(box);
    }

    /** Рамка окна этого кадра в единицах GUI игры или {@code null}, если крупных панелей не было. */
    NoticeSpot.Box frame() {
        return frame;
    }

    /** Левый и правый край рамки в единицах текущей матрицы или {@code null}. */
    float[] frameSpan() {
        if (frame == null) return null;
        var m = pose().last().pose();
        return m.m00() == 0 ? null : new float[] {(frame.x() - m.m30()) / m.m00(), (frame.right() - m.m30()) / m.m00()};
    }

    @Override
    public int guiWidth() {
        return UiScale.width();
    }

    @Override
    public int guiHeight() {
        return UiScale.height();
    }

    @Override
    public void enableScissor(int minX, int minY, int maxX, int maxY) {
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        push(minX * scale, minY * scale, maxX * scale, maxY * scale);
    }

    /** Область в единицах интерфейса. */
    void scissorUi(float minX, float minY, float maxX, float maxY) {
        push(minX * pixels, minY * pixels, maxX * pixels, maxY * pixels);
    }

    private void push(double minX, double minY, double maxX, double maxY) {
        int[] rect = {(int) Math.round(minX), (int) Math.round(minY), (int) Math.round(maxX), (int) Math.round(maxY)};
        int[] outer = scissors.peek();
        if (outer != null) {
            rect[0] = Math.max(rect[0], outer[0]);
            rect[1] = Math.max(rect[1], outer[1]);
            rect[2] = Math.min(rect[2], outer[2]);
            rect[3] = Math.min(rect[3], outer[3]);
        }
        scissors.push(rect);
        apply(rect);
    }

    @Override
    public void disableScissor() {
        if (scissors.isEmpty()) return;
        scissors.pop();
        int[] outer = scissors.peek();
        if (outer != null) {
            apply(outer);
        } else {
            flush();
            RenderSystem.disableScissor();
        }
    }

    private void apply(int[] rect) {
        flush();
        Window window = Minecraft.getInstance().getWindow();
        RenderSystem.enableScissor(rect[0], window.getHeight() - rect[3], Math.max(0, rect[2] - rect[0]), Math.max(0, rect[3] - rect[1]));
    }
}
