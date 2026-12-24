package works.repka.ryscore.builds;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Ход постройки: «113 из 144». Снимок на миг ответа, его можно держать и слать игроку ({@link #STREAM_CODEC}).
 *
 * @param have сколько блоков уже стоит как надо, от 0 до {@code need}
 * @param need сколько блоков в постройке на спрошенной ступени; главный блок (контроллер) в счёт не идёт
 * @param done постройка засчитана: команда хоть раз довела её до этой ступени. Разобрала потом, всё равно {@code true}, и тогда
 *     {@code have == need}, а {@code missing} пуст
 * @param wrong сколько чужих блоков стоит на местах постройки: их надо убрать. {@code have == need} без {@code done} бывает
 *     только из-за них
 * @param at где стоит главный блок лучшей постройки команды; {@code null}: его ещё нет в мире. Чанк бывает не загружен, тогда
 *     числа последние известные
 * @param missing чего не хватает, по строке на вид блока. Главного блока ещё нет: он первый
 */
@Preview(until = "rysquests 1.0")
public record BuildProgress(int have, int need, boolean done, int wrong, @Nullable GlobalPos at, List<Missing> missing) {
    /** Строк в {@link #missing} не больше стольких, вариантов в строке не больше {@link #OPTIONS_MAX}. */
    public static final int MISSING_MAX = 64, OPTIONS_MAX = 8;

    /**
     * Строка «не хватает».
     *
     * @param options подходит любой из этих предметов, первый показывать; не пуст, стопки по одному предмету
     * @param count сколько поставить. Рюкзак игрока не вычтен
     */
    public record Missing(List<ItemStack> options, int count) {
        public Missing {
            options = options.stream().filter(s -> !s.isEmpty()).limit(OPTIONS_MAX).map(s -> s.copyWithCount(1)).toList();
            if (options.isEmpty()) throw new IllegalArgumentException("missing without an item");
            count = Math.max(1, count);
        }

        public Missing(ItemStack item, int count) {
            this(List.of(item), count);
        }

        /** Что показать. */
        public ItemStack item() {
            return options.get(0);
        }
    }

    public BuildProgress {
        need = Math.max(0, need);
        have = done ? need : Math.max(0, Math.min(need, have));
        wrong = done ? 0 : Math.max(0, wrong);
        missing = done ? List.of() : List.copyOf(missing.subList(0, Math.min(MISSING_MAX, missing.size())));
    }

    /** Доля от 0 до 1 для полоски. Главного блока нет или он один стоит: 0. */
    public double fraction() {
        return done ? 1 : need == 0 ? 0 : (double) have / need;
    }

    /**
     * Лучший из двух ходов одной постройки: засчитанный, затем больше доля, меньше чужих блоков, затем тот, что уже стоит в
     * мире. При равенстве первый. {@code null} хуже любого.
     */
    public static @Nullable BuildProgress better(@Nullable BuildProgress a, @Nullable BuildProgress b) {
        if (a == null || b == null) return a == null ? b : a;
        if (a.done != b.done) return a.done ? a : b;
        int by = Double.compare(a.fraction(), b.fraction());
        if (by == 0) by = Integer.compare(b.wrong, a.wrong);
        if (by == 0) by = Boolean.compare(a.at != null, b.at != null);
        return by >= 0 ? a : b;
    }

    /** Для своих пакетов мода-читателя: книга шлёт ход игроку, который смотрит на задание. */
    public static final StreamCodec<RegistryFriendlyByteBuf, BuildProgress> STREAM_CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVarInt(p.have);
        buf.writeVarInt(p.need);
        buf.writeBoolean(p.done);
        buf.writeVarInt(p.wrong);
        buf.writeBoolean(p.at != null);
        if (p.at != null) GlobalPos.STREAM_CODEC.encode(buf, p.at);
        buf.writeVarInt(p.missing.size());
        for (Missing m : p.missing) {
            buf.writeVarInt(m.count);
            buf.writeVarInt(m.options.size());
            for (ItemStack s : m.options) ItemStack.STREAM_CODEC.encode(buf, s);
        }
    }, buf -> {
        int have = buf.readVarInt(), need = buf.readVarInt();
        boolean done = buf.readBoolean();
        int wrong = buf.readVarInt();
        GlobalPos at = buf.readBoolean() ? GlobalPos.STREAM_CODEC.decode(buf) : null;
        int n = buf.readVarInt();
        if (n > MISSING_MAX) throw new IllegalArgumentException("too many missing lines: " + n);
        List<Missing> missing = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int count = buf.readVarInt(), k = buf.readVarInt();
            if (k > OPTIONS_MAX) throw new IllegalArgumentException("too many options: " + k);
            List<ItemStack> options = new ArrayList<>(k);
            for (int j = 0; j < k; j++) options.add(ItemStack.STREAM_CODEC.decode(buf));
            missing.add(new Missing(options, count));
        }
        return new BuildProgress(have, need, done, wrong, at, missing);
    });
}
