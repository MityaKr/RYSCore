package works.repka.ryscore.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** 1.33: у кнопки уведомления появилась подсказка, прежние подписи остались: на них собраны выпущенные моды. */
class NoticeButtonTest {
    @Test
    void oldConstructorHasNoHint() {
        Notice.Button b = new Notice.Button("Да", true, () -> {});
        assertNull(b.hint());
        assertEquals("Земля останется твоей", new Notice.Button("Нет", false, () -> {}, "Земля останется твоей").hint());
    }

    @Test
    void oldSignaturesStay() throws NoSuchMethodException {
        assertNotNull(Notice.Button.class.getConstructor(String.class, boolean.class, Runnable.class));
        assertEquals(Notice.class, Notice.class.getMethod("button", String.class, boolean.class, Runnable.class).getReturnType());
        assertEquals(Notice.class, Notice.class.getMethod("accept", String.class, Runnable.class).getReturnType());
        assertEquals(Notice.class, Notice.class.getMethod("decline", String.class, Runnable.class).getReturnType());
    }
}
