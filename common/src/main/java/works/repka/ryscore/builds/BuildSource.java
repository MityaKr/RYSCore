package works.repka.ryscore.builds;

import java.util.Collection;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Мод с постройками отвечает на вопросы сервера ({@link Builds#register}). Все методы на потоке сервера, id всегда из
 * {@link #all()}, ступень уже от 1 до {@link #stages}. Клиентская половина это {@link BuildView}.
 */
@Preview(until = "rysquests 1.0")
public interface BuildSource {
    /** Id построек, какие есть сейчас: датапак можно перечитать. */
    Collection<ResourceLocation> all();

    default boolean known(ResourceLocation build) {
        return all().contains(build);
    }

    Component name(ResourceLocation build);

    /** Сколько ступеней, не меньше 1. */
    default int stages(ResourceLocation build) {
        return 1;
    }

    /** Постройка, чей главный блок этот предмет, или {@code null}. */
    default @Nullable ResourceLocation of(ItemStack stack) {
        return null;
    }

    /**
     * Ход лучшей постройки владельца. Чанки ради ответа не грузятся: из незагруженного идёт последнее известное.
     *
     * @param owner игрок или команда; {@code null}: все игроки сервера
     */
    BuildProgress progress(@Nullable UUID owner, ResourceLocation build, int stage);

    /** До какой ступени владелец доводил постройку, 0: ни разу. */
    int builtStage(@Nullable UUID owner, ResourceLocation build);

    /** Показать постройку игроку в мире. */
    default Builds.Shown show(ServerPlayer player, ResourceLocation build, int stage) {
        return Builds.Shown.NOTHING;
    }
}
