package works.repka.ryscore.rate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Темп машины для калькулятора темпа (1.25, предварительный). Мод, чья машина меняет темп ступенью, модулями или
 * присадками, делает объект своего рецепта JEI реализацией этого интерфейса (или регистрирует переходник в
 * {@link RateSources}), и калькулятор просмотрщика семьи (RYSIndex) спрашивает у него, сколько в минуту даёт и тратит
 * одна машина при выбранной настройке. Правила гнёзд, потолков и лучшей начинки остаются у мода машины.
 *
 * <p>Правила контракта:
 * <ul>
 *   <li>Методы зовутся из главного потока клиента и отвечают сразу, из готовых данных.</li>
 *   <li>Количества в {@link Result} в минуту на одну машину; энергия в FE за тик, вращение в SU.</li>
 *   <li>Тексты готовыми {@link Component} на языке игрока.</li>
 *   <li>Данные это классы со строителями: в 1.x в них можно добавлять поля.</li>
 * </ul>
 *
 * <pre>{@code
 * public Result rateAt(Setup setup) {
 *     double k = passport.mult(setup);
 *     return Result.builder().rate(k)
 *         .in(Flow.fluid(Fluids.WATER, 1000 * k)).out(Flow.item(new ItemStack(MY_ITEM), 2 * k))
 *         .energy(600).build();
 * }
 * }</pre>
 */
@Preview(until = "rysindex 1.0")
public interface RateSource {
    /** Id источника: по нему калькулятор запоминает настройку шага у игрока. */
    ResourceLocation rateId();

    /** Предмет машины для значка и названия; пустой, если его нет. */
    default ItemStack rateMachine() {
        return ItemStack.EMPTY;
    }

    /** Ступени машины по порядку; пусто, если ступеней нет. */
    default List<Stage> rateStages() {
        return List.of();
    }

    /** Модули, которые встают в машину. */
    default List<Module> rateModules() {
        return List.of();
    }

    /** Присадки: необязательные входы, которые меняют темп. */
    default List<Boost> rateBoosts() {
        return List.of();
    }

    /** Что даёт и тратит одна машина при такой настройке. */
    Result rateAt(Setup setup);

    /** Лучшая начинка ступени: модули и присадки, при которых темп выше всего. */
    default Setup rateBest(int stage) {
        return Setup.builder().stage(stage).build();
    }

    /**
     * Готовые темпы входов этого рецепта (1.26): у цели с нормой «Удержание» и «Рывок». Калькулятор показывает их кнопками
     * целей рядом с целями сборки, когда игрок считает линию под этот предмет или жидкость. Пусто, если готовых темпов нет.
     */
    default List<Goal> rateGoals() {
        return List.of();
    }

    // ---- данные ----

    /** Настройка машины: ступень, модули по id, включённые присадки. */
    final class Setup {
        private static final Setup PLAIN = new Builder().build();

        private final int stage;
        private final Map<ResourceLocation, Integer> modules;
        private final Set<ResourceLocation> boosts;

        private Setup(Builder b) {
            this.stage = b.stage;
            this.modules = Collections.unmodifiableMap(new LinkedHashMap<>(b.modules));
            this.boosts = Collections.unmodifiableSet(new LinkedHashSet<>(b.boosts));
        }

        /** Ступень I без модулей и присадок. */
        public static Setup plain() {
            return PLAIN;
        }

        public static Builder builder() {
            return new Builder();
        }

        /** Строитель с теми же значениями: поменять одно поле. */
        public Builder toBuilder() {
            Builder b = new Builder().stage(stage);
            b.modules.putAll(modules);
            b.boosts.addAll(boosts);
            return b;
        }

        /** Номер ступени с 1. */
        public int stage() { return stage; }
        public Map<ResourceLocation, Integer> modules() { return modules; }
        public int modules(ResourceLocation id) { return modules.getOrDefault(id, 0); }
        public Set<ResourceLocation> boosts() { return boosts; }
        public boolean boost(ResourceLocation id) { return boosts.contains(id); }

        @Override
        public boolean equals(Object o) {
            return o instanceof Setup s && s.stage == stage && s.modules.equals(modules) && s.boosts.equals(boosts);
        }

        @Override
        public int hashCode() {
            return Objects.hash(stage, modules, boosts);
        }

        @Override
        public String toString() {
            return "Setup{stage=" + stage + ", modules=" + modules + ", boosts=" + boosts + "}";
        }

        public static final class Builder {
            private int stage = 1;
            private final Map<ResourceLocation, Integer> modules = new LinkedHashMap<>();
            private final Set<ResourceLocation> boosts = new LinkedHashSet<>();

            private Builder() {}

            public Builder stage(int stage) { this.stage = Math.max(1, stage); return this; }

            /** Число модулей; 0 убирает модуль из настройки. */
            public Builder module(ResourceLocation id, int count) {
                if (count <= 0) modules.remove(Objects.requireNonNull(id));
                else modules.put(Objects.requireNonNull(id), count);
                return this;
            }

            public Builder boost(ResourceLocation id, boolean on) {
                if (on) boosts.add(Objects.requireNonNull(id));
                else boosts.remove(id);
                return this;
            }

            public Setup build() {
                return new Setup(this);
            }
        }
    }

    /** Ступень машины. */
    final class Stage {
        private final int number;
        private final Component name;
        private final double rate;
        private final @Nullable Component locked;

        private Stage(Builder b) {
            this.number = b.number;
            this.name = b.name;
            this.rate = b.rate;
            this.locked = b.locked;
        }

        public static Builder builder(int number) {
            return new Builder(number);
        }

        public int number() { return number; }
        public Component name() { return name; }
        /** Множитель темпа ступени без модулей и присадок, для подписи «×3». */
        public double rate() { return rate; }
        /** Причина, почему ступень игроку пока закрыта, или {@code null}. Выбрать её в калькуляторе всё равно можно. */
        public @Nullable Component locked() { return locked; }

        public static final class Builder {
            private final int number;
            private Component name;
            private double rate = 1;
            private @Nullable Component locked;

            private Builder(int number) {
                this.number = Math.max(1, number);
                this.name = Component.literal(roman(this.number));
            }

            public Builder name(Component name) { this.name = Objects.requireNonNull(name); return this; }
            public Builder rate(double rate) { this.rate = rate; return this; }
            public Builder locked(@Nullable Component reason) { this.locked = reason; return this; }

            public Stage build() {
                return new Stage(this);
            }
        }
    }

    /** Модуль машины. */
    final class Module {
        private final ResourceLocation id;
        private final @Nullable ItemStack item;
        private final Component name;
        private final @Nullable Component effect;
        private final Map<Integer, Integer> max;
        private final int maxDefault;

        private Module(Builder b) {
            this.id = b.id;
            this.item = b.item;
            this.name = b.name;
            this.effect = b.effect;
            this.max = Collections.unmodifiableMap(new LinkedHashMap<>(b.max));
            this.maxDefault = b.maxDefault;
        }

        public static Builder builder(ResourceLocation id) {
            return new Builder(Objects.requireNonNull(id));
        }

        public ResourceLocation id() { return id; }
        /** Предмет модуля или {@code null}. */
        public @Nullable ItemStack item() { return item; }
        public Component name() { return name; }
        /** Что даёт один модуль словами («темп ×1,25, энергия ×1,1») или {@code null}. */
        public @Nullable Component effect() { return effect; }
        /** Сколько таких модулей встаёт на ступени {@code stage}. */
        public int max(int stage) { return max.getOrDefault(stage, maxDefault); }

        public static final class Builder {
            private final ResourceLocation id;
            private @Nullable ItemStack item;
            private Component name;
            private @Nullable Component effect;
            private final Map<Integer, Integer> max = new LinkedHashMap<>();
            private int maxDefault;

            private Builder(ResourceLocation id) {
                this.id = id;
                this.name = Component.literal(id.getPath());
            }

            public Builder item(@Nullable ItemStack item) { this.item = item == null || item.isEmpty() ? null : item.copy(); return this; }
            public Builder name(Component name) { this.name = Objects.requireNonNull(name); return this; }
            public Builder effect(@Nullable Component effect) { this.effect = effect; return this; }
            /** Сколько встаёт на любой ступени, если для неё не задано своё. */
            public Builder max(int count) { this.maxDefault = Math.max(0, count); return this; }
            public Builder max(int stage, int count) { this.max.put(stage, Math.max(0, count)); return this; }

            public Module build() {
                return new Module(this);
            }
        }
    }

    /** Присадка: необязательный вход, который меняет темп. Расход приходит в {@link Result#ins()} с {@link Flow#boost()}. */
    final class Boost {
        private final ResourceLocation id;
        private final @Nullable ItemStack item;
        private final Component name;
        private final @Nullable Component effect;

        private Boost(Builder b) {
            this.id = b.id;
            this.item = b.item;
            this.name = b.name;
            this.effect = b.effect;
        }

        public static Builder builder(ResourceLocation id) {
            return new Builder(Objects.requireNonNull(id));
        }

        public ResourceLocation id() { return id; }
        public @Nullable ItemStack item() { return item; }
        public Component name() { return name; }
        /** Что даёт словами («темп ×2») или {@code null}. */
        public @Nullable Component effect() { return effect; }

        public static final class Builder {
            private final ResourceLocation id;
            private @Nullable ItemStack item;
            private Component name;
            private @Nullable Component effect;

            private Builder(ResourceLocation id) {
                this.id = id;
                this.name = Component.literal(id.getPath());
            }

            public Builder item(@Nullable ItemStack item) { this.item = item == null || item.isEmpty() ? null : item.copy(); return this; }
            public Builder name(Component name) { this.name = Objects.requireNonNull(name); return this; }
            public Builder effect(@Nullable Component effect) { this.effect = effect; return this; }

            public Boost build() {
                return new Boost(this);
            }
        }
    }

    /** Поток в минуту на одну машину: предмет или жидкость. */
    final class Flow {
        private final @Nullable ItemStack item;
        private final @Nullable Fluid fluid;
        private final double perMinute;
        private final double chance;
        private final boolean boost;

        private Flow(@Nullable ItemStack item, @Nullable Fluid fluid, double perMinute, double chance, boolean boost) {
            this.item = item;
            this.fluid = fluid;
            this.perMinute = perMinute;
            this.chance = chance;
            this.boost = boost;
        }

        /** Предметы: {@code perMinute} штук в минуту (размер стопки не учитывается). */
        public static Flow item(ItemStack item, double perMinute) {
            return new Flow(item == null || item.isEmpty() ? null : item.copyWithCount(1), null, perMinute, 1, false);
        }

        /** Жидкость: {@code mbPerMinute} мБ в минуту. */
        public static Flow fluid(Fluid fluid, double mbPerMinute) {
            return new Flow(null, Objects.requireNonNull(fluid), mbPerMinute, 1, false);
        }

        /** Шанс выхода от 0 до 1; калькулятор считает по среднему. */
        public Flow chance(double chance) {
            return new Flow(item, fluid, perMinute, Math.max(0, Math.min(1, chance)), boost);
        }

        /** Это расход присадки. */
        public Flow asBoost() {
            return new Flow(item, fluid, perMinute, chance, true);
        }

        public @Nullable ItemStack item() { return item; }
        public @Nullable Fluid fluid() { return fluid; }
        public double perMinute() { return perMinute; }
        public double chance() { return chance; }
        /** В среднем в минуту: количество × шанс. */
        public double average() { return perMinute * chance; }
        public boolean boost() { return boost; }
    }

    /**
     * Готовый темп входа (1.26): предмет или жидкость, сколько в минуту и подпись кнопки («Удержание», «Рывок»).
     * Собирается {@link #builder}. Не запись: в 1.x можно добавлять поля.
     */
    final class Goal {
        private final @Nullable ItemStack item;
        private final @Nullable Fluid fluid;
        private final double perMinute;
        private final Component title;

        private Goal(Builder b) {
            this.item = b.item;
            this.fluid = b.fluid;
            this.perMinute = b.perMinute;
            this.title = b.title;
        }

        /** {@code title}: подпись кнопки цели. Дальше {@link Builder#item} или {@link Builder#fluid}. */
        public static Builder builder(Component title) {
            return new Builder(Objects.requireNonNull(title));
        }

        /** Предмет цели (одна штука), null у жидкости. */
        public @Nullable ItemStack item() { return item; }
        /** Жидкость цели, null у предмета. */
        public @Nullable Fluid fluid() { return fluid; }
        /** Штук или мБ в минуту. */
        public double perMinute() { return perMinute; }
        public Component title() { return title; }

        public static final class Builder {
            private final Component title;
            private @Nullable ItemStack item;
            private @Nullable Fluid fluid;
            private double perMinute;

            private Builder(Component title) {
                this.title = title;
            }

            /** Предметы: {@code perMinute} штук в минуту; заменяет жидкость. */
            public Builder item(ItemStack item, double perMinute) {
                this.item = item == null || item.isEmpty() ? null : item.copyWithCount(1);
                this.fluid = null;
                this.perMinute = perMinute;
                return this;
            }

            /** Жидкость: {@code mbPerMinute} мБ в минуту; заменяет предмет. */
            public Builder fluid(Fluid fluid, double mbPerMinute) {
                this.fluid = Objects.requireNonNull(fluid);
                this.item = null;
                this.perMinute = mbPerMinute;
                return this;
            }

            /** Без предмета и жидкости или с темпом не больше нуля цель не строится. */
            public Goal build() {
                if (item == null && fluid == null) throw new IllegalStateException("Goal needs an item or a fluid");
                if (!(perMinute > 0) || Double.isInfinite(perMinute)) throw new IllegalStateException("Goal needs a positive rate: " + perMinute);
                return new Goal(this);
            }
        }
    }

    /** Мощность вне FE и SU (мана, источник): название, число и единица за тик. */
    final class Power {
        private final Component name;
        private final double amount;
        private final String unit;

        private Power(Component name, double amount, String unit) {
            this.name = name;
            this.amount = amount;
            this.unit = unit;
        }

        public static Power of(Component name, double amount, String unit) {
            return new Power(Objects.requireNonNull(name), amount, Objects.requireNonNull(unit));
        }

        public Component name() { return name; }
        public double amount() { return amount; }
        public String unit() { return unit; }
    }

    /** Что даёт и тратит одна машина при настройке. */
    final class Result {
        private final double rate;
        private final boolean capped;
        private final double cap;
        private final List<Flow> ins, outs;
        private final int main;
        private final double energy, rotation;
        private final List<Power> power;

        private Result(Builder b) {
            this.rate = b.rate;
            this.capped = b.capped;
            this.cap = b.cap;
            this.ins = List.copyOf(b.ins);
            this.outs = List.copyOf(b.outs);
            this.main = b.main;
            this.energy = b.energy;
            this.rotation = b.rotation;
            this.power = List.copyOf(b.power);
        }

        public static Builder builder() {
            return new Builder();
        }

        /** Множитель темпа против ступени I без модулей и присадок. */
        public double rate() { return rate; }
        /** Настройка упёрлась в потолок машины. */
        public boolean capped() { return capped; }
        /** Потолок множителя или 0, если его нет. */
        public double cap() { return cap; }
        public List<Flow> ins() { return ins; }
        public List<Flow> outs() { return outs; }
        /** Номер главного выхода в {@link #outs()}. */
        public int main() { return main; }
        /** FE за тик на одну машину. */
        public double energy() { return energy; }
        /** SU на одну машину. */
        public double rotation() { return rotation; }
        public List<Power> power() { return power; }

        public static final class Builder {
            private double rate = 1;
            private boolean capped;
            private double cap;
            private final List<Flow> ins = new ArrayList<>(), outs = new ArrayList<>();
            private int main;
            private double energy, rotation;
            private final List<Power> power = new ArrayList<>();

            private Builder() {}

            public Builder rate(double rate) { this.rate = rate; return this; }
            public Builder capped(boolean capped, double cap) { this.capped = capped; this.cap = cap; return this; }
            public Builder in(Flow flow) { ins.add(Objects.requireNonNull(flow)); return this; }
            public Builder out(Flow flow) { outs.add(Objects.requireNonNull(flow)); return this; }
            public Builder main(int index) { this.main = Math.max(0, index); return this; }
            public Builder energy(double fePerTick) { this.energy = fePerTick; return this; }
            public Builder rotation(double su) { this.rotation = su; return this; }
            public Builder power(Power p) { power.add(Objects.requireNonNull(p)); return this; }

            public Result build() {
                return new Result(this);
            }
        }
    }

    /** Римская цифра ступени: I, II, III … */
    static String roman(int n) {
        String[] r = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        int[] v = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; i++) while (n >= v[i]) { sb.append(r[i]); n -= v[i]; }
        return sb.toString();
    }
}
