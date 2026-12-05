package works.repka.ryscore.rate;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Где калькулятор берёт {@link RateSource} у рецепта (1.25, предварительный). Рецепт, который сам реализует
 * {@code RateSource}, находится сразу. Мод, который не хочет менять класс своего рецепта, регистрирует переходник:
 * функцию «рецепт JEI → источник или null». Порядок загрузки модов не важен, реестр живёт в ядре.
 *
 * <pre>{@code
 * RateSources.register(r -> r instanceof MyRecipeView v ? new MyRate(v) : null);
 * }</pre>
 */
@Preview(until = "rysindex 1.0")
public final class RateSources {
    private static final List<Function<Object, @Nullable RateSource>> ADAPTERS = new CopyOnWriteArrayList<>();

    private RateSources() {}

    /** Переходник для чужих объектов рецептов. Ответ может кешироваться просмотрщиком на время жизни рецепта. */
    public static void register(Function<Object, @Nullable RateSource> adapter) {
        ADAPTERS.add(adapter);
    }

    /** Источник темпа рецепта или {@code null}. Сбой переходника пропускается. */
    public static @Nullable RateSource of(@Nullable Object recipe) {
        if (recipe == null) return null;
        if (recipe instanceof RateSource source) return source;
        for (Function<Object, @Nullable RateSource> adapter : ADAPTERS) {
            try {
                RateSource source = adapter.apply(recipe);
                if (source != null) return source;
            } catch (RuntimeException ignored) {
                // чужой переходник не должен ронять калькулятор
            }
        }
        return null;
    }
}
