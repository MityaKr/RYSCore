package works.repka.ryscore.world;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Именованные места (1.30), только клиент: один мод знает, где стоит вещь, другой ведёт к ней по имени. Мод отдаёт место под
 * своим id ({@link #provide}), книга заданий или кнопка спрашивают его ({@link #find}) и ставят указатель ({@link Pointers}).
 *
 * <p>Ответ берётся заново при каждом вопросе, поэтому место может зависеть от команды, мира и хода игры; {@code null}: сейчас
 * такого места нет (данные ещё не пришли, узел чужой), указателя тогда тоже нет. Спрашивают несколько раз в секунду: отвечать
 * из готовых данных.
 *
 * <pre>{@code
 * Places.provide(ResourceLocation.parse("mymod:iron_rock"), () -> Client.rock() == null ? null
 *     : Places.Place.builder(Level.OVERWORLD, Client.rock().getCenter()).name(Component.translatable("mymod.place.iron_rock")).build());
 * }</pre>
 */
@Preview(until = "rysquests 1.0")
public final class Places {
    private static final Map<ResourceLocation, Supplier<@Nullable Place>> PLACES = new LinkedHashMap<>();

    private Places() {}

    /** Место мода под id. Регистрируется при запуске клиента; тот же id заменяет прежнее. */
    public static void provide(ResourceLocation id, Supplier<@Nullable Place> place) {
        synchronized (PLACES) {
            PLACES.put(Objects.requireNonNull(id), Objects.requireNonNull(place));
        }
    }

    public static void unregister(ResourceLocation id) {
        synchronized (PLACES) {
            PLACES.remove(id);
        }
    }

    /** Знает ли кто-нибудь такое имя, даже если места сейчас нет. */
    public static boolean known(ResourceLocation id) {
        synchronized (PLACES) {
            return PLACES.containsKey(id);
        }
    }

    /** Имена всех мест, для подсказок и проверок. */
    public static List<ResourceLocation> ids() {
        synchronized (PLACES) {
            return List.copyOf(PLACES.keySet());
        }
    }

    /** Где это место сейчас; {@code null}, если имени никто не знает, места сейчас нет или его мод ошибся. */
    public static @Nullable Place find(ResourceLocation id) {
        Supplier<@Nullable Place> place;
        synchronized (PLACES) {
            place = PLACES.get(id);
        }
        if (place == null) return null;
        try {
            return place.get();
        } catch (RuntimeException e) {
            // чужая ошибка не должна ронять тех, кто спрашивает
            return null;
        }
    }

    /** Место в мире. Не запись: в 1.x к строителю можно добавлять поля. */
    public static final class Place {
        private final ResourceKey<Level> dimension;
        private final double x, y, z;
        private final @Nullable Component name;
        private final float radius;

        private Place(Builder b) {
            this.dimension = b.dimension;
            this.x = b.x;
            this.y = b.y;
            this.z = b.z;
            this.name = b.name;
            this.radius = b.radius;
        }

        public static Builder builder(ResourceKey<Level> dimension, double x, double y, double z) {
            return new Builder(dimension, x, y, z);
        }

        public static Builder builder(ResourceKey<Level> dimension, net.minecraft.world.phys.Vec3 at) {
            return new Builder(dimension, at.x, at.y, at.z);
        }

        public ResourceKey<Level> dimension() { return dimension; }
        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
        /** Как место называется у игрока; {@code null}, если тот, кто спрашивает, назовёт его сам. */
        public @Nullable Component name() { return name; }
        /** На каком расстоянии игрок считается дошедшим; 0: по умолчанию ({@link Pointers#RADIUS_DEFAULT}). */
        public float radius() { return radius; }

        public static final class Builder {
            private final ResourceKey<Level> dimension;
            private final double x, y, z;
            private @Nullable Component name;
            private float radius;

            private Builder(ResourceKey<Level> dimension, double x, double y, double z) {
                this.dimension = Objects.requireNonNull(dimension);
                this.x = x;
                this.y = y;
                this.z = z;
            }

            public Builder name(@Nullable Component name) { this.name = name; return this; }
            public Builder radius(float blocks) { this.radius = Math.max(0, blocks); return this; }

            public Place build() {
                return new Place(this);
            }
        }
    }
}
