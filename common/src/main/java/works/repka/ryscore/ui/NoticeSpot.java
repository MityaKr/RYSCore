package works.repka.ryscore.ui;

import java.util.function.DoubleUnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * Где встаёт уведомление, пока открыто окно семьи (1.33): чистый расчёт без игры, под JUnit. Всё в единицах GUI игры.
 *
 * <p>Порядок: сбоку от окна (сначала сторона, которую выбрал игрок), полоса над окном, полоса под ним, место, которое окно
 * назвало само ({@link ScaledScreen#noticeArea()}), и только если нигде не помещается, поверх середины шапки: боковые
 * панели окна не закрываются никогда. При выборе «по центру» полосы идут раньше боков.
 */
final class NoticeSpot {
    /** Сбоку колонкой, над окном и под ним рядом, внутри окна на названном месте, поверх середины шапки. */
    enum Kind {
        RIGHT, LEFT, ABOVE, BELOW, AREA, OVER;

        /** Полоса низкая: карточки стоят в ней рядом, а не друг под другом. */
        boolean row() {
            return this == ABOVE || this == BELOW;
        }
    }

    record Box(float x, float y, float w, float h) {
        float right() {
            return x + w;
        }

        float bottom() {
            return y + h;
        }

        Box union(Box o) {
            float x0 = Math.min(x, o.x), y0 = Math.min(y, o.y);
            return new Box(x0, y0, Math.max(right(), o.right()) - x0, Math.max(bottom(), o.bottom()) - y0);
        }
    }

    /**
     * Что известно о кадре: выбор игрока, размер экрана, рамка окна, место от окна, верх колонок справа, слева и посередине,
     * масштаб и тема (от них зависят размеры карточки, и посчитанное место живёт, пока ничего из этого не поменялось).
     */
    record View(Notices.Place place, float screenW, float screenH, Box frame, @Nullable Box area, float topRight, float topLeft, float topCenter,
                double pixels, String theme) {}

    /** Место: полоса {@code left…right} по ширине, верх стопки и ширина карточки. */
    record Spot(Kind kind, float left, float right, float top, float width) {}

    private NoticeSpot() {}

    /**
     * @param full     ширина целой карточки
     * @param min      уже этого карточка не сужается
     * @param heightAt высота карточки при такой ширине
     */
    static Spot of(View v, float full, float min, DoubleUnaryOperator heightAt) {
        Box f = v.frame();
        boolean center = v.place() == Notices.Place.CENTER;
        if (center) {
            Spot strip = strip(v, full, heightAt);
            if (strip != null) return strip;
        }
        boolean leftFirst = v.place() == Notices.Place.LEFT;
        for (int i = 0; i < 2; i++) {
            boolean left = leftFirst == (i == 0);
            float room = side(v.screenW(), f, left);
            if (room < min) continue;
            float w = Math.min(room, full);
            return left ? new Spot(Kind.LEFT, 0, room, v.topLeft(), w) : new Spot(Kind.RIGHT, v.screenW() - room, v.screenW(), v.topRight(), w);
        }
        if (!center) {
            Spot strip = strip(v, full, heightAt);
            if (strip != null) return strip;
        }
        Box a = v.area();
        if (a != null) {
            float w = Math.min(a.w(), full);
            if (w >= min && heightAt.applyAsDouble(w) <= a.h()) return new Spot(Kind.AREA, a.x(), a.right(), a.y(), w);
        }
        return new Spot(Kind.OVER, 0, v.screenW(), 0, full);
    }

    private static @Nullable Spot strip(View v, float full, DoubleUnaryOperator heightAt) {
        if (full > v.screenW()) return null;
        Box f = v.frame();
        double h = heightAt.applyAsDouble(full);
        float top = v.place() == Notices.Place.CENTER ? v.topCenter() : 0;
        if (top + h + NoticePlace.GAP <= f.y()) return new Spot(Kind.ABOVE, f.x(), f.right(), top, full);
        float below = f.bottom() + NoticePlace.GAP;
        return below + h <= v.screenH() ? new Spot(Kind.BELOW, f.x(), f.right(), below, full) : null;
    }

    /** Сколько свободно сбоку от окна. */
    private static float side(float screenW, Box frame, boolean left) {
        return (left ? frame.x() : screenW - frame.right()) - NoticePlace.GAP;
    }

    /** Окно во весь экран: ни справа, ни слева не встаёт даже самая узкая карточка. Чужие уведомления тогда ждут. */
    static boolean full(float screenW, Box frame, float min) {
        return Math.max(side(screenW, frame, true), side(screenW, frame, false)) < min;
    }

    /** Левый край карточки шириной {@code w}. {@code before} — ширины карточек, которые стоят в той же полосе раньше неё. */
    static float x(Spot s, Notices.Place place, float screenW, float w, float... before) {
        float x = switch (s.kind()) {
            case RIGHT -> s.right() - w;
            case LEFT -> s.left();
            case OVER -> (s.left() + s.right() - w) / 2f;
            case ABOVE, BELOW, AREA -> switch (place) {
                case RIGHT -> s.right() - w;
                case LEFT -> s.left();
                case CENTER -> (s.left() + s.right() - w) / 2f;
            };
        };
        if (s.kind().row()) {
            for (float b : before) x += place == Notices.Place.RIGHT ? -(b + NoticePlace.GAP) : b + NoticePlace.GAP;
        }
        return Math.round(Math.max(0, Math.min(x, screenW - w)));
    }
}
