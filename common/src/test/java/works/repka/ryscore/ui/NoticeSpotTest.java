package works.repka.ryscore.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import works.repka.ryscore.ui.NoticeSpot.Box;
import works.repka.ryscore.ui.NoticeSpot.Kind;
import works.repka.ryscore.ui.NoticeSpot.Spot;
import works.repka.ryscore.ui.NoticeSpot.View;

/** 1.33: уведомление рядом с открытым окном семьи не ложится на его рамку и никогда не закрывает боковые панели. */
class NoticeSpotTest {
    private static final float FULL = 160, MIN = 100;

    private static View view(Notices.Place place, float sw, float sh, Box frame, Box area) {
        return new View(place, sw, sh, frame, area, 50, 10, 20, 2, "slate");
    }

    private static Box centered(float sw, float sh, float w, float h) {
        return new Box((sw - w) / 2, (sh - h) / 2, w, h);
    }

    private static Spot spot(View v, float height) {
        return NoticeSpot.of(v, FULL, MIN, w -> height);
    }

    @Test
    void besideOnTheChosenSide() {
        Box small = centered(700, 400, 300, 300);
        Spot right = spot(view(Notices.Place.RIGHT, 700, 400, small, null), 29);
        assertEquals(new Spot(Kind.RIGHT, 502, 700, 50, 160), right, "справа, под картой");
        assertEquals(540f, NoticeSpot.x(right, Notices.Place.RIGHT, 700, 160));
        Spot left = spot(view(Notices.Place.LEFT, 700, 400, small, null), 29);
        assertEquals(new Spot(Kind.LEFT, 0, 198, 10, 160), left);
        assertEquals(0f, NoticeSpot.x(left, Notices.Place.LEFT, 700, 160));
    }

    @Test
    void narrowsThenTriesTheOtherSide() {
        // справа 118 единиц: карточка уже, окна не касается
        Box frame = new Box(200, 20, 380, 360);
        assertEquals(new Spot(Kind.RIGHT, 582, 700, 50, 118), spot(view(Notices.Place.RIGHT, 700, 400, frame, null), 29));
        // окно прижато вправо: свободна левая сторона
        Box pressed = new Box(300, 20, 400, 360);
        assertEquals(Kind.LEFT, spot(view(Notices.Place.RIGHT, 700, 400, pressed, null), 29).kind());
    }

    @Test
    void stripsAboveAndBelow() {
        // окно карты 600×364 на экране 1920×1080 (768×432 единиц): по бокам узко, сверху 34
        Box map = centered(768, 432, 600, 364);
        Spot above = spot(view(Notices.Place.RIGHT, 768, 432, map, null), 29);
        assertEquals(Kind.ABOVE, above.kind());
        assertEquals(684f - 160, NoticeSpot.x(above, Notices.Place.RIGHT, 768, 160), "по правому краю окна, не на миникарте");
        assertEquals(684f - 160 - 162, NoticeSpot.x(above, Notices.Place.RIGHT, 768, 160, 160), "вторая рядом, а не на окне");
        Box low = new Box(84, 5, 600, 380);
        Spot below = spot(view(Notices.Place.RIGHT, 768, 432, low, null), 29);
        assertEquals(new Spot(Kind.BELOW, 84, 684, 387, 160), below);
    }

    @Test
    void neverTouchesTheFrameWhileThereIsRoom() {
        for (Notices.Place place : Notices.Place.values()) {
            for (int w = 200; w <= 760; w += 40) {
                for (int h = 100; h <= 420; h += 20) {
                    Box f = centered(768, 432, w, h);
                    Spot s = spot(view(place, 768, 432, f, null), 29);
                    if (s.kind() == Kind.OVER) continue;
                    float x = NoticeSpot.x(s, place, 768, s.width());
                    boolean apart = x + s.width() <= f.x() || x >= f.right() || s.top() + 29 <= f.y() || s.top() >= f.bottom();
                    assertTrue(apart, place + " " + w + "×" + h + " " + s);
                }
            }
        }
    }

    @Test
    void areaOfTheWindowThenTheHeader() {
        Box map = centered(640, 400, 600, 364);
        Box area = new Box(150, 340, 200, 40);
        Spot in = spot(view(Notices.Place.RIGHT, 640, 400, map, area), 29);
        assertEquals(new Spot(Kind.AREA, 150, 350, 340, 160), in, "снаружи тесно: место, которое назвало окно");
        assertEquals(190f, NoticeSpot.x(in, Notices.Place.RIGHT, 640, 160));
        assertEquals(Kind.OVER, spot(view(Notices.Place.RIGHT, 640, 400, map, area), 45).kind(), "высокая туда не встаёт");
        Spot over = spot(view(Notices.Place.RIGHT, 640, 400, map, null), 45);
        assertEquals(240f, NoticeSpot.x(over, Notices.Place.RIGHT, 640, 160), "середина шапки, боковая панель открыта");
        assertEquals(0f, over.top());
        // снаружи свободно: место внутри не нужно
        assertEquals(Kind.RIGHT, spot(view(Notices.Place.RIGHT, 1100, 400, centered(1100, 400, 600, 364), area), 29).kind());
    }

    @Test
    void centerPrefersTheStripUnderBossBars() {
        Box frame = centered(768, 432, 300, 300);
        assertEquals(new Spot(Kind.ABOVE, 234, 534, 20, 160), spot(view(Notices.Place.CENTER, 768, 432, frame, null), 29));
        assertEquals(Kind.BELOW, spot(view(Notices.Place.CENTER, 768, 432, frame, null), 50).kind(), "под боссбаром уже тесно");
        assertEquals(Kind.RIGHT, spot(view(Notices.Place.CENTER, 768, 432, frame, null), 80).kind());
    }

    /** 1.34.4: колесо на 640×400, вкладки колец сверху на 73. Под боссбаром места нет, карточка уходит под колесо. */
    @Test
    void wheelTabsStayFree() {
        Box wheel = new Box(219, 73, 202, 240);
        assertEquals(Kind.ABOVE, spot(new View(Notices.Place.CENTER, 640, 400, wheel, null, 50, 10, 0, 2, "slate"), 46).kind());
        assertEquals(Kind.BELOW, spot(new View(Notices.Place.CENTER, 640, 400, wheel, null, 50, 10, 29, 2, "slate"), 46).kind());
        assertEquals(new Spot(Kind.RIGHT, 423, 640, 50, 160), spot(view(Notices.Place.RIGHT, 640, 400, wheel, null), 46));
    }

    @Test
    void fullScreenWindow() {
        assertTrue(NoticeSpot.full(768, centered(768, 432, 600, 364), MIN), "карта на 1920×1080");
        assertTrue(NoticeSpot.full(640, centered(640, 400, 600, 364), MIN));
        assertFalse(NoticeSpot.full(1024, centered(1024, 432, 600, 364), MIN), "широкий экран: есть место сбоку");
        assertFalse(NoticeSpot.full(640, centered(640, 400, 260, 300), MIN), "карточка рецепта");
        assertFalse(NoticeSpot.full(640, new Box(200, 0, 440, 400), MIN), "свободно слева");
    }

    @Test
    void frameIsTheUnionOfPanels() {
        assertEquals(new Box(10, 20, 390, 280), new Box(10, 20, 200, 280).union(new Box(300, 40, 100, 100)));
    }
}
