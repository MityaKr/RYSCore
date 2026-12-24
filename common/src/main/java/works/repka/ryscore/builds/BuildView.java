package works.repka.ryscore.builds;

import java.util.Collection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;
import works.repka.ryscore.scene.StructurePreview;

/**
 * Мод с постройками отвечает на вопросы клиента ({@link ClientBuilds#register}): имя, рисунок, что команда игрока уже
 * построила. Главный поток клиента, id всегда из {@link #all()}, ступень уже от 1 до {@link #stages}. Серверная половина это
 * {@link BuildSource}.
 */
@Preview(until = "rysquests 1.0")
public interface BuildView {
    /** Id построек, которые прислал сервер. */
    Collection<ResourceLocation> all();

    default boolean known(ResourceLocation build) {
        return all().contains(build);
    }

    Component name(ResourceLocation build);

    /** Предмет главного блока: значок задания, «Как сделать» ведёт к его рецепту. */
    ItemStack icon(ResourceLocation build);

    default int stages(ResourceLocation build) {
        return 1;
    }

    /** Постройка, чей главный блок этот предмет, или {@code null}. */
    default @Nullable ResourceLocation of(ItemStack stack) {
        return null;
    }

    /** Рисунок ступени для {@code scene.SceneView}. */
    @Nullable StructurePreview preview(ResourceLocation build, int stage);

    /** До какой ступени команда игрока доводила постройку, 0: ни разу. */
    int builtStage(ResourceLocation build);
}
