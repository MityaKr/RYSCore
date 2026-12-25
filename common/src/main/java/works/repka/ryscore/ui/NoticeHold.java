package works.repka.ryscore.ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Очередь придержанных уведомлений (1.33): пока открыто окно семьи во весь экран, чужие неважные ждут здесь и показываются,
 * когда оно закроется. Без игры, под JUnit. Тот же ключ заменяет прежнее, как у видимых. Сверх предела самое лёгкое и старое
 * остаётся только числом: «Ещё уведомлений: N».
 */
final class NoticeHold<T> {
    static final int LIMIT = 6;

    private record Entry<T>(String key, int weight, T value) {}

    private final int limit;
    private final List<Entry<T>> entries = new ArrayList<>();
    /** Ключи свёрнутых: одно и то же дважды в счёт не идёт. */
    private final Set<String> folded = new HashSet<>();

    NoticeHold() {
        this(LIMIT);
    }

    NoticeHold(int limit) {
        this.limit = limit;
    }

    /** Ставит в конец очереди. {@code weight}: больше значит важнее, сворачивается последним. */
    void add(String source, String id, int weight, T value) {
        String key = key(source, id);
        remove(source, id);
        entries.add(new Entry<>(key, weight, value));
        if (entries.size() <= limit) return;
        Entry<T> least = entries.getFirst();
        for (Entry<T> e : entries) if (e.weight() < least.weight()) least = e;
        entries.remove(least);
        folded.add(least.key());
    }

    /** Уведомление убрали или показали иначе. @return было ли оно в очереди */
    boolean remove(String source, String id) {
        String key = key(source, id);
        boolean counted = folded.remove(key);
        return entries.removeIf(e -> e.key().equals(key)) || counted;
    }

    /** Ждёт ли уведомление целиком (свёрнутое в число уже не покажется). */
    boolean contains(String source, String id) {
        String key = key(source, id);
        for (Entry<T> e : entries) if (e.key().equals(key)) return true;
        return false;
    }

    /** Забирает по порядку прихода всё, что можно показать; остальное ждёт дальше. */
    List<T> drain(Predicate<T> ready) {
        List<T> out = new ArrayList<>();
        entries.removeIf(e -> {
            if (!ready.test(e.value())) return false;
            out.add(e.value());
            return true;
        });
        return out;
    }

    /** Сколько свернулось в число; счёт начинается заново. */
    int takeFolded() {
        int n = folded.size();
        folded.clear();
        return n;
    }

    boolean isEmpty() {
        return entries.isEmpty() && folded.isEmpty();
    }

    int size() {
        return entries.size();
    }

    int folded() {
        return folded.size();
    }

    void clear() {
        entries.clear();
        folded.clear();
    }

    private static String key(String source, String id) {
        return source + "/" + id;
    }

    /**
     * Относится ли источник уведомления к окну: пакет окна назван именем источника ({@code corebreaker}) или с «rys» впереди
     * ({@code quests} и {@code works.repka.rysquests}). Земля живёт в окне карты и карта в окне земли, поэтому они свои друг другу.
     */
    static boolean own(String screenClass, String source) {
        List<String> names = switch (source) {
            case Notice.MAP, Notice.CLAIMS -> List.of("rysmap", "rysclaims");
            case Notice.SCOPE -> List.of("rysindex", "ryscope");
            default -> List.of(source.toLowerCase(Locale.ROOT), "rys" + source.toLowerCase(Locale.ROOT));
        };
        String[] parts = screenClass.toLowerCase(Locale.ROOT).split("\\.");
        // последняя часть это имя класса, а не пакет
        for (int i = 0; i < parts.length - 1; i++) if (names.contains(parts[i])) return true;
        return false;
    }
}
