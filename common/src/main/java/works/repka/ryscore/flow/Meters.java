package works.repka.ryscore.flow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;
import works.repka.ryscore.RYSCore;

/**
 * Счётчики на экране (1.26, предварительный): игрок закрепляет машину, цель или слой и видит строку с темпом и
 * состоянием, не открывая окно. Счётчик общий для семьи: моды только отвечают, что показать, остальное делает ядро.
 *
 * <p>Сервер. Мод регистрирует источник ({@link #register}) и отвечает на {@link Source#meter} готовой строкой
 * ({@link Meter}). Ядро раз в секунду спрашивает источники обо всём, что закрепил игрок, и шлёт ему один пакет на все
 * строки. Источник, бросивший исключение, пропускается (одна запись в лог). Источника нет на сервере: строка просто не
 * отвечает и на экране её нет.
 *
 * <p>Клиент. Кнопка мода закрепляет и открепляет ({@link #pin}, {@link #unpin}), закреплённое ядро хранит в
 * {@code config/ryscore/meters.json} по миру или серверу. Виджет {@code ryscore:meters} рисует ядро через реестр HUD
 * ({@code ui.Anchors.Widget}), до {@link #LIMIT} строк. Щелчок по строке при открытом чате или окне «Расположение на экране»
 * выполняет её действие ({@link #action}), правая кнопка снимает строку с экрана.
 *
 * <pre>{@code
 * // сервер, конструктор мода
 * Meters.register(SOURCE, (player, key) -> {
 *     Drill d = Drills.find(player.server, key);
 *     return d == null ? null : Meter.builder(SOURCE, key).title(d.name()).value(d.flow()).norm(d.norm())
 *         .unit(Component.literal("мБ")).state(Meter.State.OK, Component.literal("держит норму")).build();
 * });
 * // клиент, кнопка «На экран»
 * if (Meters.isPinned(SOURCE, key)) Meters.unpin(SOURCE, key); else Meters.pin(SOURCE, key);
 * }</pre>
 */
@Preview(until = "rysmachines 1.0")
public final class Meters {
    /** Строк на экране не больше стольких; столько же закреплённого хранится. */
    public static final int LIMIT = 6;
    /** Длина ключа строки, символов. */
    public static final int KEY_MAX = 256;
    /** Id виджета в окне «Расположение на экране». */
    public static final String WIDGET = "ryscore:meters";
    /**
     * Действие ядра «показать место»: если стоит карта ({@code map.MapApi}), открывает её на {@link Meter#place()};
     * без карты ничего не делает.
     */
    public static final ResourceLocation SHOW_PLACE = ResourceLocation.fromNamespaceAndPath(RYSCore.MOD_ID, "show_place");

    private static final Map<ResourceLocation, Source> SOURCES = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Action> ACTIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, List<Pin>> PINS = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> FAILED = ConcurrentHashMap.newKeySet();

    /** Шлёт пакет игроку: ставит загрузчиковая часть ядра. */
    public static volatile BiConsumer<ServerPlayer, MetersNet.Update> toPlayer = (p, u) -> {};
    /** Шлёт закреплённое серверу, если сервер его знает: ставит загрузчиковая часть ядра. */
    public static volatile Consumer<MetersNet.Pins> toServer = p -> {};

    private Meters() {}

    /** Закреплённая строка: источник и ключ. Маленькая неизменяемая пара. */
    public record Pin(ResourceLocation source, String key) {
        public Pin {
            Objects.requireNonNull(source);
            Objects.requireNonNull(key);
        }
    }

    /** Ответ мода на сервере. Зовётся из потока сервера раз в секунду на каждую закреплённую строку игрока. */
    @FunctionalInterface
    public interface Source {
        /** Строка для игрока; null: такого нет или игроку это не показывать. */
        @Nullable Meter meter(ServerPlayer player, String key);
    }

    /** Действие по щелчку на клиенте. {@code args}: копия данных строки. */
    @FunctionalInterface
    public interface Action {
        void run(Meter meter, CompoundTag args);
    }

    // ---- сервер ----

    /** Источник строк; тот же id заменяет прежний. Можно звать до запуска сервера, например в конструкторе мода. */
    public static void register(ResourceLocation source, Source src) {
        SOURCES.put(Objects.requireNonNull(source), Objects.requireNonNull(src));
    }

    public static void unregister(ResourceLocation source) {
        SOURCES.remove(source);
    }

    /** Зарегистрирован ли источник на этой стороне. */
    public static boolean registered(ResourceLocation source) {
        return SOURCES.containsKey(source);
    }

    /** Закреплённое игроком, как его прислал клиент. */
    public static List<Pin> pinsOf(UUID player) {
        return PINS.getOrDefault(player, List.of());
    }

    /** Пакет клиента: что игрок закрепил. Сразу отвечает строками, чтобы новая строка появилась без ожидания. */
    public static void receivePins(ServerPlayer player, List<Pin> pins) {
        List<Pin> clean = clean(pins);
        if (clean.isEmpty()) PINS.remove(player.getUUID());
        else PINS.put(player.getUUID(), clean);
        toPlayer.accept(player, new MetersNet.Update(answer(player, clean)));
    }

    /** Раз в тик с сервера: каждые 20 тиков игрокам с закреплённым уходит по одному пакету. */
    public static void serverTick(MinecraftServer server) {
        if (PINS.isEmpty() || server.getTickCount() % 20 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            List<Pin> pins = PINS.get(p.getUUID());
            if (pins == null || pins.isEmpty()) continue;
            toPlayer.accept(p, new MetersNet.Update(answer(p, pins)));
        }
    }

    /** Игрок вышел. */
    public static void forget(UUID player) {
        PINS.remove(player);
    }

    /** Сервер остановлен: закреплённое игроков забывается, при входе клиент пришлёт его снова. */
    public static void clearServer() {
        PINS.clear();
        FAILED.clear();
    }

    /** Без повторов, не больше {@link #LIMIT}, ключи не длиннее {@link #KEY_MAX}. */
    static List<Pin> clean(List<Pin> pins) {
        Map<Pin, Boolean> seen = new LinkedHashMap<>();
        for (Pin p : pins) {
            if (p == null || p.key().length() > KEY_MAX) continue;
            seen.putIfAbsent(p, true);
            if (seen.size() >= LIMIT) break;
        }
        return List.copyOf(seen.keySet());
    }

    /**
     * Ответы источников по порядку закрепления: то, что ядро шлёт игроку раз в секунду (для проверок и отладки). Нет
     * источника или он ответил null: строки нет. Источник, бросивший исключение, пропускается, в лог идёт одна запись на
     * источник. Звать из потока сервера.
     */
    public static List<Meter> answer(@Nullable ServerPlayer player, List<Pin> pins) {
        List<Meter> out = new ArrayList<>(pins.size());
        for (Pin pin : pins) {
            Source src = SOURCES.get(pin.source());
            if (src == null) continue;
            try {
                Meter m = src.meter(player, pin.key());
                if (m != null) out.add(m.withKey(pin.source(), pin.key()));
            } catch (RuntimeException e) {
                if (FAILED.add(pin.source())) RYSCore.LOG.error("Meter source {} failed", pin.source(), e);
            }
            if (out.size() >= LIMIT) break;
        }
        return out;
    }

    // ---- клиент ----

    /** Действие по щелчку на клиенте; тот же id заменяет прежнее. {@link #SHOW_PLACE} есть в ядре сразу. */
    public static void action(ResourceLocation id, Action action) {
        ACTIONS.put(Objects.requireNonNull(id), Objects.requireNonNull(action));
    }

    static @Nullable Action actionOf(@Nullable ResourceLocation id) {
        return id == null ? null : ACTIONS.get(id);
    }

    /**
     * Закрепить строку на экране этого мира или сервера. Ложь, если уже закреплено {@link #LIMIT}; уже закреплённая
     * строка остаётся на месте и даёт истину.
     */
    public static boolean pin(ResourceLocation source, String key) {
        return MetersClient.pin(new Pin(source, key));
    }

    public static void unpin(ResourceLocation source, String key) {
        MetersClient.unpin(new Pin(source, key));
    }

    /** Закреплённое в этом мире по порядку. */
    public static List<Pin> pinned() {
        return MetersClient.pinned();
    }

    public static boolean isPinned(ResourceLocation source, String key) {
        return MetersClient.pinned().contains(new Pin(source, key));
    }

    // ---- для загрузчиковой части ядра (модам не вызывать) ----

    /** Запуск клиента: виджет {@link #WIDGET} в реестре HUD и действие {@link #SHOW_PLACE}. */
    public static void clientStart() {
        MetersClient.register();
    }

    /** Клиент вошёл в мир: закреплённое этого мира уходит серверу. */
    public static void clientJoined() {
        MetersClient.joined();
    }

    /** Клиент вышел из мира. */
    public static void clientLeft() {
        MetersClient.left();
    }

    /** Пакет сервера со строками. */
    public static void clientReceive(MetersNet.Update update) {
        MetersClient.receive(update);
    }

    /** Щелчок в открытом окне, координаты в единицах интерфейса; истина, если он попал в строку виджета. */
    public static boolean clientClick(double mx, double my, int button) {
        return MetersClient.click(mx, my, button);
    }

    /** Последний ответ сервера по строке; null, если ответа нет. */
    public static @Nullable Meter latest(ResourceLocation source, String key) {
        return MetersClient.latest(new Pin(source, key));
    }
}
