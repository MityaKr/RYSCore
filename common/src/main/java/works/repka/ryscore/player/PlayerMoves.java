package works.repka.ryscore.player;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;
import works.repka.ryscore.RYSCore;
import works.repka.ryscore.perm.Roles;

/**
 * Перенос игрока на новый UUID (1.34): {@code /rys player move <старый> <новый>}. Нужен, когда у человека сменился UUID:
 * ник без лицензии, переключение {@code online-mode}, мир из одиночной игры на сервере. Моды семьи не знают друг о друге:
 * каждый регистрирует {@link Provider}, команду, показ, копию, порядок и итог держит ядро.
 *
 * <p><b>Как идёт.</b> Сначала показ: каждый мод говорит, что нашёл у старого и что уже есть у нового, ничего не меняя.
 * После подтверждения ядро сбрасывает данные мира на диск, копирует затрагиваемые файлы в
 * {@code <мир>/rys/backup/player-<время>/} и зовёт {@link Provider#move} по порядку. Сбой одного мода не мешает остальным.
 * Оба игрока не в сети: это ядро проверило. Всё идёт в потоке сервера.
 *
 * <p><b>Правила мода.</b>
 * <ol>
 *   <li>{@link Provider#preview} ничего не меняет.</li>
 *   <li>{@link Provider#move} сначала всё считает и только потом меняет: исключение значит «не тронуто».</li>
 *   <li>Повтор безопасен: у старого уже ничего нет, показ отвечает {@link Findings#nothing()}.</li>
 *   <li>Своё у нового без {@link Context#replace()} не затирается: {@link Findings#conflict}.</li>
 *   <li>Личное (соло) в модах хранится под UUID игрока, оно переходит под новый. Id команды из нескольких человек не
 *       меняется, поэтому командное трогает только мод команд, без событий входа и выхода.</li>
 * </ol>
 */
@Preview
public final class PlayerMoves {
    /** Метка строк в логе. */
    public static final String TAG = "[rys-player]";
    static final String REPORT_FILE = "player-move.txt";

    private static final Map<String, Provider> PROVIDERS = new LinkedHashMap<>();
    /** Моды, которым переносить нечего. */
    private static final Set<String> NOTHING = new HashSet<>();
    private static volatile Supplier<Map<String, String>> family = Map::of;
    private static volatile Consumer<MinecraftServer> saver = s -> {};

    private PlayerMoves() {}

    /** Что мод переносит за игроком. Новые методы контракта всегда с ответом по умолчанию. */
    public interface Provider {
        /** Id мода: по нему ядро знает, что мод переносить умеет. */
        String modId();

        /** Имя части, если мод даёт их несколько ({@code rysmap:homes}); обычно это id мода. */
        default String id() {
            return modId();
        }

        /** Как часть названа в чате: «Команды», «Земля». По умолчанию имя мода. */
        default Component name() {
            return Component.literal(family.get().getOrDefault(modId(), modId()));
        }

        /** Порядок: файлы игры 0, команды 10, квесты 20, земля 30, карта 40, остальные 100. */
        default int order() {
            return 100;
        }

        /**
         * Файлы и папки, которые затронет перенос, относительно папки мира: ядро скопирует их до него.
         * {@code data/rys*.dat} копируются всегда, их называть не нужно.
         */
        default List<String> files(Context c) {
            return List.of();
        }

        /** Записать на диск то, что мод держит в памяти мимо {@code SavedData}: зовётся перед копией. */
        default void flush(Context c) throws Exception {}

        /** Что есть у старого и у нового. Ничего не меняет. Исключение: часть не переносится, причина видна оператору. */
        Findings preview(Context c) throws Exception;

        /**
         * Переносит. Зовётся, только если {@link #preview} нашёл что переносить и конфликта нет или выбрана замена.
         * {@code null} значит «готово, добавить нечего».
         */
        @Nullable
        Report move(Context c) throws Exception;

        /** Ники, которые мод помнит в данных мира: по ним оператор может назвать давно не заходившего. */
        default Map<UUID, String> names(MinecraftServer server) {
            return Map.of();
        }
    }

    /** Кого и куда переносят. */
    public static final class Context {
        private final @Nullable MinecraftServer server;
        private final Path worldDir;
        private final @Nullable Path backupDir;
        private final UUID from, to;
        private final String fromName, toName;
        private final boolean replace;
        private final @Nullable UUID operator;
        private final String operatorName;

        Context(@Nullable MinecraftServer server, Path worldDir, @Nullable Path backupDir, UUID from, String fromName, UUID to, String toName, boolean replace) {
            this(server, worldDir, backupDir, from, fromName, to, toName, replace, null, "");
        }

        private Context(@Nullable MinecraftServer server, Path worldDir, @Nullable Path backupDir, UUID from, String fromName, UUID to, String toName, boolean replace,
                        @Nullable UUID operator, String operatorName) {
            this.server = server;
            this.worldDir = worldDir;
            this.backupDir = backupDir;
            this.from = from;
            this.to = to;
            this.fromName = fromName;
            this.toName = toName;
            this.replace = replace;
            this.operator = operator;
            this.operatorName = operatorName;
        }

        /** Сервер; {@code null} только в проверках без игры. */
        public MinecraftServer server() {
            return server;
        }

        public Path worldDir() {
            return worldDir;
        }

        /** Копия этого переноса, пути внутри как в папке мира. При показе {@code null}. */
        public @Nullable Path backupDir() {
            return backupDir;
        }

        public UUID from() {
            return from;
        }

        public UUID to() {
            return to;
        }

        /** Ник старого или первые знаки UUID, если ник неизвестен. */
        public String fromName() {
            return fromName;
        }

        public String toName() {
            return toName;
        }

        /** Оператор попросил заменить то, что уже есть у нового. */
        public boolean replace() {
            return replace;
        }

        /** Кто подтвердил перенос (1.34.1). {@code null} у консоли и при показе. */
        public @Nullable UUID operator() {
            return operator;
        }

        /** Имя подтвердившего (1.34.1), у консоли {@code Server}. При показе пустое. */
        public String operatorName() {
            return operatorName;
        }

        Context backup(Path dir) {
            return new Context(server, worldDir, dir, from, fromName, to, toName, replace, operator, operatorName);
        }

        Context confirmed(@Nullable UUID by, String name) {
            return new Context(server, worldDir, backupDir, from, fromName, to, toName, replace, by, name);
        }
    }

    /** Ответ {@link Provider#preview}. Строки короткие: ядро перечисляет их через запятую. */
    public static final class Findings {
        private final List<Component> found = new ArrayList<>(), kept = new ArrayList<>(), conflict = new ArrayList<>();
        private @Nullable Component refusal;

        private Findings() {}

        /** У старого ничего нет: переносить нечего. */
        public static Findings nothing() {
            return new Findings();
        }

        /** Что переедет: «команда VENIK, лидер», «чанков: 133». */
        public static Findings found(Component what) {
            return new Findings().andFound(what);
        }

        public Findings andFound(Component what) {
            found.add(what);
            return this;
        }

        /** Что есть у нового и останется при нём: части сложатся («домов: 2»). Переносу не мешает. */
        public Findings kept(Component what) {
            kept.add(what);
            return this;
        }

        /** Что есть у нового и сложить нельзя («своя команда ALPHA»): без замены часть не переедет. */
        public Findings conflict(Component what) {
            conflict.add(what);
            return this;
        }

        /** Перенести нельзя и с заменой, причина словами. */
        public Findings refuse(Component why) {
            refusal = why;
            return this;
        }

        List<Component> found() {
            return found;
        }

        List<Component> keptLines() {
            return kept;
        }

        List<Component> conflicts() {
            return conflict;
        }

        @Nullable Component refusal() {
            return refusal;
        }
    }

    /** Ответ {@link Provider#move}: что сделано и что осталось. */
    public static final class Report {
        private final List<Component> lines = new ArrayList<>(), left = new ArrayList<>();

        public static Report create() {
            return new Report();
        }

        /** Что сделано. Без строк ядро повторит найденное при показе. */
        public Report line(Component text) {
            lines.add(text);
            return this;
        }

        /** Что осталось у старого и почему: итог будет «перенесено не всё». */
        public Report left(Component text) {
            left.add(text);
            return this;
        }

        List<Component> lines() {
            return lines;
        }

        List<Component> leftLines() {
            return left;
        }
    }

    /** Кому интересно, что перенос закончен (1.34.1): журнал, уведомления. */
    public interface Listener {
        /**
         * Зовётся один раз на подтверждённый перенос, после всех модов, в потоке сервера, даже если что-то не вышло. Копия не
         * получилась, ничего не тронуто: не зовётся. Исключение отсюда перенос не портит, оно уходит в лог.
         */
        void onMoved(Done done);
    }

    /** Чем закончился перенос. Каждая часть с данными у старого стоит ровно в одном списке; где у старого пусто, части нет. */
    public static final class Done {
        private final Context context;
        private final List<Part> moved = new ArrayList<>(), partial = new ArrayList<>(), skipped = new ArrayList<>(), failed = new ArrayList<>();

        private Done(Context context, List<Outcome> outcomes) {
            this.context = context;
            for (Outcome o : outcomes) {
                List<Part> to = switch (o.status()) {
                    case MOVED -> moved;
                    case PARTIAL -> partial;
                    case SKIPPED -> skipped;
                    case FAILED -> failed;
                    case NOTHING -> null;
                };
                if (to != null) to.add(new Part(o));
            }
        }

        /** От кого, кому, кто подтвердил, где копия. */
        public Context context() {
            return context;
        }

        /** Переехало целиком; {@link Part#lines()}: что. */
        public List<Part> moved() {
            return Collections.unmodifiableList(moved);
        }

        /** Переехало не всё; строки: что осталось. */
        public List<Part> partial() {
            return Collections.unmodifiableList(partial);
        }

        /** Не тронуто: у нового своё или мод отказался; строки: почему. */
        public List<Part> skipped() {
            return Collections.unmodifiableList(skipped);
        }

        /** Сбой; строка с ошибкой. */
        public List<Part> failed() {
            return Collections.unmodifiableList(failed);
        }
    }

    /** Часть итога: чья и что с ней. */
    public static final class Part {
        private final String modId, id;
        private final Component name;
        private final List<Component> lines;

        private Part(Outcome o) {
            Provider p = o.entry().provider();
            modId = p.modId();
            id = p.id();
            name = o.entry().name();
            lines = o.error().isEmpty() ? o.lines() : List.of(Component.literal(o.error()));
        }

        /** Id мода; у файлов самой игры {@code minecraft}. */
        public String modId() {
            return modId;
        }

        public String id() {
            return id;
        }

        public Component name() {
            return name;
        }

        public List<Component> lines() {
            return lines;
        }
    }

    // ---- реестр ----

    private static final List<Listener> LISTENERS = new ArrayList<>();

    /** Слушать конец переноса (1.34.1). Звать в конструкторе мода; тот же слушатель второй раз не добавляется. */
    public static void listen(Listener listener) {
        Objects.requireNonNull(listener, "listener");
        synchronized (LISTENERS) {
            if (!LISTENERS.contains(listener)) LISTENERS.add(listener);
        }
    }

    /** Регистрирует перенос. Звать в конструкторе мода; тот же {@link Provider#id()} заменяет прежний. */
    public static void register(Provider provider) {
        Objects.requireNonNull(provider.modId(), "modId");
        synchronized (PROVIDERS) {
            PROVIDERS.put(Objects.requireNonNull(provider.id(), "id"), provider);
        }
    }

    /** Мод не хранит на сервере ничего под UUID игрока: в итоге о нём не пишут «не переносит». */
    public static void nothingToMove(String modId) {
        synchronized (PROVIDERS) {
            NOTHING.add(modId);
        }
    }

    static List<Provider> providers() {
        List<Provider> out;
        synchronized (PROVIDERS) {
            out = new ArrayList<>(PROVIDERS.values());
        }
        out.addAll(GameFiles.ALL);
        out.sort(Comparator.comparingInt(PlayerMoves::orderOf).thenComparing(Provider::id));
        return out;
    }

    private static int orderOf(Provider p) {
        try {
            return p.order();
        } catch (Throwable t) {
            return 100;
        }
    }

    /**
     * Ставит точка входа ядра, модам не звать.
     *
     * @param mods загруженные моды, которые стоят на ядре: id и имя
     * @param save сбросить данные мира на диск и дождаться записи
     */
    public static void loader(Supplier<Map<String, String>> mods, Consumer<MinecraftServer> save) {
        family = Objects.requireNonNull(mods);
        saver = Objects.requireNonNull(save);
    }

    /** Для проверок: пустой реестр. */
    static void reset() {
        synchronized (PROVIDERS) {
            PROVIDERS.clear();
            NOTHING.clear();
        }
        synchronized (LISTENERS) {
            LISTENERS.clear();
        }
        family = Map::of;
        saver = s -> {};
    }

    /** Моды на ядре, которые о переносе ничего не сказали: имена по алфавиту. */
    private static List<String> silent() {
        Map<String, String> mods = new LinkedHashMap<>(family.get());
        synchronized (PROVIDERS) {
            for (Provider p : PROVIDERS.values()) mods.remove(p.modId());
            NOTHING.forEach(mods::remove);
        }
        return mods.values().stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    // ---- план ----

    enum State {
        /** У старого ничего нет. */
        NOTHING,
        /** Переедет. */
        READY,
        /** У нового своё: переедет только с заменой. */
        CONFLICT,
        /** Мод переносить отказался. */
        REFUSED,
        /** Показ не удался: часть не трогаем. */
        FAILED
    }

    record Entry(Provider provider, Component name, State state, Findings preview, String error) {
        boolean goes(boolean replace) {
            return state == State.READY || state == State.CONFLICT && replace;
        }
    }

    /** Показ: что переедет по каждому моду. Ничего не меняет. */
    record Plan(Context context, List<Entry> entries, List<String> silent) {
        boolean anything() {
            return entries.stream().anyMatch(e -> e.goes(context.replace()));
        }

        boolean conflicts() {
            return entries.stream().anyMatch(e -> e.state() == State.CONFLICT);
        }

        /** Обещает ли план то же, что показанный: за время раздумий у игроков могло что-то измениться. */
        boolean sameAs(Plan o) {
            if (!context.from().equals(o.context.from()) || !context.to().equals(o.context.to()) || context.replace() != o.context.replace()) return false;
            if (entries.size() != o.entries.size()) return false;
            for (int i = 0; i < entries.size(); i++) {
                Entry a = entries.get(i), b = o.entries.get(i);
                if (!a.provider().id().equals(b.provider().id()) || a.state() != b.state()) return false;
            }
            return true;
        }
    }

    static Plan plan(Context c) {
        List<Entry> out = new ArrayList<>();
        for (Provider p : providers()) {
            Component name = nameOf(p);
            try {
                Findings v = p.preview(c);
                if (v == null) v = Findings.nothing();
                State s = v.refusal() != null ? State.REFUSED : v.found().isEmpty() ? State.NOTHING : v.conflicts().isEmpty() ? State.READY : State.CONFLICT;
                out.add(new Entry(p, name, s, v, ""));
            } catch (Throwable t) {
                RYSCore.LOG.warn("{} {}: preview failed", TAG, p.id(), t);
                out.add(new Entry(p, name, State.FAILED, Findings.nothing(), reason(t)));
            }
        }
        return new Plan(c, List.copyOf(out), silent());
    }

    private static Component nameOf(Provider p) {
        try {
            Component n = p.name();
            if (n != null) return n;
        } catch (Throwable t) {
            RYSCore.LOG.warn("{} {}: no name", TAG, p.id(), t);
        }
        return Component.literal(p.id());
    }

    static String reason(Throwable t) {
        String m = t.getMessage();
        return m == null || m.isBlank() ? t.getClass().getSimpleName() : m;
    }

    // ---- перенос ----

    enum Status { MOVED, PARTIAL, SKIPPED, NOTHING, FAILED }

    record Outcome(Entry entry, Status status, List<Component> lines, String error) {}

    /** Итог. {@code error} не пустой, если копия не вышла и ничего не тронуто. */
    record Result(Plan plan, List<Outcome> outcomes, @Nullable Path backup, String error) {
        boolean clean() {
            return error.isEmpty() && outcomes.stream().noneMatch(o -> o.status() == Status.FAILED || o.status() == Status.PARTIAL);
        }
    }

    static Result apply(Plan plan) {
        return apply(plan, null, "");
    }

    /** @param by кто подтвердил, {@code null} у консоли */
    static Result apply(Plan plan, @Nullable UUID by, String byName) {
        Context c = plan.context().confirmed(by, byName);
        Path dir;
        try {
            saver.accept(c.server());
            dir = backupDir(c.worldDir());
            copyOwn(c.worldDir(), dir);
            // до первой перемены: упади сервер посреди переноса, строка скажет, что начато и где копия
            report(c, byName, PlayerMoveText.tr("report.started", "started, backup: %s", relative(c, dir)).getString() + " ===\n");
        } catch (Throwable t) {
            RYSCore.LOG.error("{} backup failed, nothing moved", TAG, t);
            return new Result(plan, List.of(), null, reason(t));
        }
        Context live = c.backup(dir);
        // сначала копии всех, потом первый перенос: копия снята с нетронутого мира
        Map<Entry, String> broken = new LinkedHashMap<>();
        for (Entry e : plan.entries()) {
            if (!e.goes(c.replace())) continue;
            try {
                e.provider().flush(live);
                for (String f : e.provider().files(live)) copy(c.worldDir(), dir, f);
            } catch (Throwable t) {
                RYSCore.LOG.error("{} {}: backup failed, not moved", TAG, e.provider().id(), t);
                broken.put(e, reason(t));
            }
        }
        List<Outcome> out = new ArrayList<>();
        boolean banLost = false;
        for (Entry e : plan.entries()) {
            Outcome o = broken.containsKey(e) ? new Outcome(e, Status.FAILED, List.of(), broken.get(e))
                : banLost && e.goes(c.replace()) ? new Outcome(e, Status.FAILED, List.of(), PlayerMoveText.tr("ban.first", "the ban did not move, so this was not touched").getString())
                : move(e, live);
            out.add(o);
            banLost |= o.status() == Status.FAILED && e.provider() instanceof GameBans;
        }
        Roles.invalidate(c.from());
        Roles.invalidate(c.to());
        // до записи мира: что слушатель поменял у себя, ляжет на диск вместе с перенесённым
        tell(new Done(live, out));
        try {
            saver.accept(c.server());
        } catch (Throwable t) {
            RYSCore.LOG.error("{} moved, but the world was not saved right away", TAG, t);
        }
        Result r = new Result(plan, List.copyOf(out), dir, "");
        write(r, byName);
        return r;
    }

    private static void tell(Done done) {
        List<Listener> all;
        synchronized (LISTENERS) {
            all = List.copyOf(LISTENERS);
        }
        for (Listener l : all) {
            try {
                l.onMoved(done);
            } catch (Throwable t) {
                RYSCore.LOG.error("{} listener {} failed, the move itself is done", TAG, l.getClass().getName(), t);
            }
        }
    }

    private static Outcome move(Entry e, Context c) {
        if (e.state() == State.NOTHING) return new Outcome(e, Status.NOTHING, List.of(), "");
        if (e.state() == State.FAILED) return new Outcome(e, Status.FAILED, List.of(), e.error());
        if (!e.goes(c.replace())) return new Outcome(e, Status.SKIPPED, e.preview().refusal() != null ? List.of(e.preview().refusal()) : e.preview().conflicts(), "");
        try {
            Report r = e.provider().move(c);
            if (r == null) r = Report.create();
            List<Component> done = r.lines().isEmpty() ? e.preview().found() : r.lines();
            return r.leftLines().isEmpty() ? new Outcome(e, Status.MOVED, List.copyOf(done), "") : new Outcome(e, Status.PARTIAL, List.copyOf(r.leftLines()), "");
        } catch (Throwable t) {
            RYSCore.LOG.error("{} {}: move failed", TAG, e.provider().id(), t);
            return new Outcome(e, Status.FAILED, List.of(), reason(t));
        }
    }

    /** Новая папка копии: в одну секунду двух переносов в одну папку не пишем. */
    private static Path backupDir(Path world) throws IOException {
        Path root = world.resolve("rys").resolve("backup");
        String name = "player-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path dir = root.resolve(name);
        for (int i = 2; Files.exists(dir); i++) dir = root.resolve(name + "-" + i);
        return Files.createDirectories(dir);
    }

    private static void copyOwn(Path world, Path backup) throws IOException {
        Path data = world.resolve("data");
        if (!Files.isDirectory(data)) return;
        List<String> own;
        try (var list = Files.list(data)) {
            own = list.map(f -> f.getFileName().toString()).filter(n -> n.startsWith("rys") && n.endsWith(".dat")).sorted().toList();
        }
        for (String n : own) copy(world, backup, "data/" + n);
    }

    /** Файл или папка из мира в копию; отсутствующее пропускается, за пределы мира не выходим. */
    private static void copy(Path world, Path backup, String relative) throws IOException {
        Path root = world.toAbsolutePath().normalize(), from = root.resolve(relative).normalize();
        if (from.equals(root) || !from.startsWith(root)) throw new IOException("path outside the world: " + relative);
        if (!Files.exists(from)) return;
        Path target = backup.resolve(root.relativize(from).toString());
        List<Path> files;
        try (var walk = Files.walk(from)) {
            files = walk.filter(Files::isRegularFile).toList();
        }
        for (Path f : files) {
            Path t = f.equals(from) ? target : target.resolve(from.relativize(f).toString());
            Files.createDirectories(t.getParent());
            Files.copy(f, t, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        }
    }

    /** Лог и {@code <мир>/rys/player-move.txt}, вторая запись после «начат»: кому, что и где копия, чтобы разобраться и через месяц. */
    private static void write(Result r, String byName) {
        StringBuilder text = new StringBuilder(PlayerMoveText.tr("report.finished", "finished").getString()).append(" ===\n");
        for (Component line : PlayerMoveText.result(r)) {
            text.append(line.getString()).append('\n');
            RYSCore.LOG.info("{} {}", TAG, line.getString());
        }
        if (r.error().isEmpty()) for (Component line : PlayerMoveText.undo(r)) text.append(line.getString()).append('\n');
        text.append('\n');
        try {
            report(r.plan().context(), byName, text.toString());
        } catch (IOException e) {
            RYSCore.LOG.warn("{} report not written", TAG, e);
        }
    }

    /** Запись в конец отчёта: когда, кого, кому, кто подтвердил, дальше {@code text}. */
    private static void report(Context c, String byName, String text) throws IOException {
        Path file = c.worldDir().resolve("rys").resolve(REPORT_FILE);
        Files.createDirectories(file.getParent());
        String head = "=== " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + " " + c.from() + " -> " + c.to()
            + (c.replace() ? ", replace" : "") + (byName.isEmpty() ? "" : ", by " + byName) + ", ";
        Files.writeString(file, head + text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    static String relative(Context c, Path backup) {
        return c.worldDir().relativize(backup).toString().replace('\\', '/');
    }

    /** Ники из данных мира от всех модов. */
    static Map<UUID, String> knownNames(MinecraftServer server) {
        Map<UUID, String> out = new LinkedHashMap<>();
        for (Provider p : providers()) {
            try {
                p.names(server).forEach(out::putIfAbsent);
            } catch (Throwable t) {
                RYSCore.LOG.warn("{} {}: names not read", TAG, p.id(), t);
            }
        }
        return Collections.unmodifiableMap(out);
    }
}
