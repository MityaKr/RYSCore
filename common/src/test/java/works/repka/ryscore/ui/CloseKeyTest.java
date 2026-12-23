package works.repka.ryscore.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static works.repka.ryscore.ui.CloseKey.Act.*;

import org.junit.jupiter.api.Test;

/** Клавиша инвентаря закрывает окно как Esc. */
class CloseKeyTest {
    private static final int SHIFT = 1, CTRL = 2, ALT = 4;

    private static CloseKey.Act esc(boolean typing, boolean layer) {
        return CloseKey.key(true, false, false, false, typing, layer, false);
    }

    private static CloseKey.Act inv(boolean held, boolean typing, boolean layer) {
        return CloseKey.key(false, true, held, false, typing, layer, false);
    }

    @Test
    void closesLikeEsc() {
        assertEquals(ESC, esc(false, false));
        assertEquals(ESC, inv(false, false, false));
    }

    @Test
    void layerGoesFirst() {
        assertEquals(LAYER, esc(false, true));
        assertEquals(LAYER, inv(false, false, true));
        assertEquals(LAYER, esc(true, true));
    }

    @Test
    void fieldTakesTheLetter() {
        assertEquals(PASS, inv(false, true, false));
        assertEquals(PASS, inv(false, true, true));
        assertEquals(PASS, inv(true, true, false), "повтор буквы в поле печатается");
        assertEquals(ESC, esc(true, false), "Esc снимает фокус само окно");
    }

    @Test
    void heldKeyDoesNothing() {
        assertEquals(IGNORE, inv(true, false, false));
        assertEquals(IGNORE, inv(true, false, true));
    }

    @Test
    void otherKeysStayWithTheWindow() {
        assertEquals(PASS, CloseKey.key(false, false, false, false, false, false, false));
        assertEquals(PASS, CloseKey.key(false, false, true, false, false, true, false));
        assertEquals(PASS, CloseKey.key(false, true, false, false, false, false, true), "Ctrl + Z остаётся отменой");
    }

    @Test
    void waitingWindowTakesEverything() {
        assertEquals(PASS, CloseKey.key(false, true, false, true, false, false, false), "клавиша назначается");
        assertEquals(PASS, CloseKey.key(true, false, false, true, false, true, false), "Esc отменяет назначение само окно");
        assertEquals(PASS, CloseKey.mouse(false, true, true, false, false), "кнопка мыши назначается");
    }

    @Test
    void sideMouseButtonIsEsc() {
        assertEquals(ESC, CloseKey.mouse(false, false, false, false, false));
        assertEquals(LAYER, CloseKey.mouse(false, false, false, false, true));
        assertEquals(ESC, CloseKey.mouse(false, false, false, true, false), "в поле ввода это Esc");
    }

    @Test
    void ownMouseButtonServesTheWindowFirst() {
        assertEquals(PASS, CloseKey.mouse(true, true, false, false, false));
        assertEquals(PASS, CloseKey.mouse(true, true, false, false, true));
        assertEquals(PASS, CloseKey.mouse(true, false, false, true, false), "щелчок мимо поля только снимает фокус");
        assertEquals(ESC, CloseKey.mouse(true, false, false, false, false));
        assertEquals(LAYER, CloseKey.mouse(true, false, false, false, true));
    }

    @Test
    void modifiersMakeACombo() {
        assertFalse(CloseKey.combo(0, 0));
        assertFalse(CloseKey.combo(0, SHIFT), "Shift при ходьбе не мешает");
        assertTrue(CloseKey.combo(0, CTRL));
        assertTrue(CloseKey.combo(0, CTRL | SHIFT));
        assertTrue(CloseKey.combo(CTRL, 0), "инвентарь на Ctrl + E, нажата просто E");
        assertFalse(CloseKey.combo(CTRL, CTRL));
        assertFalse(CloseKey.combo(ALT, ALT | SHIFT));
    }
}
