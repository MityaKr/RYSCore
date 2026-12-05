package works.repka.ryscore.links;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Страницы справки без предмета, «понятия» (1.24): «Поток», «Сдвиг», «Стадии». Страницу пишет мод или сборка файлом
 * просмотрщика ({@code assets/<ns>/rysindex_help/*.json} с полем {@code concept}), открывает кто угодно по id: книга
 * квестов ссылкой, окно мода кнопкой «Что это». Реализует просмотрщик семьи (RYSIndex с 0.3.14). Клиент, главный поток.
 * Без просмотрщика {@link #present()} ложь, {@link #open} отвечает ложью и ничего не делает.
 *
 * <pre>{@code
 * if (HelpPages.exists(id("prolom", "flow"))) HelpPages.open(id("prolom", "flow"));
 * Component name = HelpPages.title(id("prolom", "flow")); // «Поток» или null
 * }</pre>
 */
public final class HelpPages {
    /** Реализация просмотрщика. */
    public interface Provider {
        boolean exists(ResourceLocation id);

        @Nullable Component title(ResourceLocation id);

        /** Открывает страницу; ложь, если её нет или открыть сейчас нельзя (список ещё строится). */
        boolean open(ResourceLocation id);
    }

    private static volatile @Nullable Provider provider;

    private HelpPages() {}

    /** Ставит просмотрщик; повторный вызов заменяет прежний. */
    public static void provide(@Nullable Provider p) {
        provider = p;
    }

    public static boolean present() {
        return provider != null;
    }

    public static boolean exists(ResourceLocation id) {
        Provider p = provider;
        return p != null && p.exists(id);
    }

    /** Название страницы на языке игрока или null, если её нет. */
    public static @Nullable Component title(ResourceLocation id) {
        Provider p = provider;
        return p == null ? null : p.title(id);
    }

    public static boolean open(ResourceLocation id) {
        Provider p = provider;
        return p != null && p.open(id);
    }
}
