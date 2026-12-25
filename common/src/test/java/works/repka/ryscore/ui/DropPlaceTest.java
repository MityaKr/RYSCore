package works.repka.ryscore.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** 1.33: раскрытый список по самой длинной строке и не шире окна. */
class DropPlaceTest {
    @Test
    void widthFollowsTheLongestLine() {
        assertEquals(120, DropPlace.width(120, 60, 90.2f, 4, 636), "короткие строки: как просил экран");
        assertEquals(144, DropPlace.width(120, 60, 143.1f, 4, 636), "длинная строка целиком");
        assertEquals(150, DropPlace.width(120, 150, 90, 4, 636), "не уже кнопки");
        assertEquals(192, DropPlace.width(120, 60, 500, 24, 216), "не шире окна");
    }

    @Test
    void placeStaysInside() {
        assertEquals(100, DropPlace.x(100, 80, 80, 4, 636));
        assertEquals(60, DropPlace.x(100, 80, 120, 4, 636), "правым краем по кнопке");
        assertEquals(24, DropPlace.x(30, 60, 180, 24, 416), "упирается в левый край окна");
        assertEquals(236, DropPlace.x(400, 60, 180, 24, 416));
    }

    @Test
    void boundsAreTheWindowOfTheButton() {
        assertArrayEquals(new int[] {4, 636}, DropPlace.bounds(640, null, 100, 50), "окно неизвестно: экран");
        assertArrayEquals(new int[] {24, 616}, DropPlace.bounds(640, new float[] {20, 620}, 100, 50));
        assertArrayEquals(new int[] {4, 636}, DropPlace.bounds(640, new float[] {200, 620}, 100, 50), "кнопка вне окна");
        assertArrayEquals(new int[] {22, 616}, DropPlace.bounds(640, new float[] {20, 620}, 22, 50), "кнопка у края");
    }
}
