package works.repka.ryscore.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;
import works.repka.ryscore.ui.Anchors;

/**
 * Указатель на место в мире (1.30), только клиент, главный поток: маленькая метка у края экрана со стрелкой, именем и
 * расстоянием. Когда место попало в поле зрения, метка стоит над ним. Дошёл игрок, она уходит сама.
 *
 * <p>Рисует само ядро, карта для этого не нужна. От подписей в мире ({@link Labels}, их рисует RYSMap) указатель отличается
 * тем, что ведёт: виден и тогда, когда место за спиной. Подпись, стоящую на том же месте, ядро на это время прячет.
 *
 * <p>Правила. Сразу видно не больше {@link #LIMIT} указателей: сначала с большим {@link Pointer#priority()}, из равных тот, что
 * поставлен позже. Указатель в другое измерение не виден и места не занимает, возвращается вместе с игроком. При выходе из
 * мира ядро снимает все. Где стоит метка и нужна ли она вообще, решает игрок в окне «Расположение на экране»
 * ({@link Anchors.PointerPlace}).
 *
 * <pre>{@code
 * Pointers.show(Pointers.Pointer.builder(ResourceLocation.parse("mymod:rock")).pos(Level.OVERWORLD, x, y, z)
 *     .name(Component.translatable("mymod.place.rock")).lifetime(120).build());
 * Pointers.remove(ResourceLocation.parse("mymod:rock"));
 * }</pre>
 */
@Preview(until = "rysquests 1.0")
public final class Pointers {
    /** Сколько указателей видно сразу. */
    public static final int LIMIT = 2;
    /** Ближе этого, в блоках, игрок дошёл. */
    public static final float RADIUS_DEFAULT = 6;
    /** Янтарь целей, тот же, что у меток целей на карте. */
    public static final int COLOR_DEFAULT = 0xFFE4B23C;
    /** Подпись мода ближе этого к месту указателя повторяла бы его. */
    private static final double SAME_PLACE = 2;

    private static final class Entry {
        Pointer pointer;
        long order;
        boolean arrived;
    }

    private static final Map<ResourceLocation, Entry> ENTRIES = new LinkedHashMap<>();
    private static long orders;
    private static boolean used;

    private Pointers() {}

    /**
     * Ставит указатель. Тот же id заменяет прежний. Если место то же, то помнится, что игрок там уже был: повторный вызов не
     * вернёт указатель, который ждёт, пока игрок уйдёт дальше {@link Pointer#returnsAt()}. Чтобы показать заново, сначала
     * {@link #remove}.
     */
    public static synchronized void show(Pointer pointer) {
        Entry e = ENTRIES.get(pointer.id());
        if (e == null) {
            e = new Entry();
            ENTRIES.put(pointer.id(), e);
            e.order = ++orders;
        } else if (!samePlace(e.pointer, pointer)) {
            e.arrived = false;
            e.order = ++orders;
        }
        e.pointer = pointer;
        used = true;
    }

    private static boolean samePlace(Pointer a, Pointer b) {
        return a.dimension.equals(b.dimension) && a.x == b.x && a.y == b.y && a.z == b.z;
    }

    /** @return был ли такой указатель */
    public static synchronized boolean remove(ResourceLocation id) {
        return ENTRIES.remove(id) != null;
    }

    /** Снимает все указатели мода по пространству его id. */
    public static synchronized void removeAll(String namespace) {
        ENTRIES.keySet().removeIf(id -> id.getNamespace().equals(namespace));
    }

    /** Стоит ли указатель: виден он сейчас или ждёт (другое измерение, игрок уже на месте, место занято важнейшими). */
    public static synchronized boolean has(ResourceLocation id) {
        return ENTRIES.containsKey(id);
    }

    public static synchronized @Nullable Pointer get(ResourceLocation id) {
        Entry e = ENTRIES.get(id);
        return e == null ? null : e.pointer;
    }

    /** Что показывается в этом измерении сейчас, по порядку важности, не больше {@link #LIMIT}. Выключатель игрока не учтён. */
    public static synchronized List<Pointer> shown(ResourceKey<Level> dimension) {
        if (ENTRIES.isEmpty()) return List.of();
        long now = System.currentTimeMillis();
        List<Entry> found = new ArrayList<>();
        for (Entry e : ENTRIES.values()) {
            if (!e.arrived && e.pointer.alive(now) && e.pointer.dimension.equals(dimension)) found.add(e);
        }
        found.sort(Comparator.<Entry>comparingInt(e -> -e.pointer.priority).thenComparingLong(e -> -e.order));
        List<Pointer> out = new ArrayList<>(LIMIT);
        for (int i = 0; i < Math.min(LIMIT, found.size()); i++) out.add(found.get(i).pointer);
        return out;
    }

    /** Ставил ли указатели хоть один мод за эту игру: тогда у окна «Расположение на экране» есть их строка. */
    public static boolean everUsed() {
        return used;
    }

    // --- для ядра ---

    /** Стоит ли у этого места видимый указатель: подпись мода там была бы второй. Зовёт {@link Labels#visible}. */
    static boolean covers(ResourceKey<Level> dimension, double x, double y, double z) {
        synchronized (Pointers.class) {
            if (ENTRIES.isEmpty()) return false;
        }
        if (Anchors.pointerPlace() == Anchors.PointerPlace.OFF) return false;
        for (Pointer p : shown(dimension)) if (p.distance(x, y, z) < SAME_PLACE) return true;
        return false;
    }

    /** Тик клиента, зовёт загрузчиковая часть ядра. */
    public static void clientTick() {
        var player = Minecraft.getInstance().player;
        if (player != null) tick(System.currentTimeMillis(), player.level().dimension(), player.getX(), player.getY(), player.getZ());
    }

    /** Срок и приход: просроченные уходят, дошедший игрок снимает указатель или прячет его до {@link Pointer#returnsAt()}. */
    static void tick(long now, ResourceKey<Level> dimension, double x, double y, double z) {
        List<Runnable> arrivals = null;
        synchronized (Pointers.class) {
            if (ENTRIES.isEmpty()) return;
            for (var it = ENTRIES.values().iterator(); it.hasNext(); ) {
                Entry e = it.next();
                Pointer p = e.pointer;
                if (!p.alive(now)) {
                    it.remove();
                    continue;
                }
                if (!p.dimension.equals(dimension)) continue;
                double d = p.distance(x, y, z);
                if (e.arrived) {
                    if (d > p.returnsAt) e.arrived = false;
                } else if (d <= p.radius) {
                    if (p.returnsAt > 0) e.arrived = true;
                    else it.remove();
                    if (p.onArrive != null) {
                        if (arrivals == null) arrivals = new ArrayList<>();
                        arrivals.add(p.onArrive);
                    }
                }
            }
        }
        // вне замка и обхода: мод может тут же поставить следующий указатель
        if (arrivals != null) arrivals.forEach(Runnable::run);
    }

    /** Выход из мира: указатели прежнего мира никуда не ведут. Зовёт загрузчиковая часть ядра. */
    public static synchronized void clear() {
        ENTRIES.clear();
    }

    /** Указатель. Собирается {@link #builder(ResourceLocation)}. Не запись: в 1.x к строителю можно добавлять поля. */
    public static final class Pointer {
        private final ResourceLocation id;
        private final ResourceKey<Level> dimension;
        private final double x, y, z;
        private final Component name;
        private final int color, priority;
        private final float radius, returnsAt;
        private final long until;
        private final @Nullable Runnable onArrive;

        private Pointer(Builder b) {
            this.id = b.id;
            this.dimension = Objects.requireNonNull(b.dimension, "A pointer needs a place: pos(dimension, x, y, z)");
            this.x = b.x;
            this.y = b.y;
            this.z = b.z;
            this.name = b.name;
            this.color = b.color;
            this.priority = b.priority;
            this.radius = b.radius;
            this.returnsAt = b.returnsAt <= 0 ? 0 : Math.max(b.returnsAt, b.radius + 2);
            this.until = b.until;
            this.onArrive = b.onArrive;
        }

        public static Builder builder(ResourceLocation id) {
            return new Builder(Objects.requireNonNull(id));
        }

        public ResourceLocation id() { return id; }
        public ResourceKey<Level> dimension() { return dimension; }
        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
        public Component name() { return name; }
        /** Цвет ARGB стрелки и рамки. */
        public int color() { return color; }
        public int priority() { return priority; }
        public float radius() { return radius; }
        public float returnsAt() { return returnsAt; }
        /** Когда указатель гаснет (мс эпохи), 0: не гаснет. */
        public long until() { return until; }

        public boolean alive(long now) { return until <= 0 || now < until; }

        double distance(double px, double py, double pz) {
            double dx = x - px, dy = y - py, dz = z - pz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        public static final class Builder {
            private final ResourceLocation id;
            private @Nullable ResourceKey<Level> dimension;
            private double x, y, z;
            private Component name = Component.empty();
            private int color = COLOR_DEFAULT, priority;
            private float radius = RADIUS_DEFAULT, returnsAt;
            private long until;
            private @Nullable Runnable onArrive;

            private Builder(ResourceLocation id) {
                this.id = id;
            }

            public Builder pos(ResourceKey<Level> dimension, double x, double y, double z) {
                this.dimension = Objects.requireNonNull(dimension);
                this.x = x;
                this.y = y;
                this.z = z;
                return this;
            }

            /** Место, которое отдал мод ({@link Places}): измерение, точка, его имя и радиус, если они заданы. */
            public Builder at(Places.Place place) {
                pos(place.dimension(), place.x(), place.y(), place.z());
                if (place.name() != null) name = place.name();
                if (place.radius() > 0) radius = place.radius();
                return this;
            }

            /** Два-три слова: «скала с железом». Без имени остаются стрелка и расстояние. */
            public Builder name(Component name) { this.name = Objects.requireNonNull(name); return this; }
            public Builder color(int argb) { this.color = argb; return this; }
            /** Больше: важнее. По умолчанию 0; кнопке «Показать», которую игрок нажал сам, подходит 10. */
            public Builder priority(int priority) { this.priority = priority; return this; }
            /** Ближе этого, в блоках, игрок дошёл. */
            public Builder radius(float blocks) { this.radius = Math.max(0.5f, blocks); return this; }
            /** Не уходить насовсем, когда игрок дошёл, а вернуться, когда он снова дальше {@code blocks}. 0: уйти насовсем. */
            public Builder returnsAt(float blocks) { this.returnsAt = blocks; return this; }
            /** Гаснет через {@code seconds} от сейчас. */
            public Builder lifetime(double seconds) { return until(System.currentTimeMillis() + Math.round(seconds * 1000)); }
            /** Гаснет в момент {@code epochMillis}. */
            public Builder until(long epochMillis) { this.until = epochMillis; return this; }
            /** Что сделать, когда игрок дошёл: главный поток клиента. */
            public Builder onArrive(@Nullable Runnable action) { this.onArrive = action; return this; }

            public Pointer build() {
                return new Pointer(this);
            }
        }
    }
}
