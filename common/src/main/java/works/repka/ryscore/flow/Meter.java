package works.repka.ryscore.flow;

import java.util.Objects;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Один счётчик на экране (1.26): что мод отвечает на вопрос «что показать этому игроку» ({@link Meters.Source}).
 * Строка виджета: значок, название, значение из нормы, полоса по состоянию, вторая строка мелко. Собирается
 * {@link #builder}. Не запись: в 1.x можно добавлять поля.
 *
 * <pre>{@code
 * Meter.builder(SOURCE, key).title(Component.literal("Глубинный бур")).icon(new ItemStack(DRILL))
 *     .value(1800).norm(3000).unit(Component.literal("мБ"))
 *     .state(Meter.State.LOW, Component.literal("проседает: запас кончится через 2 мин"))
 *     .place(GlobalPos.of(level.dimension(), pos)).action(Meters.SHOW_PLACE, new CompoundTag()).build();
 * }</pre>
 */
@Preview(until = "rysmachines 1.0")
public final class Meter {
    /** Состояние строки: цвет полосы и числа берутся из темы по нему. */
    public enum State {
        /** Держит норму, работает: {@code hud.ok}. */
        OK,
        /** Ниже нормы, проседает, разгоняется: {@code state.warn}. */
        LOW,
        /** Стоит, сорвалась, чанк не загружен: число серым, полоса {@code state.bad}. */
        STOPPED,
        /** Цель достигнута: {@code hud.ok}, полоса полная. */
        DONE
    }

    private final ResourceLocation source;
    private final String key;
    private final Component title;
    private final ItemStack icon;
    private final double value, norm;
    private final Component unit;
    private final State state;
    private final Component stateText;
    private final Component note;
    private final @Nullable GlobalPos place;
    private final @Nullable ResourceLocation action;
    private final CompoundTag args;

    private Meter(Builder b) {
        this.source = b.source;
        this.key = b.key;
        this.title = b.title;
        this.icon = b.icon;
        this.value = b.value;
        this.norm = b.norm;
        this.unit = b.unit;
        this.state = b.state;
        this.stateText = b.stateText;
        this.note = b.note;
        this.place = b.place;
        this.action = b.action;
        this.args = b.args;
    }

    /** {@code source}: источник, под которым мод зарегистрирован в {@link Meters#register}; {@code key}: что именно. */
    public static Builder builder(ResourceLocation source, String key) {
        return new Builder(Objects.requireNonNull(source), Objects.requireNonNull(key));
    }

    public ResourceLocation source() { return source; }
    public String key() { return key; }
    public Component title() { return title; }
    /** Значок; пустой: строка без значка. */
    public ItemStack icon() { return icon; }
    /** Значение в мере {@link #unit()}, обычно в минуту. */
    public double value() { return value; }
    /** Норма в той же мере; ноль или меньше: нормы нет, строка показывает только значение. */
    public double norm() { return norm; }
    public Component unit() { return unit; }
    public State state() { return state; }
    /** Слова состояния: начало второй строки («держит норму», «проседает: запас кончится через 2 мин»). */
    public Component stateText() { return stateText; }
    /** Дополнение второй строки после точки («веха 2 из 4»); пустое, если нет. */
    public Component note() { return note; }
    /** Где это; null, если места нет. */
    public @Nullable GlobalPos place() { return place; }
    /** Действие по щелчку ({@link Meters#action}); null: строка не нажимается. */
    public @Nullable ResourceLocation action() { return action; }
    /** Данные действия (копия). */
    public CompoundTag args() { return args.copy(); }

    /** Доля нормы для полосы от 0 до 1: у {@link State#DONE} полная, без нормы пустая. */
    public double fraction() {
        if (state == State.DONE) return 1;
        if (!(norm > 0) || !(value > 0)) return 0;
        return Math.min(1, value / norm);
    }

    /** Та же строка под другим ключом (ядро ставит ключ закрепления, если источник ответил чужим). */
    Meter withKey(ResourceLocation source, String key) {
        if (this.source.equals(source) && this.key.equals(key)) return this;
        return copy(source, key).build();
    }

    /** Строитель с полями этой строки: последнее известное значение с другим состоянием. */
    public Builder toBuilder() {
        return copy(source, key);
    }

    private Builder copy(ResourceLocation source, String key) {
        Builder b = new Builder(source, key);
        b.title = title;
        b.icon = icon;
        b.value = value;
        b.norm = norm;
        b.unit = unit;
        b.state = state;
        b.stateText = stateText;
        b.note = note;
        b.place = place;
        b.action = action;
        b.args = args.copy();
        return b;
    }

    // ---- сеть ----

    /** Запись в пакет ядра: тексты и значок нужны с реестрами, поэтому буфер с реестрами. */
    public static void write(RegistryFriendlyByteBuf buf, Meter m) {
        buf.writeResourceLocation(m.source);
        buf.writeUtf(m.key, Meters.KEY_MAX);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, m.title);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, m.icon);
        buf.writeDouble(m.value);
        buf.writeDouble(m.norm);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, m.unit);
        buf.writeEnum(m.state);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, m.stateText);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, m.note);
        buf.writeBoolean(m.place != null);
        if (m.place != null) GlobalPos.STREAM_CODEC.encode(buf, m.place);
        buf.writeBoolean(m.action != null);
        if (m.action != null) {
            buf.writeResourceLocation(m.action);
            buf.writeNbt(m.args);
        }
    }

    public static Meter read(RegistryFriendlyByteBuf buf) {
        Builder b = new Builder(buf.readResourceLocation(), buf.readUtf(Meters.KEY_MAX));
        b.title = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
        b.icon = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        b.value = buf.readDouble();
        b.norm = buf.readDouble();
        b.unit = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
        b.state = buf.readEnum(State.class);
        b.stateText = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
        b.note = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
        if (buf.readBoolean()) b.place = GlobalPos.STREAM_CODEC.decode(buf);
        if (buf.readBoolean()) {
            b.action = buf.readResourceLocation();
            CompoundTag args = buf.readNbt();
            b.args = args == null ? new CompoundTag() : args;
        }
        return b.build();
    }

    public static final class Builder {
        private final ResourceLocation source;
        private final String key;
        private Component title = Component.empty();
        private ItemStack icon = ItemStack.EMPTY;
        private double value, norm;
        private Component unit = Component.empty();
        private State state = State.OK;
        private Component stateText = Component.empty();
        private Component note = Component.empty();
        private @Nullable GlobalPos place;
        private @Nullable ResourceLocation action;
        private CompoundTag args = new CompoundTag();

        private Builder(ResourceLocation source, String key) {
            if (key.length() > Meters.KEY_MAX) throw new IllegalArgumentException("Meter key longer than " + Meters.KEY_MAX + ": " + key);
            this.source = source;
            this.key = key;
        }

        public Builder title(Component title) {
            this.title = Objects.requireNonNull(title);
            return this;
        }

        public Builder icon(ItemStack icon) {
            this.icon = icon == null || icon.isEmpty() ? ItemStack.EMPTY : icon.copyWithCount(1);
            return this;
        }

        /** Значение в мере {@link #unit}, обычно в минуту; не число и бесконечность дают 0. */
        public Builder value(double value) {
            this.value = Double.isFinite(value) ? value : 0;
            return this;
        }

        /** Норма в той же мере; 0: нормы нет. */
        public Builder norm(double norm) {
            this.norm = Double.isFinite(norm) ? norm : 0;
            return this;
        }

        /** Мера после числа: «мБ», «SU», «FE/т». */
        public Builder unit(Component unit) {
            this.unit = Objects.requireNonNull(unit);
            return this;
        }

        public Builder state(State state, Component text) {
            this.state = Objects.requireNonNull(state);
            this.stateText = Objects.requireNonNull(text);
            return this;
        }

        /** Дополнение второй строки: «веха 2 из 4», «усиливает 5 машин». */
        public Builder note(Component note) {
            this.note = Objects.requireNonNull(note);
            return this;
        }

        /** Где это: действие {@link Meters#SHOW_PLACE} открывает карту здесь. */
        public Builder place(@Nullable GlobalPos place) {
            this.place = place;
            return this;
        }

        /** Действие по щелчку по строке при открытом чате или окне «Расположение на экране»; null снимает. */
        public Builder action(@Nullable ResourceLocation command, @Nullable CompoundTag args) {
            this.action = command;
            this.args = args == null ? new CompoundTag() : args.copy();
            return this;
        }

        public Meter build() {
            return new Meter(this);
        }
    }
}
