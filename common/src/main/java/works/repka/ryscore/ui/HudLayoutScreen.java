package works.repka.ryscore.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.theme.Theme;
import works.repka.ryscore.theme.ThemeManager;
import works.repka.ryscore.ui.Type.Weight;

/**
 * Окно «Расположение на экране» (1.23): строка на каждый постоянный элемент экрана, справа переключатель из четырёх углов.
 * Встроенные элементы семьи видны, если их мод уже рисовал их в эту игру; виджеты модов ({@link Anchors.Widget}) видны
 * всегда. Указатель на место (1.30) стоит не в углу: у него свой переключатель «у края, снизу, выключен». Угол карты здесь
 * не меняется: его выбирают в настройках карты.
 */
final class HudLayoutScreen extends KeyedScreen {
    private static final float ROW_H = 24;
    private static final Anchors.Corner[] ORDER = {Anchors.Corner.TOP_LEFT, Anchors.Corner.TOP_RIGHT, Anchors.Corner.BOTTOM_LEFT, Anchors.Corner.BOTTOM_RIGHT};

    private record Row(Supplier<String> label, List<Kit.Segment> segments, java.util.function.IntSupplier selected, IntConsumer pick) {}

    private final @Nullable Screen parent;
    private final Kit.Hits hits = new Kit.Hits();
    private final Scroller scroll = new Scroller();
    private @Nullable List<String> tooltip;

    HudLayoutScreen(@Nullable Screen parent) {
        super(Component.translatable("ryscore.hud.title"));
        this.parent = parent;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    private static List<Row> rows() {
        List<Row> out = new ArrayList<>();
        List<Kit.Segment> corners = segments();
        for (Anchors.Element e : Anchors.seenElements()) {
            String key = "ryscore.hud.element." + e.name().toLowerCase(java.util.Locale.ROOT);
            out.add(cornerRow(() -> Component.translatable(key).getString(), corners, () -> Anchors.corner(e), i -> Anchors.setCorner(e, ORDER[i])));
        }
        for (Anchors.Widget w : Anchors.widgets()) {
            out.add(cornerRow(() -> w.label().getString(), corners, () -> Anchors.corner(w.id()), i -> Anchors.setCorner(w.id(), ORDER[i])));
        }
        if (Anchors.pointerRow()) {
            Anchors.PointerPlace[] places = Anchors.PointerPlace.values();
            List<Kit.Segment> segs = new ArrayList<>();
            for (Anchors.PointerPlace p : places) {
                segs.add(Kit.Segment.of(Component.translatable("ryscore.hud.pointer." + p.name().toLowerCase(java.util.Locale.ROOT)).getString()));
            }
            out.add(new Row(() -> Component.translatable("ryscore.hud.pointer").getString(), segs, () -> Anchors.pointerPlace().ordinal(),
                i -> Anchors.setPointerPlace(places[i])));
        }
        return out;
    }

    private static Row cornerRow(Supplier<String> label, List<Kit.Segment> corners, Supplier<Anchors.Corner> corner, IntConsumer pick) {
        return new Row(label, corners, () -> {
            Anchors.Corner now = corner.get();
            for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == now) return i;
            return 0;
        }, pick);
    }

    private static List<Kit.Segment> segments() {
        List<Kit.Segment> out = new ArrayList<>();
        for (Anchors.Corner c : ORDER) {
            out.add(Kit.Segment.of(Component.translatable("ryscore.hud.corner." + c.name().toLowerCase(java.util.Locale.ROOT)).getString()));
        }
        return out;
    }

    @Override
    protected boolean onPress(double x, double y, int button) {
        hits.click(x, y, button);
        return true;
    }

    @Override
    protected boolean onScroll(double x, double y, double sx, double sy) {
        scroll.by((float) (-sy * ROW_H * 2));
        return true;
    }

    @Override
    protected void draw(GuiGraphics g, int mx, int my, float partialTick) {
        Theme t = ThemeManager.get();
        hits.clear();
        tooltip = null;
        List<Row> rows = rows();
        float segW = 0;
        for (Row r : rows) segW = Math.max(segW, Kit.segmentedWidth(t, r.segments()));
        int pad = 10, head = 28;
        int w = Math.min(Math.max(360, (int) Math.ceil(segW) + 150 + pad * 2), width - 16);
        int listH = rows.isEmpty() ? 24 : (int) (rows.size() * ROW_H) + 6;
        int h = Math.min(head + 10 + listH + 22 + pad, height - 16);
        int x = (width - w) / 2, y = Math.max(8, (height - h) / 2);
        Draw.rect(g, 0, 0, width, height, t.c("overlay"));
        Draw.shadow(g, x, y, w, h, 8, 0.7f);
        t.panel(g, x, y, w, h);
        header(g, t, x, y, w, mx, my);

        int top = y + head + 10, bottom = y + h - pad - 22;
        if (rows.isEmpty()) {
            Draw.label(g, Component.translatable("ryscore.hud.empty").getString(), x + pad + 2, top + 10, 12.5f, Weight.REGULAR, t.c("text.muted"));
        } else {
            float off = scroll.update(rows.size() * ROW_H + 6 - (bottom - top));
            Draw.scissor(g, x, top, x + w, bottom);
            hits.clip(top, bottom);
            float ry = top + 3 - off;
            for (Row r : rows) {
                if (ry + ROW_H > top && ry < bottom) row(g, t, r, x + pad, ry, w - pad * 2, mx, my);
                ry += ROW_H;
            }
            hits.unclip();
            g.disableScissor();
        }
        // угол карты: элементы его обходят, сам он меняется в настройках карты
        String map = Component.translatable("ryscore.hud.map", Component.translatable("ryscore.hud.corner."
            + Anchors.mapCorner().name().toLowerCase(java.util.Locale.ROOT))).getString();
        float ny = y + h - pad - 8;
        Draw.label(g, Draw.ellipsize(map, w - pad * 2 - 4, 11, Weight.REGULAR), x + pad + 2, ny, 11, Weight.REGULAR, t.c("text.dim"));
        if (tooltip != null) Kit.tooltip(g, t, tooltip, mx, my);
    }

    private void header(GuiGraphics g, Theme t, int x, int y, int w, int mx, int my) {
        float cy = y + 14;
        Draw.round(g, x + 8, cy - 7, 14, 14, 3.5f, t.c("state.ok"));
        Icons.draw(g, Icons.Shape.LAYERS, x + 11, cy - 4, 8, 0xFFFFFFFF);
        Draw.label(g, title.getString(), x + 27, cy, 15, Weight.SEMIBOLD, t.c("text.primary"));
        int cw = 16, cxb = x + w - 8 - cw;
        boolean hot = Kit.over(mx, my, cxb, (int) cy - 8, cw, cw);
        Kit.iconButton(g, t, cxb, (int) cy - 8, cw, hot);
        Draw.cross(g, cxb + 4, (int) cy - 4, hot ? t.c("accent") : t.c("button.fg"));
        hits.add(cxb, (int) cy - 8, cw, cw, b -> onClose());
    }

    private void row(GuiGraphics g, Theme t, Row r, int x, float y, int w, int mx, int my) {
        float cy = y + ROW_H / 2f, segW = Kit.segmentedWidth(t, r.segments());
        float sx = x + w - segW;
        String label = r.label().get();
        float room = sx - x - 10;
        String shown = Draw.ellipsize(label, room, 12.5f, Weight.REGULAR);
        Draw.label(g, shown, x + 2, cy, 12.5f, Weight.REGULAR, t.c("text.primary"));
        if (!shown.equals(label) && Kit.over(mx, my, x, (int) y, (int) room, (int) ROW_H)) tooltip = List.of(label);
        Kit.segmented(g, t, hits, sx, cy - Kit.SEG_H / 2f, Kit.SEG_H, r.segments(), r.selected().getAsInt(), mx, my, r.pick());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
