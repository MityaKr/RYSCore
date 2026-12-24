package works.repka.ryscore.builds;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;
import works.repka.ryscore.RYSCore;

/**
 * Постройки модов на сервере (1.32): сколько блоков машины уже стоит, чего не хватает, строила ли её команда, показать её в
 * мире. Мод с постройками регистрирует {@link BuildSource}, книга квестов и другие читают отсюда. Моды друг о друге не знают,
 * порядок загрузки не важен. Нет мода построек или такого id: ответы «неизвестно» ({@code null}, 0, {@link Shown#NOTHING}).
 *
 * <p>Только поток сервера. На клиенте то же имя, рисунок и «уже построено» отдаёт {@link ClientBuilds}.
 *
 * <p>Опрашивать каждый тик не нужно: {@link Listener} говорит, у какой команды и какая постройка изменилась. Извещения
 * приходят в конце тика, об одной постройке не чаще раза в секунду, поэтому на них можно сразу спрашивать {@link #progress}.
 *
 * <pre>{@code
 * Builds.listen(new Builds.Listener() {
 *     public void onBuilt(UUID team, ResourceLocation build, int stage) { closeTasks(team, build, stage); }
 *     public void onProgress(UUID team, ResourceLocation build) { resendOpenQuest(team, build); }
 * });
 * BuildProgress p = Builds.progress(team, ResourceLocation.parse("eod:rolling_mill"), 1);   // null: такой постройки нет
 * if (p != null && p.done()) complete();                                                     // иначе p.have() из p.need()
 * }</pre>
 */
@Preview(until = "rysquests 1.0")
public final class Builds {
    /** Что игрок увидел после {@link #show}. */
    public enum Shown {
        /** Ничего: постройка неизвестна. */
        NOTHING,
        /** Постройка стоит: на неё наведён указатель, рядом с ней показано, чего не хватает. */
        PLACE,
        /** Постройки ещё нет: её призрак там, куда смотрит игрок. */
        GHOST
    }

    /** Что происходит с постройками команд. Поток сервера, конец тика. */
    public interface Listener {
        /**
         * Команда впервые собрала постройку или впервые довела её до ступени {@code stage}. {@code team}: команда из
         * {@code TeamsApi}, у одиночки его UUID. Приходит и тогда, когда постройки достались команде при слиянии.
         */
        default void onBuilt(UUID team, ResourceLocation build, int stage) {}

        /** Ход постройки у команды изменился: блок, главный блок поставлен или снят. Засчитанная тоже может измениться. */
        default void onProgress(UUID team, ResourceLocation build) {}
    }

    private static final List<BuildSource> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private Builds() {}

    // --- мод с постройками ---

    /** В конструкторе мода, на обеих сторонах. */
    public static void register(BuildSource source) {
        SOURCES.add(source);
    }

    /** Команда построила или дошла до новой ступени: зовёт мод с постройками, раз на ступень. */
    public static void built(UUID team, ResourceLocation build, int stage) {
        for (Listener l : LISTENERS) tell(l, () -> l.onBuilt(team, build, stage));
    }

    /** Ход изменился: зовёт мод с постройками, не чаще раза в секунду на постройку команды. */
    public static void changed(UUID team, ResourceLocation build) {
        for (Listener l : LISTENERS) tell(l, () -> l.onProgress(team, build));
    }

    // --- кто читает ---

    /** В конструкторе мода. */
    public static void listen(Listener listener) {
        LISTENERS.add(listener);
    }

    public static boolean known(@Nullable ResourceLocation build) {
        return source(build) != null;
    }

    /** Id всех построек: подсказка редактору и проверке книги. */
    public static List<ResourceLocation> all() {
        List<ResourceLocation> out = new ArrayList<>();
        for (BuildSource s : SOURCES) out.addAll(ask(s, "all", List.<ResourceLocation>of(), BuildSource::all));
        return out;
    }

    /** Имя постройки или {@code null}. */
    public static @Nullable Component name(ResourceLocation build) {
        BuildSource s = source(build);
        return s == null ? null : ask(s, "name", null, x -> x.name(build));
    }

    /** Сколько ступеней, 0: постройка неизвестна. */
    public static int stages(ResourceLocation build) {
        BuildSource s = source(build);
        return s == null ? 0 : Math.max(1, ask(s, "stages", 1, x -> x.stages(build)));
    }

    /** Постройка, чей главный блок этот предмет (контроллер машины), или {@code null}. */
    public static @Nullable ResourceLocation of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (BuildSource s : SOURCES) {
            ResourceLocation id = ask(s, "of", null, x -> x.of(stack));
            if (id != null) return id;
        }
        return null;
    }

    /**
     * Ход лучшей постройки владельца до ступени {@code stage}. {@code null}: такой постройки нет (мод не стоит, id ошибочный).
     *
     * @param owner UUID игрока или команды; {@code null}: все игроки сервера (книга с общим прогрессом)
     * @param stage с 1; больше последней считается последней
     */
    public static @Nullable BuildProgress progress(@Nullable UUID owner, ResourceLocation build, int stage) {
        BuildSource s = source(build);
        if (s == null) return null;
        int st = clamp(stage, stages(build));
        return ask(s, "progress", null, x -> x.progress(owner, build, st));
    }

    /** То же для нескольких владельцев сразу, лучший из ответов: у книги свои команды без RYSTeams. */
    public static @Nullable BuildProgress best(Collection<UUID> owners, ResourceLocation build, int stage) {
        BuildProgress best = null;
        for (UUID owner : owners) best = BuildProgress.better(best, progress(owner, build, stage));
        return best;
    }

    /** До какой ступени владелец доводил постройку; 0: ни разу или постройка неизвестна. {@code owner} как в {@link #progress}. */
    public static int builtStage(@Nullable UUID owner, ResourceLocation build) {
        BuildSource s = source(build);
        return s == null ? 0 : Math.max(0, ask(s, "builtStage", 0, x -> x.builtStage(owner, build)));
    }

    /**
     * «Показать в мире»: постройка стоит, к ней ведёт указатель и видно, чего не хватает; не стоит, её призрак там, куда
     * смотрит игрок. Как это снять, говорит мод построек. Своё окно закрывает тот, кто зовёт: под окном ничего не видно.
     */
    public static Shown show(ServerPlayer player, ResourceLocation build, int stage) {
        BuildSource s = source(build);
        if (s == null) return Shown.NOTHING;
        int st = clamp(stage, stages(build));
        return ask(s, "show", Shown.NOTHING, x -> x.show(player, build, st));
    }

    // --- внутри ---

    static int clamp(int stage, int stages) {
        return Math.max(1, Math.min(Math.max(1, stages), stage));
    }

    private static @Nullable BuildSource source(@Nullable ResourceLocation build) {
        if (build == null) return null;
        for (BuildSource s : SOURCES) if (ask(s, "known", false, x -> x.known(build))) return s;
        return null;
    }

    /** Сбой одного мода не роняет другой: ответ «неизвестно» и одна строка в логе. */
    static <S, T> T ask(S source, String what, T otherwise, Function<S, T> call) {
        try {
            return call.apply(source);
        } catch (RuntimeException e) {
            failed(source, what, e);
            return otherwise;
        }
    }

    private static void tell(Listener l, Runnable call) {
        try {
            call.run();
        } catch (RuntimeException e) {
            failed(l, "listener", e);
        }
    }

    private static void failed(Object who, String what, RuntimeException e) {
        if (FAILED.add(who.getClass().getName() + "#" + what)) RYSCore.LOG.error("Builds: {} of {} failed", what, who.getClass().getName(), e);
    }

    /** Для тестов: забыть всё. */
    static void reset() {
        SOURCES.clear();
        LISTENERS.clear();
        FAILED.clear();
    }
}
