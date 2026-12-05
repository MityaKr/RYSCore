package works.repka.ryscore.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import works.repka.ryscore.theme.Theme;

/** Открытый реестр виджетов HUD (1.23): id с пространством, замена по id, порядок стопки, круг углов. */
class AnchorsWidgetsTest {
    private static final Anchors.Widget.Body EMPTY = new Anchors.Widget.Body() {
        @Override
        public int[] size(Theme t) {
            return null;
        }

        @Override
        public void draw(GuiGraphics g, Theme t, int x, int y, int w, int h, Anchors.Corner corner, float partialTick) {}
    };

    @AfterEach
    void clean() {
        for (Anchors.Widget w : Anchors.widgets()) Anchors.unregister(w.id());
    }

    @Test
    void idNeedsNamespace() {
        assertThrows(IllegalArgumentException.class, () -> Anchors.Widget.builder("board"));
        assertThrows(IllegalArgumentException.class, () -> Anchors.Widget.builder(":board"));
        assertThrows(IllegalArgumentException.class, () -> Anchors.Widget.builder("mod:"));
        assertThrows(NullPointerException.class, () -> Anchors.Widget.builder("mod:board").build(), "без содержимого");
    }

    @Test
    void registerReplaceAndOrder() {
        Anchors.Widget b = Anchors.Widget.builder("zmod:b").body(EMPTY).register();
        Anchors.Widget a = Anchors.Widget.builder("amod:a").body(EMPTY).register();
        Anchors.Widget first = Anchors.Widget.builder("mmod:first").order(-5).corner(Anchors.Corner.BOTTOM_LEFT).body(EMPTY).register();
        assertEquals(List.of(first, a, b), Anchors.widgets());
        assertEquals(Anchors.Corner.BOTTOM_LEFT, first.fallback());
        assertEquals(Anchors.Corner.TOP_LEFT, a.fallback(), "угол по умолчанию");
        Anchors.Widget again = Anchors.Widget.builder("zmod:b").order(-10).body(EMPTY).register();
        assertEquals(List.of(again, first, a), Anchors.widgets());
        assertSame(again, Anchors.widget("zmod:b"));
        Anchors.unregister("amod:a");
        assertNull(Anchors.widget("amod:a"));
    }

    @Test
    void cornersGoRound() {
        Anchors.Corner c = Anchors.Corner.TOP_LEFT;
        for (int i = 0; i < 4; i++) c = Anchors.next(c);
        assertEquals(Anchors.Corner.TOP_LEFT, c);
        assertEquals(Anchors.Corner.TOP_RIGHT, Anchors.next(Anchors.Corner.TOP_LEFT));
    }
}
