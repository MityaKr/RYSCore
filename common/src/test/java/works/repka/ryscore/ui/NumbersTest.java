package works.repka.ryscore.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Дробь в числах по языку клиента: запятая в русском, точка в английском и без ключа (сервер, чужой язык). */
class NumbersTest {
    private static final Map<String, String> RU = Map.of(
        "ryscore.decimal", "%s,%s", "ryscore.number.kilo", "к", "ryscore.number.mega", "м", "ryscore.number.giga", "г");
    private static final Map<String, String> EN = Map.of(
        "ryscore.decimal", "%s.%s", "ryscore.number.kilo", "k", "ryscore.number.mega", "M", "ryscore.number.giga", "G");
    private static final Map<String, String> NO_KEY = Map.of(
        "ryscore.number.kilo", "k", "ryscore.number.mega", "M", "ryscore.number.giga", "G");

    private Language before;

    @BeforeEach
    void remember() {
        before = Language.getInstance();
    }

    @AfterEach
    void restore() {
        Language.inject(before);
    }

    private static void use(Map<String, String> data) {
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String fallback) {
                return data.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return data.containsKey(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return FormattedCharSequence.EMPTY;
            }
        });
    }

    @Test
    void russianUsesComma() {
        use(RU);
        assertEquals("2,5", Numbers.trim(2.5));
        assertEquals("-0,3", Numbers.trim(-0.3));
        assertEquals("2,2к", Numbers.compact(2200));
        assertEquals("1,5м", Numbers.compact(1_500_000));
        assertEquals("-3,1г", Numbers.compact(-3_100_000_000d));
        assertEquals("10м", Numbers.compact(10_000_000));
        assertEquals("150", Numbers.trim(150.4));
        assertEquals("7", Numbers.trim(7));
        assertEquals("2", Numbers.trim(2.04));
        assertEquals("999", Numbers.compact(999));
    }

    @Test
    void englishUsesPoint() {
        use(EN);
        assertEquals("2.5", Numbers.trim(2.5));
        assertEquals("2.2k", Numbers.compact(2200));
        assertEquals("1.5M", Numbers.compact(1_500_000));
        assertEquals("10M", Numbers.compact(10_000_000));
    }

    @Test
    void missingKeyKeepsPoint() {
        use(NO_KEY);
        assertEquals("2.5", Numbers.trim(2.5));
        assertEquals("2.2k", Numbers.compact(2200));
        assertEquals("ryscore.decimal", Numbers.DECIMAL_KEY);
    }

    @Test
    void rootIgnoresLanguage() {
        use(RU);
        assertEquals("2.5", Numbers.trimRoot(2.5));
        assertEquals("2,2к", Numbers.decimal("2.2к"));
        assertEquals("12", Numbers.decimal("12"));
    }

    @Test
    void brokenPatternLeavesText() {
        assertEquals("2.5", Numbers.decimal("2.5", "%s,%s,%s"));
        assertEquals("2.5", Numbers.decimal("2.5", "%d"));
        assertEquals("2.5", Numbers.decimal("2.5", null));
        assertEquals("2 5", Numbers.decimal("2.5", "%s %s"));
    }
}
