package works.repka.ryscore.builds;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;
import works.repka.ryscore.scene.StructurePreview;

/**
 * Постройки модов на клиенте (1.32): имя, значок, рисунок для {@code scene.SceneView}, что команда игрока уже построила.
 * Мод с постройками регистрирует {@link BuildView}. Нет мода или такого id: {@code null}, пустой предмет, 0.
 *
 * <p>Главный поток клиента. Живого хода здесь нет: он на сервере ({@link Builds#progress}), игроку его шлёт тот, кто
 * показывает. Списки и рисунки дешёвые, но не бесплатные: запоминать можно, пока {@link #version()} не сменился.
 */
@Preview(until = "rysquests 1.0")
public final class ClientBuilds {
    private static final List<BuildView> VIEWS = new CopyOnWriteArrayList<>();
    private static volatile int version;

    private ClientBuilds() {}

    /** В клиентском конструкторе мода с постройками. */
    public static void register(BuildView view) {
        VIEWS.add(view);
    }

    /** Описания перечитаны или команда что-то построила: зовёт мод с постройками. */
    public static void changed() {
        version++;
    }

    /** Растёт, когда ответы могли измениться. */
    public static int version() {
        return version;
    }

    /** {@code false}: мод с этой постройкой не установлен или описания ещё не пришли с сервера. */
    public static boolean known(@Nullable ResourceLocation build) {
        return view(build) != null;
    }

    public static List<ResourceLocation> all() {
        List<ResourceLocation> out = new ArrayList<>();
        for (BuildView v : VIEWS) out.addAll(Builds.ask(v, "all", List.<ResourceLocation>of(), BuildView::all));
        return out;
    }

    /** Имя постройки или {@code null}. */
    public static @Nullable Component name(ResourceLocation build) {
        BuildView v = view(build);
        return v == null ? null : Builds.ask(v, "name", null, x -> x.name(build));
    }

    /** Предмет главного блока, пустой у неизвестной постройки. */
    public static ItemStack icon(ResourceLocation build) {
        BuildView v = view(build);
        return v == null ? ItemStack.EMPTY : Builds.ask(v, "icon", ItemStack.EMPTY, x -> x.icon(build));
    }

    /** Сколько ступеней, 0: постройка неизвестна. */
    public static int stages(ResourceLocation build) {
        BuildView v = view(build);
        return v == null ? 0 : Math.max(1, Builds.ask(v, "stages", 1, x -> x.stages(build)));
    }

    /** Постройка, чей главный блок этот предмет (контроллер машины, катализатор категории JEI), или {@code null}. */
    public static @Nullable ResourceLocation of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (BuildView v : VIEWS) {
            ResourceLocation id = Builds.ask(v, "of", null, x -> x.of(stack));
            if (id != null) return id;
        }
        return null;
    }

    /** Рисунок ступени (с 1, больше последней: последняя) или {@code null}. */
    public static @Nullable StructurePreview preview(ResourceLocation build, int stage) {
        BuildView v = view(build);
        if (v == null) return null;
        int st = Builds.clamp(stage, stages(build));
        return Builds.ask(v, "preview", null, x -> x.preview(build, st));
    }

    /** До какой ступени команда игрока доводила постройку; 0: ни разу или постройка неизвестна. */
    public static int builtStage(ResourceLocation build) {
        BuildView v = view(build);
        return v == null ? 0 : Math.max(0, Builds.ask(v, "builtStage", 0, x -> x.builtStage(build)));
    }

    private static @Nullable BuildView view(@Nullable ResourceLocation build) {
        if (build == null) return null;
        for (BuildView v : VIEWS) if (Builds.ask(v, "known", false, x -> x.known(build))) return v;
        return null;
    }

    /** Для тестов: забыть всё. */
    static void reset() {
        VIEWS.clear();
        version = 0;
    }
}
