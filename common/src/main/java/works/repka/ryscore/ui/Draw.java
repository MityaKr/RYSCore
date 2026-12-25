package works.repka.ryscore.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import works.repka.ryscore.theme.ThemeManager;

/**
 * Примитивы отрисовки. Скруглённые фигуры рисуются в пикселях экрана, а не GUI,
 * поэтому углы остаются гладкими при любом GUI Scale.
 */
public final class Draw {
    private Draw() {}

    /** Пикселей экрана в единице: внутри {@link UiScale#render} это масштаб интерфейса. */
    private static double scaleOverride;

    public static double scale() {
        return scaleOverride > 0 ? scaleOverride : guiScale();
    }

    /** Пикселей в единице GUI игры; на холсте ({@code scene.Canvas}, 1.28) единица равна пикселю холста. */
    private static double guiScale() {
        return works.repka.ryscore.scene.Canvas.active() != null ? 1.0 : Minecraft.getInstance().getWindow().getGuiScale();
    }

    /**
     * Пикселей экрана в единице с учётом масштаба текущей матрицы: карта с зумом, уменьшенный предпросмотр.
     * Фигуры, текст и значки растрируются под этот размер и остаются чёткими при любом масштабе.
     */
    public static double scale(GuiGraphics g) {
        org.joml.Matrix4f m = g.pose().last().pose();
        double k = Math.sqrt(m.m00() * (double) m.m00() + m.m01() * (double) m.m01());
        double plain = scale();
        if (k < 1e-6) return plain;
        double s = guiScale() * k;
        return Math.abs(s - plain) < 1e-4 ? plain : s;
    }

    static double pushScale(double pixels) {
        double saved = scaleOverride;
        scaleOverride = pixels;
        return saved;
    }

    static void popScale(double saved) {
        scaleOverride = saved;
    }

    /** Область обрезки в единицах холста. Закрывается {@code g.disableScissor()}. */
    public static void scissor(GuiGraphics g, int minX, int minY, int maxX, int maxY) {
        if (g instanceof ScaledGraphics scaled) scaled.scissorUi(minX, minY, maxX, maxY);
        else g.enableScissor(minX, minY, maxX, maxY);
    }

    /** Рисует чужим кодом: если он забыл закрыть свои {@code pushPose}, матрица окна всё равно вернётся на место. */
    public static void isolated(GuiGraphics g, Runnable foreign) {
        // чужой код может рисовать мимо GuiGraphics: наше накопленное должно лечь раньше
        Batch.flush();
        com.mojang.blaze3d.vertex.PoseStack.Pose saved = g.pose().last();
        try {
            foreign.run();
        } finally {
            while (g.pose().last() != saved && !g.pose().clear()) g.pose().popPose();
        }
    }

    public static int alpha(int argb, float mul) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, mul)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    public static int mix(int a, int b, float t) {
        int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
            | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    public static void rect(GuiGraphics g, int x, int y, int w, int h, int argb) {
        if ((argb >>> 24) == 0 || w <= 0 || h <= 0) return;
        if (!Batch.active()) {
            g.fill(x, y, x + w, y + h, argb);
            return;
        }
        // заливка идёт той же пачкой, что фигуры и текст: белый участок атласа, выборка из центра
        Atlas.Region white = Atlas.white();
        float u = white.u(1.5f), v = white.v(1.5f);
        Batch.quad(g, g.pose().last().pose(), x, y, x + w, y + h, u, v, u, v, argb, white.page());
    }

    /** Мельче этого панель окна не бывает: кнопки и строки в рамку окна не идут. */
    private static final float PANEL_MIN = 60;

    /**
     * Говорит ядру, что здесь стоит часть окна семьи (1.33): уведомления встают мимо неё. Панели, нарисованные через
     * {@link #round}, {@link #roundBox}, {@link #bevel} и примитивы темы, ядро замечает само; звать нужно, только если окно
     * нарисовано иначе (картинкой, заливкой {@link #rect}).
     */
    public static void framed(GuiGraphics g, float x, float y, float w, float h) {
        if (w >= PANEL_MIN && h >= PANEL_MIN && g instanceof ScaledGraphics s) s.boxed(x, y, w, h);
    }

    /** Скруглённый прямоугольник. Координаты и радиус в единицах GUI. */
    public static void round(GuiGraphics g, float x, float y, float w, float h, float radius, int argb) {
        if ((argb >>> 24) == 0 || w <= 0 || h <= 0) return;
        if ((argb >>> 24) >= 0x40) framed(g, x, y, w, h);
        if (radius <= 0.01f) {
            rect(g, Math.round(x), Math.round(y), Math.round(w), Math.round(h), argb);
            return;
        }
        double s = scale(g);
        int px = (int) Math.round(x * s), py = (int) Math.round(y * s);
        int pw = (int) Math.round((x + w) * s) - px, ph = (int) Math.round((y + h) * s) - py;
        int r = (int) Math.round(radius * s);
        if (pw <= 0 || ph <= 0) return;
        begin(g, s);
        Shapes.draw(g, ShapeRaster.round(pw, ph, r), px, py, pw, ph, argb);
        end(g);
    }

    /** Рамка скруглённого прямоугольника толщиной в один пиксель GUI (не меньше одного пикселя экрана). */
    public static void roundBorder(GuiGraphics g, float x, float y, float w, float h, float radius, int argb) {
        roundBorder(g, x, y, w, h, radius, argb, 0.5f);
    }

    public static void roundBorder(GuiGraphics g, float x, float y, float w, float h, float radius, int argb, float thickness) {
        if ((argb >>> 24) == 0 || w <= 0 || h <= 0) return;
        double s = scale(g);
        int px = (int) Math.round(x * s), py = (int) Math.round(y * s);
        int pw = (int) Math.round((x + w) * s) - px, ph = (int) Math.round((y + h) * s) - py;
        int r = (int) Math.round(radius * s);
        int t = Math.max(1, (int) Math.round(thickness * s));
        if (pw <= 0 || ph <= 0) return;
        begin(g, s);
        Shapes.draw(g, ShapeRaster.ring(pw, ph, r, t), px, py, pw, ph, argb);
        end(g);
    }

    /** Заливка с рамкой за один вызов. */
    /** Значок «?» размером 10×10: подсказка по синтаксису при наведении. */
    public static void question(GuiGraphics g, int x, int y, int color) {
        roundBorder(g, x, y, 10, 10, 5f, color);
        // по центру кружка по ширине самого знака: у шрифта темы и шрифта игры она разная
        float w = labelWidth("?", 11.5f, Type.Weight.MEDIUM);
        label(g, "?", x + (10 - w) / 2f, y + 5f, 11.5f, Type.Weight.MEDIUM, color);
    }

    /** Значок «i» любого размера в единицах GUI (1.9.1): кружок и знак по сетке 24 из макетов, обводка 2 из 24. */
    public static void info(GuiGraphics g, float x, float y, float size, int color) {
        float t = Math.max(size / 12f, (float) (1 / scale(g)));
        roundBorder(g, x, y, size, size, size / 2f, color, t);
        float cx = x + size / 2f;
        round(g, cx - t * 0.6f, y + size / 3f - t * 0.6f, t * 1.2f, t * 1.2f, t * 0.6f, color);
        round(g, cx - t / 2f, y + size * 0.45f, t, size * 0.25f, 0.02f, color);
    }

    /** Значок «i» размером 10×10: рядом с ним живёт подсказка при наведении. */
    public static void info(GuiGraphics g, int x, int y, int color) {
        roundBorder(g, x, y, 10, 10, 5f, color);
        rect(g, x + 4, y + 2, 2, 2, color);
        rect(g, x + 4, y + 5, 2, 3, color);
    }

    public static void roundBox(GuiGraphics g, float x, float y, float w, float h, float radius, int fill, int border) {
        round(g, x, y, w, h, radius, fill);
        roundBorder(g, x, y, w, h, radius, border);
    }

    /** Мягкая тень под панелью: 28 скруглённых слоёв, собранных в одну заготовку. */
    public static void shadow(GuiGraphics g, float x, float y, float w, float h, float radius, float strength) {
        if (strength <= 0) return;
        // как box-shadow: 0 30px 80px rgba(0,0,0,.55) в макете, при strength 1
        int layers = 28;
        float spread = 20f * strength, offset = 15f * strength;
        int layerAlpha = alpha(0xFF000000, 0.55f * Math.min(1f, strength + 0.15f) / layers) >>> 24;
        if (layerAlpha == 0) return;
        double s = scale(g);
        int[] boxes = new int[layers * 5];
        int n = 0;
        for (int i = 0; i < layers; i++) {
            float t = (i + 0.5f) / layers;
            float e = (t * 2f - 1f) * spread;
            float r = Math.max(0.5f, radius + e);
            if (w + e * 2 <= 0 || h + e * 2 <= 0) continue;
            float bx = x - e, by = y - e + offset, bw = w + e * 2, bh = h + e * 2;
            int px = (int) Math.round(bx * s), py = (int) Math.round(by * s);
            int pw = (int) Math.round((bx + bw) * s) - px, ph = (int) Math.round((by + bh) * s) - py;
            if (pw <= 0 || ph <= 0) continue;
            boxes[n++] = px;
            boxes[n++] = py;
            boxes[n++] = pw;
            boxes[n++] = ph;
            boxes[n++] = (int) Math.round(r * s);
        }
        if (n == 0) return;
        int[] area = new int[4];
        ShapeRaster.Plan plan = ShapeRaster.layered(java.util.Arrays.copyOf(boxes, n), layerAlpha, area);
        begin(g, s);
        Shapes.draw(g, plan, area[0], area[1], area[2], area[3], 0xFF000000);
        end(g);
    }

    // --- линии: всё в единицах текущей матрицы, края сглажены, квады уходят в общую пачку ---

    /** Отрезок под любым углом толщиной {@code width} (единицы текущей матрицы), со сглаженным краем. */
    public static void line(GuiGraphics g, float x0, float y0, float x1, float y1, float width, int argb) {
        Lines.line(g, x0, y0, x1, y1, width, argb);
    }

    /**
     * Много отдельных отрезков одного цвета за вызов: по четыре числа на отрезок (x0, y0, x1, y1) в {@code xy}.
     * Для карт и графов: тысячи отрезков ложатся в пачку без лишних сбросов.
     */
    public static void lines(GuiGraphics g, float[] xy, int segments, float width, int argb) {
        Lines.lines(g, xy, segments, width, argb, null);
    }

    /** То же с цветом на каждый отрезок: {@code colors[i]} для отрезка {@code i}. */
    public static void lines(GuiGraphics g, float[] xy, int[] colors, int segments, float width) {
        Lines.lines(g, xy, segments, width, 0, colors);
    }

    /** Пунктир: штрих {@code dash} и промежуток {@code gap} в единицах, первый штрих от начала линии. */
    public static void dashed(GuiGraphics g, float x0, float y0, float x1, float y1, float width, float dash, float gap, int argb) {
        Lines.dashed(g, x0, y0, x1, y1, width, dash, gap, 0, argb);
    }

    /** Пунктир со сдвигом узора {@code phase} вдоль линии: бегущие штрихи, общий узор у соседних отрезков. */
    public static void dashed(GuiGraphics g, float x0, float y0, float x1, float y1, float width, float dash, float gap, float phase, int argb) {
        Lines.dashed(g, x0, y0, x1, y1, width, dash, gap, phase, argb);
    }

    /**
     * Ломаная толщиной {@code width}: по два числа на точку в {@code xy}, {@code points} точек.
     * Стыки острые со срезом у очень острых углов, без зазоров и двойной прозрачности. {@code closed} замыкает контур.
     */
    public static void polyline(GuiGraphics g, float[] xy, int points, boolean closed, float width, int argb) {
        Lines.polyline(g, xy, points, closed, width, argb);
    }

    /**
     * Дуга по средней линии радиуса {@code radius}. Углы в градусах от оси x, положительные идут по часовой стрелке
     * (ось y вниз, как на экране). Число отрезков подбирается по размеру в пикселях экрана.
     */
    public static void arc(GuiGraphics g, float cx, float cy, float radius, float startDeg, float sweepDeg, float width, int argb) {
        Lines.arc(g, cx, cy, radius, startDeg, sweepDeg, width, argb);
    }

    /**
     * Кольцо любой толщины: внешний радиус {@code radius}, толщина внутрь {@code thickness}.
     * Толщина не меньше радиуса даёт сглаженный круг. Для орбит, обводки вехи, кольца прогресса.
     */
    public static void ring(GuiGraphics g, float cx, float cy, float radius, float thickness, int argb) {
        Lines.ring(g, cx, cy, radius, thickness, argb);
    }

    /** Сглаженный круг радиуса {@code radius}: узел карты любого размера. */
    public static void disc(GuiGraphics g, float cx, float cy, float radius, int argb) {
        Lines.ring(g, cx, cy, radius, radius, argb);
    }

    /** Ванильный бевель: светлая кромка сверху-слева, тёмная снизу-справа. Для слотов передаётся inset = true. */
    public static void bevel(GuiGraphics g, int x, int y, int w, int h, int fill, int light, int dark, int t, boolean inset) {
        int tl = inset ? dark : light;
        int br = inset ? light : dark;
        framed(g, x, y, w, h);
        rect(g, x, y, w, h, fill);
        rect(g, x, y, w - t, t, tl);
        rect(g, x, y, t, h - t, tl);
        rect(g, x + t, y + h - t, w - t, t, br);
        rect(g, x + w - t, y + t, t, h - t, br);
    }

    /**
     * Фаска в дробных единицах GUI (1.9.1): края прилипают к пикселям экрана, так что фаска в полединицы не размывается.
     * {@code inset} меняет светлый и тёмный край местами: вдавленная плашка вместо выпуклой.
     */
    public static void bevel(GuiGraphics g, float x, float y, float w, float h, int fill, int light, int dark, float t, boolean inset) {
        if (w <= 0 || h <= 0) return;
        framed(g, x, y, w, h);
        double s = scale(g);
        float x0 = snap(x, s), y0 = snap(y, s), x1 = snap(x + w, s), y1 = snap(y + h, s);
        float tt = Math.max((float) (1 / s), snap(t, s));
        int tl = inset ? dark : light;
        int br = inset ? light : dark;
        fill(g, x0, y0, x1, y1, fill);
        fill(g, x0, y0, x1 - tt, y0 + tt, tl);
        fill(g, x0, y0 + tt, x0 + tt, y1 - tt, tl);
        fill(g, x0 + tt, y1 - tt, x1, y1, br);
        fill(g, x1 - tt, y0, x1, y1 - tt, br);
    }

    private static float snap(float v, double s) {
        return (float) (Math.round(v * s) / s);
    }

    /** Заливка прямоугольника в дробных единицах той же пачкой, что {@link #rect}. */
    private static void fill(GuiGraphics g, float x0, float y0, float x1, float y1, int argb) {
        if ((argb >>> 24) == 0 || x1 <= x0 || y1 <= y0) return;
        if (!Batch.active()) {
            g.fill(Math.round(x0), Math.round(y0), Math.round(x1), Math.round(y1), argb);
            return;
        }
        Atlas.Region white = Atlas.white();
        float u = white.u(1.5f), v = white.v(1.5f);
        Batch.quad(g, g.pose().last().pose(), x0, y0, x1, y1, u, v, u, v, argb, white.page());
    }

    /** Кегль обычного текста в шрифте темы: близок по величине к шрифту игры, чтобы старые раскладки не сломались. */
    private static final float DEFAULT_PX = 15.3f;

    private static boolean useType() {
        return ThemeManager.get().usesType() && Type.available();
    }

    public static void text(GuiGraphics g, String s, int x, int y, int argb) {
        if (useType()) {
            Type.draw(g, s, x, y + 3.5f, DEFAULT_PX, Type.Weight.REGULAR, argb);
            return;
        }
        g.drawString(Minecraft.getInstance().font, s, x, y, argb, false);
    }

    public static void text(GuiGraphics g, Component s, int x, int y, int argb) {
        if (useType()) {
            Type.draw(g, s.getString(), x, y + 3.5f, DEFAULT_PX, Type.Weight.REGULAR, argb);
            return;
        }
        g.drawString(Minecraft.getInstance().font, s, x, y, argb, false);
    }

    public static void textCentered(GuiGraphics g, String s, int cx, int y, int argb) {
        if (useType()) {
            Type.draw(g, s, cx - width(s) / 2f, y + 3.5f, DEFAULT_PX, Type.Weight.REGULAR, argb);
            return;
        }
        Font font = Minecraft.getInstance().font;
        g.drawString(font, s, cx - font.width(s) / 2, y, argb, false);
    }

    /** Текст по макету: кегль в пикселях макета, y это вертикальная середина строки. */
    public static void label(GuiGraphics g, String s, float x, float centerY, float designPx, Type.Weight weight, int argb) {
        if (useType()) {
            Type.draw(g, s, x, centerY, designPx, weight, argb);
            return;
        }
        float k = designPx / 16f;
        g.pose().pushPose();
        g.pose().translate(x, centerY - 3.5f * k, 0);
        g.pose().scale(k, k, 1f);
        g.drawString(Minecraft.getInstance().font, s, 0, 0, argb, false);
        g.pose().popPose();
    }

    /** Текст по макету с межбуквенным интервалом в единицах GUI (подписи капсом): одна строка — один вызов. */
    public static void label(GuiGraphics g, String s, float x, float centerY, float designPx, Type.Weight weight, int argb, float tracking) {
        if (useType()) {
            Type.draw(g, s, x, centerY, designPx, weight, argb, tracking);
            return;
        }
        float pen = x;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            String ch = Character.toString(cp);
            label(g, ch, pen, centerY, designPx, weight, argb);
            pen += labelWidth(ch, designPx, weight) + tracking;
        }
    }

    /** Ширина текста по макету с межбуквенным интервалом. */
    public static float labelWidth(String s, float designPx, Type.Weight weight, float tracking) {
        if (useType()) return Type.width(s, designPx, weight, tracking);
        int n = s.codePointCount(0, s.length());
        return labelWidth(s, designPx, weight) + (n > 1 ? tracking * (n - 1) : 0);
    }

    /** Ширина в единицах GUI текста по макету. */
    public static float labelWidth(String s, float designPx, Type.Weight weight) {
        if (useType()) return Type.width(s, designPx, weight);
        return Minecraft.getInstance().font.width(s) * designPx / 16f;
    }

    /** Ширина обычного текста в шрифте темы. */
    public static int width(String s) {
        if (useType()) return (int) Math.ceil(Type.width(s, DEFAULT_PX, Type.Weight.REGULAR));
        return Minecraft.getInstance().font.width(s);
    }

    public static int width(Component s) {
        return width(s.getString());
    }

    /** Ширина текста, нарисованного через {@link #textScaled}. */
    public static float widthScaled(String s, float scale) {
        if (useType()) return Type.width(s, DEFAULT_PX * scale, Type.Weight.REGULAR);
        return Minecraft.getInstance().font.width(s) * scale;
    }

    /** Перенос текста по словам под ширину в единицах GUI. Ширина строки копится по словам, без перемера. */
    public static java.util.List<String> wrap(String text, int maxWidth) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        float lineW = 0, space = rawWidth(" ");
        for (String word : text.split(" ")) {
            float wordW = rawWidth(word);
            if (line.length() > 0 && Math.ceil(lineW + space + wordW) > maxWidth) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
                lineW = wordW;
            } else {
                if (line.length() > 0) {
                    line.append(' ');
                    lineW += space;
                }
                line.append(word);
                lineW += wordW;
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    /** Ширина обычного текста без округления: суммы по словам совпадают с шириной всей строки. */
    private static float rawWidth(String s) {
        if (useType()) return Type.width(s, DEFAULT_PX, Type.Weight.REGULAR);
        return Minecraft.getInstance().font.width(s);
    }

    /** Текст, уменьшенный в scale раз (для подписей и бейджей). */
    public static void textScaled(GuiGraphics g, String s, float x, float y, float scale, int argb) {
        if (useType()) {
            Type.draw(g, s, x, y + 3.5f * scale, DEFAULT_PX * scale, Type.Weight.REGULAR, argb);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(Minecraft.getInstance().font, s, 0, 0, argb, false);
        g.pose().popPose();
    }

    public static String ellipsize(String s, int maxWidth) {
        if (useType()) return ellipsize(s, maxWidth, DEFAULT_PX, Type.Weight.REGULAR);
        Font font = Minecraft.getInstance().font;
        if (font.width(s) <= maxWidth) return s;
        return font.plainSubstrByWidth(s, Math.max(0, maxWidth - font.width("…"))) + "…";
    }

    /**
     * Перенос текста по макету: не больше {@code maxLines} строк, остаток обрезается многоточием.
     * Ширина строки копится по словам; заголовочное начертание зависит от всей строки, поэтому его строки меряются целиком.
     */
    public static java.util.List<String> wrapLabel(String text, float maxWidth, float designPx, Type.Weight weight, int maxLines) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        boolean additive = weight != Type.Weight.DISPLAY;
        float lineW = 0, space = additive ? labelWidth(" ", designPx, weight) : 0;
        for (int i = 0; i < words.length; i++) {
            float wordW = additive ? labelWidth(words[i], designPx, weight) : 0;
            boolean overflow;
            if (line.length() == 0) overflow = false;
            else if (additive) overflow = lineW + space + wordW > maxWidth;
            else overflow = labelWidth(line + " " + words[i], designPx, weight) > maxWidth;
            if (overflow) {
                if (lines.size() == maxLines - 1) {
                    StringBuilder rest = new StringBuilder(line);
                    for (int k = i; k < words.length; k++) rest.append(' ').append(words[k]);
                    lines.add(ellipsize(rest.toString(), maxWidth, designPx, weight));
                    return lines;
                }
                lines.add(line.toString());
                line.setLength(0);
                line.append(words[i]);
                lineW = wordW;
            } else {
                if (line.length() > 0) {
                    line.append(' ');
                    lineW += space;
                }
                line.append(words[i]);
                lineW += wordW;
            }
        }
        if (line.length() > 0) lines.add(ellipsize(line.toString(), maxWidth, designPx, weight));
        return lines;
    }

    /** Обрезка под ширину текста по макету. */
    public static String ellipsize(String s, float maxWidth, float designPx, Type.Weight weight) {
        if (labelWidth(s, designPx, weight) <= maxWidth) return s;
        if (!useType()) {
            Font font = Minecraft.getInstance().font;
            float k = designPx / 16f;
            return font.plainSubstrByWidth(s, Math.max(0, (int) ((maxWidth - labelWidth("…", designPx, weight)) / k))) + "…";
        }
        // обрезанная строка рисуется тем же начертанием, что и многоточие с ней: меряем одним начертанием, по символу
        Type.Weight resolved = Type.resolved(s + "…", weight);
        float room = maxWidth - Type.advance('…', designPx, resolved);
        int end = 0;
        float w = 0;
        while (end < s.length()) {
            int cp = s.codePointAt(end);
            float a = Type.advance(cp, designPx, resolved);
            if (w + a > room) break;
            w += a;
            end += Character.charCount(cp);
        }
        return s.substring(0, end) + "…";
    }

    /** Стрелка вправо: используется в рецептах и кнопках. */
    public static void arrow(GuiGraphics g, int x, int y, int w, int argb) {
        int mid = y + 4;
        rect(g, x, mid, w - 4, 2, argb);
        for (int i = 0; i < 5; i++) {
            rect(g, x + w - 5 + i, mid - 4 + i, 1, 10 - i * 2, argb);
        }
    }

    /** Лупа 9×9 для полей поиска. */
    public static void magnifier(GuiGraphics g, int x, int y, int color) {
        if (useType()) {
            Icons.draw(g, Icons.Shape.MAGNIFIER, x, y, 8f, color);
            return;
        }
        roundBorder(g, x, y, 7, 7, 3.5f, color, 1f);
        for (int i = 0; i < 3; i++) rect(g, x + 6 + i, y + 6 + i, 1, 1, color);
    }

    /** Крестик 7×7 «закрыть». */
    public static void cross(GuiGraphics g, int x, int y, int color) {
        if (useType()) {
            Icons.draw(g, Icons.Shape.CROSS, x, y, 7.5f, color);
            return;
        }
        for (int i = 0; i < 7; i++) {
            rect(g, x + i, y + i, 1, 1, color);
            rect(g, x + 6 - i, y + i, 1, 1, color);
        }
    }

    /** Звезда 9×9: закладка. Пустая рисуется контуром. */
    public static void star(GuiGraphics g, int x, int y, boolean filled, int color) {
        if (useType()) {
            Icons.draw(g, Icons.Shape.STAR, x, y, 8f, color);
            return;
        }
        final String[] shape = {"....#....", "....#....", "...#.#...", "####.####", ".#.....#.", "..#...#..", "..#.#.#..", ".#.#.#.#.", ".##...##."};
        final String[] solid = {"....#....", "....#....", "...###...", "#########", ".#######.", "..#####..", "..#####..", ".###.###.", ".##...##."};
        String[] rows = filled ? solid : shape;
        for (int row = 0; row < rows.length; row++) {
            for (int col = 0; col < 9; col++) {
                if (rows[row].charAt(col) == '#') rect(g, x + col, y + row, 1, 1, color);
            }
        }
    }

    /** Круглая точка статуса. */
    public static void dot(GuiGraphics g, int x, int y, int size, int color) {
        round(g, x, y, size, size, size / 2f, color);
    }

    /** Замок 7×8: дужка и корпус. */
    public static void lock(GuiGraphics g, int x, int y, int argb) {
        rect(g, x + 1, y, 1, 4, argb);
        rect(g, x + 5, y, 1, 4, argb);
        rect(g, x + 2, y - 1, 3, 1, argb);
        rect(g, x, y + 3, 7, 5, argb);
        rect(g, x + 3, y + 5, 1, 2, 0xC0000000);
    }

    public static void chevron(GuiGraphics g, int x, int y, boolean right, int argb) {
        for (int i = 0; i < 4; i++) {
            int px = right ? x + i : x + 3 - i;
            rect(g, px, y + i, 1, 1, argb);
            rect(g, px, y + 6 - i, 1, 1, argb);
        }
    }

    private static void begin(GuiGraphics g, double s) {
        g.pose().pushPose();
        float inv = (float) (1.0 / s);
        g.pose().scale(inv, inv, 1f);
    }

    private static void end(GuiGraphics g) {
        g.pose().popPose();
    }
}
