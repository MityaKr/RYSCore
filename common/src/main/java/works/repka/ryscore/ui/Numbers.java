package works.repka.ryscore.ui;

import java.util.IllegalFormatException;
import java.util.Locale;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/**
 * Числа для игрока: большие значения с приставками, например 2,2к и 10м. Дробь пишется по языку клиента: шаблон в ключе
 * {@link #DECIMAL_KEY} («%s,%s» в русском, «%s.%s» в английском). На сервере и в языке без ключа остаётся точка.
 */
public final class Numbers {
    private Numbers() {}

    /** Ключ языка с шаблоном дроби: первая подстановка целая часть, вторая дробная. */
    public static final String DECIMAL_KEY = "ryscore.decimal";
    /** Шаблон без ключа в языке: точка. */
    public static final String DECIMAL_FALLBACK = "%s.%s";

    public static String compact(double value) {
        double a = Math.abs(value);
        if (a >= 1_000_000_000) return trim(value / 1_000_000_000) + suffix("giga");
        if (a >= 1_000_000) return trim(value / 1_000_000) + suffix("mega");
        if (a >= 1000) return trim(value / 1000) + suffix("kilo");
        return trim(value);
    }

    private static String suffix(String name) {
        return Component.translatable("ryscore.number." + name).getString();
    }

    /** Без лишних нулей: одна цифра после запятой, у больших значений ни одной. Дробь по языку клиента. */
    public static String trim(double value) {
        return decimal(trimRoot(value));
    }

    /** Как {@link #trim}, но всегда с точкой, независимо от языка: для текста, который потом читается обратно в число. */
    public static String trimRoot(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) return Long.toString((long) value);
        if (Math.abs(value) >= 100) return Long.toString(Math.round(value));
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    /** Первая точка числа, записанного с точкой («2.5», «2.2k»), по шаблону нынешнего языка. Без точки строка как есть. */
    public static String decimal(String root) {
        if (root.indexOf('.') < 0) return root;
        return decimal(root, Language.getInstance().getOrDefault(DECIMAL_KEY, DECIMAL_FALLBACK));
    }

    /** То же по явному шаблону «%s,%s»; кривой шаблон оставляет строку как есть. */
    public static String decimal(String root, String pattern) {
        int dot = root.indexOf('.');
        if (dot < 0 || pattern == null) return root;
        try {
            return String.format(Locale.ROOT, pattern, root.substring(0, dot), root.substring(dot + 1));
        } catch (IllegalFormatException e) {
            return root;
        }
    }
}
