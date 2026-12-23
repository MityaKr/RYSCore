package works.repka.ryscore.world;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

/** 1.30: где стоит указатель: место в кадре, сбоку, сверху, за спиной, без скачков; обход занятых углов. */
class PointerSpotTest {
    private static final float W = 640, H = 360;

    /** Точка относительно камеры, которая смотрит вдоль -z: x вправо, y вверх. */
    private static PointerSpot aim(PointerSpot spot, float x, float y, float z) {
        Vector4f v = new Matrix4f().perspective((float) Math.toRadians(70), W / H, 0.05f, 512).transform(new Vector4f(x, y, z, 1));
        spot.aim(v.x, v.y, v.w, W, H, 6, 20, 6, 60);
        return spot;
    }

    @Test
    void aheadStandsOnThePlace() {
        PointerSpot s = aim(new PointerSpot(), 0, 0, -20);
        assertTrue(s.inView);
        assertEquals(W / 2, s.x, 0.01);
        assertEquals(H / 2, s.y, 0.01);
    }

    @Test
    void sidesAndTop() {
        PointerSpot right = aim(new PointerSpot(), 50, 0, -5);
        assertFalse(right.inView);
        assertEquals(W - 6, right.x, 0.01);
        assertEquals(0, right.angle, 5);
        PointerSpot left = aim(new PointerSpot(), -50, 0, -5);
        assertEquals(6, left.x, 0.01);
        assertEquals(180, Math.abs(left.angle), 5);
        PointerSpot up = aim(new PointerSpot(), 0, 60, -5);
        assertEquals(20, up.y, 0.01);
        assertEquals(-90, up.angle, 1);
    }

    @Test
    void behindGoesToASideNotUnderTheFeet() {
        for (float y : new float[] {-30, 0, 30}) {
            PointerSpot right = aim(new PointerSpot(), 5, y, 20);
            assertFalse(right.inView);
            assertEquals(W - 6, right.x, 0.01, "y " + y);
            PointerSpot left = aim(new PointerSpot(), -5, y, 20);
            assertEquals(6, left.x, 0.01, "y " + y);
        }
    }

    @Test
    void noFlickerRightBehind() {
        PointerSpot s = aim(new PointerSpot(), 5, 0, 20);
        assertEquals(W - 6, s.x, 0.01);
        assertEquals(W - 6, aim(s, -0.5f, 0, 20).x, 0.01, "чуть за середину: сторона прежняя");
        assertEquals(6, aim(s, -10, 0, 20).x, 0.01);
        assertEquals(6, aim(s, 0.5f, 0, 20).x, 0.01);
    }

    @Test
    void avoidsBusyCorners() {
        float[] chip = {6, 30, 100, 13};
        PointerSpot.avoid(chip, 0, 0, 130, 90, true, 3);
        assertArrayEquals(new float[] {6, 93, 100, 13}, chip);
        PointerSpot.avoid(chip, 0, 200, 130, 160, false, 3);
        assertEquals(93, chip[1], "зона внизу не задета");
        float[] low = {6, 280, 100, 13};
        PointerSpot.avoid(low, 0, 270, 130, 90, false, 3);
        assertEquals(254, low[1]);
    }
}
