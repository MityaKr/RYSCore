package works.repka.ryscore.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import works.repka.ryscore.theme.Theme;
import works.repka.ryscore.theme.ThemeManager;
import works.repka.ryscore.ui.Anchors;
import works.repka.ryscore.ui.Draw;
import works.repka.ryscore.ui.Numbers;
import works.repka.ryscore.ui.Type;
import works.repka.ryscore.ui.UiScale;

/**
 * Рисует указатели ({@link Pointers}) слоем HUD (1.30). Моды этого не зовут: матрицу кадра и слой подключает загрузчиковая
 * часть ядра. Матрица снимается после мира, та же, по которой игра его нарисовала, поэтому метка стоит точно над местом при
 * любом поле зрения и покачивании.
 *
 * <p>Метка тёмная в любой теме: она лежит на мире, как подписи карты. Она обходит занятые углы экрана (карта, карточки,
 * табло) и полосы над панелью предметов, а у прицела бледнеет, чтобы не мешать копать и целиться.
 */
public final class PointerHud {
    private static final float CHIP_H = 13, NAME_PX = 12, DIST_PX = 11, NAME_MAX = 130, PAD = 6, ARROW = 8, GAP = 4;
    private static final float EDGE = 4;
    /** Полосы над панелью предметов в единицах GUI игры: сердца, броня, имя предмета, строка действия. */
    private static final double BOTTOM_GUI = 62, ROW_GUI = 82, TOP_GUI = 20;

    private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
    private static final Vector4f V = new Vector4f();
    private static double camX, camY, camZ;
    private static boolean captured;
    private static final Map<ResourceLocation, Chip> CHIPS = new HashMap<>();
    private static long lastNanos;

    /** Состояние метки между кадрами. */
    private static final class Chip {
        final PointerSpot spot = new PointerSpot();
        final float[] box = new float[4];
        float appear, dim = 1;
        boolean seen;
        @Nullable Component source;
        @Nullable Language language;
        String name = "", dist = "";
        float nameW, distW;
        int distKey = Integer.MIN_VALUE;
    }

    private PointerHud() {}

    /** Нужна ли матрица этого кадра: без указателей ядро ничего не считает. */
    public static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && Anchors.pointerPlace() != Anchors.PointerPlace.OFF && !Pointers.shown(mc.level.dimension()).isEmpty();
    }

    /** Кадр мира нарисован: его проекция, поворот камеры и её место. */
    public static void capture(Matrix4f projection, Matrix4f modelView, double x, double y, double z) {
        VIEW_PROJECTION.set(projection).mul(modelView);
        camX = x;
        camY = y;
        camZ = z;
        captured = true;
    }

    /** Слой HUD. Прячется на F1 и при открытом окне. */
    public static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null || !captured) return;
        if (Anchors.pointerPlace() == Anchors.PointerPlace.OFF) return;
        List<Pointers.Pointer> list = Pointers.shown(mc.level.dimension());
        if (list.isEmpty()) {
            CHIPS.clear();
            return;
        }
        UiScale.render(g, scaled -> draw(scaled, mc, list, dt));
    }

    private static void draw(GuiGraphics g, Minecraft mc, List<Pointers.Pointer> list, float dt) {
        double pixels = UiScale.pixels();
        float w = (float) (mc.getWindow().getWidth() / pixels), h = (float) (mc.getWindow().getHeight() / pixels);
        boolean row = Anchors.pointerPlace() == Anchors.PointerPlace.BOTTOM;
        float bottom = (float) UiScale.fromGui(BOTTOM_GUI), top = (float) UiScale.fromGui(TOP_GUI);
        // на маленьком окне отступы не съедают весь экран
        bottom = Math.min(bottom, h * 0.3f);
        top = Math.min(top, h * 0.12f);
        for (Chip c : CHIPS.values()) c.seen = false;
        Chip[] chips = new Chip[list.size()];
        float rowW = 0;
        for (int i = 0; i < list.size(); i++) {
            Pointers.Pointer p = list.get(i);
            Chip c = CHIPS.computeIfAbsent(p.id(), id -> new Chip());
            chips[i] = c;
            c.seen = true;
            c.appear = Math.min(1, c.appear + dt / 0.18f);
            texts(c, p, p.distance(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
            V.set((float) (p.x() - camX), (float) (p.y() - camY), (float) (p.z() - camZ), 1f);
            VIEW_PROJECTION.transform(V);
            c.spot.aim(V.x, V.y, V.w, w, h, EDGE + 2, top, EDGE + 2, bottom);
            c.box[2] = PAD * 2 + (c.spot.inView ? 0 : ARROW + GAP) + c.nameW + (c.nameW > 0 ? GAP : 0) + c.distW;
            c.box[3] = CHIP_H;
            if (row && !c.spot.inView) rowW += c.box[2] + (rowW > 0 ? GAP : 0);
        }
        CHIPS.values().removeIf(c -> !c.seen);

        float rx = (w - rowW) / 2f;
        for (int i = 0; i < chips.length; i++) {
            Chip c = chips[i];
            float[] b = c.box;
            if (c.spot.inView) {
                b[0] = clamp(c.spot.x - b[2] / 2f, EDGE, w - EDGE - b[2]);
                b[1] = Math.max(EDGE, c.spot.y - 8 - CHIP_H);
            } else if (row) {
                b[0] = rx;
                b[1] = Math.max(h * 0.5f, h - (float) UiScale.fromGui(ROW_GUI) - CHIP_H);
                rx += b[2] + GAP;
            } else {
                b[0] = clamp(c.spot.x - b[2] / 2f, EDGE, w - EDGE - b[2]);
                b[1] = clamp(c.spot.y - CHIP_H / 2f, EDGE, h - EDGE - CHIP_H);
                for (Anchors.Corner corner : Anchors.Corner.values()) {
                    int[] zone = Anchors.occupied(corner);
                    boolean left = corner == Anchors.Corner.TOP_LEFT || corner == Anchors.Corner.BOTTOM_LEFT;
                    boolean upper = corner == Anchors.Corner.TOP_LEFT || corner == Anchors.Corner.TOP_RIGHT;
                    // занятый угол выше полэкрана уже не обходим: метка ушла бы к середине
                    int down = corner == Anchors.Corner.TOP_RIGHT ? Math.max(zone[1], works.repka.ryscore.ui.Notices.bottomRight()) : zone[1];
                    float zh = Math.min(down, h * 0.6f);
                    PointerSpot.avoid(b, left ? 0 : w - zone[0], upper ? 0 : h - zh, zone[0], zh, upper, 3);
                }
            }
            for (int j = 0; j < i; j++) {
                float[] o = chips[j].box;
                PointerSpot.avoid(b, o[0], o[1], o[2], o[3], b[1] + CHIP_H + GAP < h - bottom, 3);
            }
            // у прицела метка бледнеет
            boolean near = c.spot.inView && b[0] - 6 < w / 2f && b[0] + b[2] + 6 > w / 2f && b[1] - 6 < h / 2f && b[1] + CHIP_H + 14 > h / 2f;
            float want = near ? 0.45f : 1f;
            c.dim += Math.max(-dt / 0.15f, Math.min(dt / 0.15f, want - c.dim));
        }
        Theme t = slate();
        // важнейший рисуется последним, поверх
        for (int i = chips.length - 1; i >= 0; i--) chip(g, t, chips[i], list.get(i).color(), chips[i].appear * chips[i].dim);
    }

    private static void chip(GuiGraphics g, Theme t, Chip c, int color, float alpha) {
        if (alpha <= 0.02f) return;
        float[] b = c.box;
        float x = b[0], y = b[1], cy = y + CHIP_H / 2f;
        if (c.spot.inView) {
            // точка на самом месте и ножка к ней: видно, что именно под меткой
            float px = clamp(c.spot.x, x + CHIP_H / 2f, x + b[2] - CHIP_H / 2f);
            if (c.spot.y - 3 > y + CHIP_H) Draw.line(g, px, y + CHIP_H, c.spot.x, c.spot.y - 2, 1f, Draw.alpha(color, alpha * 0.9f));
            Draw.disc(g, c.spot.x, c.spot.y, 2.75f, Draw.alpha(0xCC0F1116, alpha));
            Draw.disc(g, c.spot.x, c.spot.y, 2f, Draw.alpha(color, alpha));
        }
        Draw.roundBox(g, x, y, b[2], CHIP_H, CHIP_H / 2f, Draw.alpha(t.c("map.label.bg"), alpha), Draw.alpha(color, alpha * 0.85f));
        float pen = x + PAD;
        boolean arrowRight = !c.spot.inView && Math.cos(Math.toRadians(c.spot.angle)) > 0.5;
        if (!c.spot.inView && !arrowRight) {
            arrow(g, pen + ARROW / 2f, cy, c.spot.angle, Draw.alpha(color, alpha));
            pen += ARROW + GAP;
        }
        if (c.nameW > 0) {
            Draw.label(g, c.name, pen, cy, NAME_PX, Type.Weight.SEMIBOLD, Draw.alpha(t.c("map.label.fg"), alpha));
            pen += c.nameW + GAP;
        }
        Draw.label(g, c.dist, pen, cy, DIST_PX, Type.Weight.REGULAR, Draw.alpha(t.c("text.muted"), alpha));
        pen += c.distW;
        if (arrowRight) arrow(g, pen + GAP + ARROW / 2f, cy, c.spot.angle, Draw.alpha(color, alpha));
    }

    /** Стрелка с древком, {@code degrees} по часовой от направления вправо. */
    private static void arrow(GuiGraphics g, float cx, float cy, float degrees, int argb) {
        double a = Math.toRadians(degrees);
        float ux = (float) Math.cos(a), uy = (float) Math.sin(a), r = ARROW / 2f - 0.25f, barb = 2.75f;
        float hx = cx + ux * r, hy = cy + uy * r, bx = hx - ux * barb, by = hy - uy * barb;
        Draw.line(g, cx - ux * r, cy - uy * r, hx - ux * 0.4f, hy - uy * 0.4f, 1.1f, argb);
        Draw.polyline(g, new float[] {bx - uy * barb, by + ux * barb, hx, hy, bx + uy * barb, by - ux * barb}, 3, false, 1.1f, argb);
    }

    private static void texts(Chip c, Pointers.Pointer p, double d) {
        Language language = Language.getInstance();
        if (c.language != language) {
            c.language = language;
            c.source = null;
            c.distKey = Integer.MIN_VALUE;
        }
        if (c.source != p.name()) {
            c.source = p.name();
            c.name = Draw.ellipsize(p.name().getString(), NAME_MAX, NAME_PX, Type.Weight.SEMIBOLD);
            c.nameW = c.name.isEmpty() ? 0 : Draw.labelWidth(c.name, NAME_PX, Type.Weight.SEMIBOLD);
        }
        int key = distanceKey(d);
        if (c.distKey != key) {
            c.distKey = key;
            c.dist = distance(d);
            c.distW = Draw.labelWidth(c.dist, DIST_PX, Type.Weight.REGULAR);
        }
    }

    /** Меняется вместе с тем, что видит игрок: метры до тысячи, дальше сотни метров. */
    static int distanceKey(double d) {
        return d < 999.5 ? (int) Math.round(d) : 1_000_000 + (int) Math.round(d / 100);
    }

    /** «38 м», «1,2 км». */
    static String distance(double d) {
        return d < 999.5 ? Component.translatable("ryscore.pointer.m", Math.round(d)).getString()
            : Component.translatable("ryscore.pointer.km", Numbers.trim(d / 1000)).getString();
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static @Nullable Theme slate;
    private static long slateCheck;

    private static Theme slate() {
        long now = System.currentTimeMillis();
        if (slate == null || now - slateCheck > 1000) {
            slateCheck = now;
            Theme found = null;
            for (Theme t : ThemeManager.all()) if (t.id.equals("ryscore:slate")) found = t;
            slate = found != null ? found : ThemeManager.get();
        }
        return slate;
    }

    /** Где сейчас стоит метка указателя, чтобы мод мог обойти её своим элементом: {@code {x, y, w, h, видно место ? 1 : 0}} в единицах интерфейса, или null. */
    public static float @Nullable [] boxOf(ResourceLocation id) {
        Chip c = CHIPS.get(id);
        return c == null ? null : new float[] {c.box[0], c.box[1], c.box[2], c.box[3], c.spot.inView ? 1 : 0};
    }
}
