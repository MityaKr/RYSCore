package works.repka.ryscore.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Метки карты с сервера (1.24): мод ставит метку на сервере, карта сама доставляет её игрокам и рисует на своём слое.
 * Своей сети у мода нет. Вызывается на сервере, из потока сервера. Реестр живёт в ядре: мод пишет в него когда угодно,
 * RYSMap читает {@link #layers()}, {@link #markers()} и {@link #revision()} и шлёт игрокам то, что им видно
 * ({@link Audience}). Без RYSMap метки только хранятся, {@link #served()} ложь. Метки живут, пока работает сервер, и
 * в файл не пишутся: при запуске сервера мод ставит их заново (слои остаются с запуска игры).
 *
 * <p>Классы клиента здесь не используются: значок задаётся именем из {@code ui.Icons.Shape} ({@code "TARGET"}), карта
 * переводит его на клиенте; неизвестное имя рисуется точкой.
 *
 * <pre>{@code
 * ServerMarkers.layer(ServerMarkers.Layer.builder(ResourceLocation.fromNamespaceAndPath("prolom", "nodes"))
 *     .name(Component.translatable("prolom.map.nodes")).icon("TARGET").build());
 * ServerMarkers.put(ServerMarkers.Marker.builder(LAYER, node.id()).pos(level.dimension(), x, y, z)
 *     .label(Component.literal("Узел Коры")).color(0xFFE4B23C).radius(16).audience(ServerMarkers.Audience.team(team)).build());
 * ServerMarkers.remove(LAYER, node.id());
 * }</pre>
 */
@Preview(until = "rysmap 1.0")
public final class ServerMarkers {
    private static final Map<ResourceLocation, Layer> LAYERS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Map<UUID, Marker>> MARKERS = new LinkedHashMap<>();
    private static long revision;
    private static volatile boolean served;

    private ServerMarkers() {}

    /** Кто видит метку. Не запись: в 1.x можно добавить виды. */
    public static final class Audience {
        public enum Kind { EVERYONE, TEAM, PLAYER }

        private static final Audience EVERYONE = new Audience(Kind.EVERYONE, null);

        private final Kind kind;
        private final @Nullable UUID id;

        private Audience(Kind kind, @Nullable UUID id) {
            this.kind = kind;
            this.id = id;
        }

        /** Все игроки сервера. */
        public static Audience everyone() {
            return EVERYONE;
        }

        /** Участники команды ({@code TeamsApi.teamOf}); без RYSTeams это игрок с тем же UUID. */
        public static Audience team(UUID team) {
            return new Audience(Kind.TEAM, Objects.requireNonNull(team));
        }

        /** Один игрок. */
        public static Audience player(UUID player) {
            return new Audience(Kind.PLAYER, Objects.requireNonNull(player));
        }

        public Kind kind() {
            return kind;
        }

        /** UUID команды или игрока, null у {@link Kind#EVERYONE}. */
        public @Nullable UUID id() {
            return id;
        }

        /** Видит ли игрок {@code player} из команды {@code team}. */
        public boolean sees(UUID player, UUID team) {
            return switch (kind) {
                case EVERYONE -> true;
                case TEAM -> id.equals(team);
                case PLAYER -> id.equals(player);
            };
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Audience a && a.kind == kind && Objects.equals(a.id, id);
        }

        @Override
        public int hashCode() {
            return kind.hashCode() * 31 + Objects.hashCode(id);
        }
    }

    /** Слой меток в списке «Слои» карты. Собирается {@link #builder}. */
    public static final class Layer {
        private final ResourceLocation id;
        private final Component name;
        private final String icon;
        private final int order;
        private final boolean onByDefault;

        private Layer(Builder b) {
            this.id = b.id;
            this.name = b.name;
            this.icon = b.icon;
            this.order = b.order;
            this.onByDefault = b.onByDefault;
        }

        public static Builder builder(ResourceLocation id) {
            return new Builder(Objects.requireNonNull(id));
        }

        public ResourceLocation id() { return id; }
        public Component name() { return name; }
        /** Имя значка из {@code ui.Icons.Shape}. */
        public String icon() { return icon; }
        public int order() { return order; }
        public boolean onByDefault() { return onByDefault; }

        public static final class Builder {
            private final ResourceLocation id;
            private Component name;
            private String icon = "TARGET";
            private int order = 50;
            private boolean onByDefault = true;

            private Builder(ResourceLocation id) {
                this.id = id;
                this.name = Component.literal(id.getPath());
            }

            public Builder name(Component name) { this.name = Objects.requireNonNull(name); return this; }
            public Builder icon(String shape) { this.icon = Objects.requireNonNull(shape); return this; }
            public Builder order(int order) { this.order = order; return this; }
            public Builder onByDefault(boolean on) { this.onByDefault = on; return this; }

            public Layer build() {
                return new Layer(this);
            }
        }
    }

    /** Метка с сервера. Собирается {@link #builder}; тот же слой и id заменяют прежнюю. */
    public static final class Marker {
        private final ResourceLocation layer;
        private final UUID id;
        private final ResourceKey<Level> dimension;
        private final double x, y, z;
        private final Component label;
        private final @Nullable Component note;
        private final int color;
        private final String icon;
        private final @Nullable ItemStack item;
        private final float radius;
        private final boolean alert, minimap;
        private final Audience audience;

        private Marker(Builder b) {
            this.layer = b.layer;
            this.id = b.id;
            this.dimension = Objects.requireNonNull(b.dimension, "A server marker needs a place: pos(dimension, x, y, z)");
            this.x = b.x;
            this.y = b.y;
            this.z = b.z;
            this.label = b.label;
            this.note = b.note;
            this.color = b.color;
            this.icon = b.icon;
            this.item = b.item;
            this.radius = b.radius;
            this.alert = b.alert;
            this.minimap = b.minimap;
            this.audience = b.audience;
        }

        public static Builder builder(ResourceLocation layer, UUID id) {
            return new Builder(Objects.requireNonNull(layer), Objects.requireNonNull(id));
        }

        public ResourceLocation layer() { return layer; }
        public UUID id() { return id; }
        public ResourceKey<Level> dimension() { return dimension; }
        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
        public Component label() { return label; }
        public @Nullable Component note() { return note; }
        /** Цвет ARGB. */
        public int color() { return color; }
        /** Имя значка из {@code ui.Icons.Shape}; пустое: значок слоя. */
        public String icon() { return icon; }
        /** Предмет вместо значка; null, если не задан. */
        public @Nullable ItemStack item() { return item; }
        /** Радиус области вокруг метки в блоках, 0 без области. */
        public float radius() { return radius; }
        /** Тревога: метка рисуется как тревога карты (мигает, видна на краю миникарты). */
        public boolean alert() { return alert; }
        public boolean minimap() { return minimap; }
        public Audience audience() { return audience; }

        public static final class Builder {
            private final ResourceLocation layer;
            private final UUID id;
            private @Nullable ResourceKey<Level> dimension;
            private double x, y, z;
            private Component label = Component.empty();
            private @Nullable Component note;
            private int color = 0xFFF7F8FB;
            private String icon = "";
            private @Nullable ItemStack item;
            private float radius;
            private boolean alert, minimap = true;
            private Audience audience = Audience.everyone();

            private Builder(ResourceLocation layer, UUID id) {
                this.layer = layer;
                this.id = id;
            }

            public Builder pos(ResourceKey<Level> dimension, double x, double y, double z) {
                this.dimension = Objects.requireNonNull(dimension);
                this.x = x;
                this.y = y;
                this.z = z;
                return this;
            }

            public Builder label(Component label) { this.label = Objects.requireNonNull(label); return this; }
            public Builder note(@Nullable Component note) { this.note = note; return this; }
            public Builder color(int argb) { this.color = argb; return this; }
            public Builder icon(String shape) { this.icon = Objects.requireNonNull(shape); return this; }
            public Builder item(@Nullable ItemStack item) { this.item = item == null || item.isEmpty() ? null : item.copy(); return this; }
            public Builder radius(float blocks) { this.radius = Math.max(0, blocks); return this; }
            public Builder alert(boolean alert) { this.alert = alert; return this; }
            public Builder minimap(boolean shown) { this.minimap = shown; return this; }
            public Builder audience(Audience audience) { this.audience = Objects.requireNonNull(audience); return this; }

            public Marker build() {
                return new Marker(this);
            }
        }
    }

    // ---- запись ----

    /** Слой меток; тот же id заменяет прежний. Метки без зарегистрированного слоя карта кладёт в слой с именем по id. */
    public static synchronized void layer(Layer layer) {
        LAYERS.put(layer.id(), layer);
        revision++;
    }

    /** Ставит или заменяет метку (по слою и id). */
    public static synchronized void put(Marker marker) {
        MARKERS.computeIfAbsent(marker.layer(), l -> new LinkedHashMap<>()).put(marker.id(), marker);
        revision++;
    }

    /** Убирает метку; true, если она была. */
    public static synchronized boolean remove(ResourceLocation layer, UUID id) {
        Map<UUID, Marker> m = MARKERS.get(layer);
        if (m == null || m.remove(id) == null) return false;
        if (m.isEmpty()) MARKERS.remove(layer);
        revision++;
        return true;
    }

    /** Убирает все метки всех слоёв (слои остаются). Ядро зовёт при остановке сервера: метки принадлежат миру. */
    public static synchronized void clearAll() {
        if (!MARKERS.isEmpty()) {
            MARKERS.clear();
            revision++;
        }
    }

    /** Убирает все метки слоя (слой остаётся). */
    public static synchronized void clear(ResourceLocation layer) {
        if (MARKERS.remove(layer) != null) revision++;
    }

    // ---- чтение, для реализации ----

    /** Растёт при любой правке слоёв и меток. Карта пересылает метки, только когда число изменилось. */
    public static synchronized long revision() {
        return revision;
    }

    /** Слои по {@link Layer#order()}. */
    public static synchronized List<Layer> layers() {
        List<Layer> out = new ArrayList<>(LAYERS.values());
        out.sort(Comparator.comparingInt(Layer::order));
        return out;
    }

    public static synchronized @Nullable Layer layerById(ResourceLocation id) {
        return LAYERS.get(id);
    }

    /** Все метки, слой за слоем. */
    public static synchronized List<Marker> markers() {
        List<Marker> out = new ArrayList<>();
        for (Map<UUID, Marker> m : MARKERS.values()) out.addAll(m.values());
        return out;
    }

    /** Метки, которые видит игрок {@code player} из команды {@code team}. */
    public static synchronized List<Marker> visibleTo(UUID player, UUID team) {
        List<Marker> out = new ArrayList<>();
        for (Map<UUID, Marker> m : MARKERS.values()) for (Marker k : m.values()) if (k.audience().sees(player, team)) out.add(k);
        return out;
    }

    /** Доставляет ли кто-то метки игрокам (RYSMap на сервере). */
    public static boolean served() {
        return served;
    }

    /** Вызывает RYSMap при запуске сервера. */
    public static void serve(boolean on) {
        served = on;
    }
}
