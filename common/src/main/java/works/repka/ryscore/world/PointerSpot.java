package works.repka.ryscore.world;

/**
 * Куда встаёт указатель ({@link PointerHud}): чистая геометрия без игры, проверяется модульными тестами. На входе точка в
 * пространстве отсечения (после матрицы проекции и камеры), на выходе место в единицах интерфейса и угол стрелки.
 */
final class PointerSpot {
    /** Место на экране: сама точка, если она видна, иначе точка на границе безопасной области. */
    float x, y;
    /** Угол стрелки в градусах, по часовой от направления вправо. */
    float angle;
    boolean inView;
    /** Сторона, на которой указатель стоял, когда место было за спиной: -1 слева, 1 справа, 0 ещё не было. */
    private int side;

    /** Насколько далеко от «ровно за спиной» надо повернуться, чтобы метка перескочила на другую сторону. */
    private static final float FLIP = 0.12f;

    /**
     * @param cx,cy,cw точка в пространстве отсечения; {@code cw} не больше нуля: место за спиной
     * @param w,h      экран в единицах интерфейса
     * @param left,top,right,bottom отступы безопасной области от краёв
     */
    void aim(float cx, float cy, float cw, float w, float h, float left, float top, float right, float bottom) {
        float x0 = left, y0 = top, x1 = Math.max(left + 1, w - right), y1 = Math.max(top + 1, h - bottom);
        boolean front = cw > 0.05f;
        if (front) {
            float sx = (cx / cw * 0.5f + 0.5f) * w, sy = (0.5f - cy / cw * 0.5f) * h;
            if (sx >= x0 && sx <= x1 && sy >= y0 && sy <= y1) {
                x = sx;
                y = sy;
                angle = 90;
                inView = true;
                side = 0;
                return;
            }
        }
        inView = false;
        // направление от прицела; у точки за спиной знак x в пространстве отсечения тот же, что у поворота к ней
        float dx = cx * w, dy = -cy * h;
        if (!front) {
            float len = Math.max(1e-6f, (float) Math.sqrt(dx * dx + dy * dy + cw * cw * w * w));
            int now = dx >= 0 ? 1 : -1;
            if (side == 0 || Math.abs(dx) / len > FLIP) side = now;
            // за спину ведёт поворот вбок: метка стоит на левом или правом краю, а не под ногами
            dx = side * Math.max(Math.abs(dx), Math.max(1e-3f, 2.5f * Math.abs(dy) * w / h));
        } else {
            side = 0;
        }
        if (Math.abs(dx) < 1e-6f && Math.abs(dy) < 1e-6f) dx = 1;
        float ox = (x0 + x1) / 2f, oy = (y0 + y1) / 2f;
        float tx = dx == 0 ? Float.MAX_VALUE : (x1 - x0) / 2f / Math.abs(dx);
        float ty = dy == 0 ? Float.MAX_VALUE : (y1 - y0) / 2f / Math.abs(dy);
        float t = Math.min(tx, ty);
        x = ox + dx * t;
        y = oy + dy * t;
        angle = (float) Math.toDegrees(Math.atan2(dy, dx));
    }

    /**
     * Сдвигает прямоугольник метки {@code {x, y, w, h}} из занятой зоны по вертикали, к середине экрана: зона в углу, метка у
     * края проходит под ней (сверху) или над ней (снизу).
     */
    static void avoid(float[] chip, float zx, float zy, float zw, float zh, boolean topZone, float gap) {
        if (zw <= 0 || zh <= 0) return;
        boolean hit = chip[0] < zx + zw && chip[0] + chip[2] > zx && chip[1] < zy + zh && chip[1] + chip[3] > zy;
        if (hit) chip[1] = topZone ? zy + zh + gap : zy - gap - chip[3];
    }
}
