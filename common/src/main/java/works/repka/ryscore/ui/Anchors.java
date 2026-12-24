package works.repka.ryscore.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.theme.Theme;

/**
 * Где стоят постоянные элементы семьи на игровом экране и какой угол занят картой. Окна в инвентаре на эту зону не смотрят. По умолчанию занят правый верх.
 * Настройка одна на все моды, размер чужой мини-карты не учитывается. Вызывается внутри {@link UiScale#render}.
 *
 * <p>С 1.23 реестр открыт: любой мод ставит свой виджет ({@link Widget}), ядро само рисует его на экране в выбранном
 * игроком углу, в стопке с элементами семьи. Угол игрок меняет в окне «Расположение на экране» ({@link #openLayout}, действие
 * колеса и окна «Клавиши»), моды могут менять его своей кнопкой ({@link #setCorner(String, Corner)}).
 *
 * <pre>{@code
 * Anchors.Widget.builder("mymod:flow_board").label(() -> Component.translatable("mymod.hud.board"))
 *     .corner(Anchors.Corner.TOP_LEFT).body(new Anchors.Widget.Body() {
 *         public int[] size(Theme t) { return Board.visible() ? new int[] {120, 40} : null; }
 *         public void draw(GuiGraphics g, Theme t, int x, int y, int w, int h, Anchors.Corner corner, float partialTick) {
 *             Draw.roundBox(g, x, y, w, h, 6f, t.c("hud.bg"), t.c("hud.border"));
 *         }
 *     }).register();
 * }</pre>
 */
public final class Anchors {
    public enum Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    public enum Element {
        STICKERS(Corner.TOP_LEFT), PINNED_QUESTS(Corner.TOP_LEFT), INVITES(Corner.BOTTOM_RIGHT), TEAM_CARD(Corner.BOTTOM_RIGHT);

        final Corner fallback;

        Element(Corner fallback) {
            this.fallback = fallback;
        }
    }

    /** Где стоит указатель на место ({@link works.repka.ryscore.world.Pointers}, 1.30), пока места не видно. Выбор игрока. */
    public enum PointerPlace {
        /** У края экрана в той стороне, где место. */
        EDGE,
        /** Рядом над панелью предметов, стрелка поворачивается. */
        BOTTOM,
        /** Указателей нет. */
        OFF
    }

    private static final int STACK_GAP = 6;
    private static final Map<Corner, Integer> USED = new EnumMap<>(Corner.class);
    /** Ширина занятого в углу вместе с отступом, за тот же кадр, что {@link #USED}. */
    private static final Map<Corner, Integer> USED_WIDTH = new EnumMap<>(Corner.class);
    private static final long USED_NS = 500_000_000L;
    private static long frame = -1;
    private static final Map<String, Widget> WIDGETS = new LinkedHashMap<>();
    /** Встроенные элементы, которые за эту игру уже стояли на экране: только их показывает окно расстановки. */
    private static final Set<Element> SEEN = EnumSet.noneOf(Element.class);

    /**
     * Виджет HUD стороннего мода (1.23). Регистрируется при запуске клиента, рисует его ядро внутри
     * {@link UiScale#render} поверх всего HUD игры. Не запись: в 1.x к строителю можно добавлять поля.
     */
    public static final class Widget {
        /** Содержимое виджета. Зовётся каждый кадр из главного потока клиента. */
        public interface Body {
            /** Размер {ширина, высота} в единицах интерфейса; {@code null} или ноль: виджет сейчас не виден и места не занимает. */
            int @Nullable [] size(Theme t);

            /** Рисует виджет в прямоугольнике, который ему дал {@link Anchors}; угол нужен, чтобы прижать содержимое к краю. */
            void draw(GuiGraphics g, Theme t, int x, int y, int w, int h, Corner corner, float partialTick);
        }

        private final String id;
        private final Supplier<Component> label;
        private final Corner fallback;
        private final int order, marginX, marginY;
        private final Body body;

        private Widget(Builder b) {
            this.id = b.id;
            this.label = b.label;
            this.fallback = b.corner;
            this.order = b.order;
            this.marginX = b.marginX;
            this.marginY = b.marginY;
            this.body = Objects.requireNonNull(b.body, "body");
        }

        /** Id с пространством мода: {@code mymod:board}. */
        public static Builder builder(String id) {
            return new Builder(id);
        }

        public String id() {
            return id;
        }

        public Component label() {
            return label.get();
        }

        /** Угол по умолчанию, пока игрок не выбрал свой. */
        public Corner fallback() {
            return fallback;
        }

        public int order() {
            return order;
        }

        public Body body() {
            return body;
        }

        public static final class Builder {
            private final String id;
            private Supplier<Component> label;
            private Corner corner = Corner.TOP_LEFT;
            private int order, marginX = 6, marginY = 6;
            private @Nullable Body body;

            private Builder(String id) {
                int colon = id.indexOf(':');
                if (colon <= 0 || colon == id.length() - 1) throw new IllegalArgumentException("Widget id needs a mod namespace: " + id);
                this.id = id;
                this.label = () -> Component.literal(id.substring(colon + 1).replace('_', ' '));
            }

            /** Имя в окне расстановки. */
            public Builder label(Supplier<Component> label) {
                this.label = Objects.requireNonNull(label);
                return this;
            }

            public Builder label(Component label) {
                Objects.requireNonNull(label);
                this.label = () -> label;
                return this;
            }

            /** Угол по умолчанию; правый верх обычно занят картой, виджет тогда встанет под её зоной. */
            public Builder corner(Corner corner) {
                this.corner = Objects.requireNonNull(corner);
                return this;
            }

            /** Порядок в стопке угла среди виджетов: меньше стоит ближе к краю экрана. */
            public Builder order(int order) {
                this.order = order;
                return this;
            }

            /** Отступ от краёв экрана в единицах, по умолчанию 6. */
            public Builder margin(int x, int y) {
                this.marginX = x;
                this.marginY = y;
                return this;
            }

            public Builder body(Body body) {
                this.body = Objects.requireNonNull(body);
                return this;
            }

            public Widget build() {
                return new Widget(this);
            }

            /** Строит и ставит виджет; виджет с тем же id заменяется. */
            public Widget register() {
                Widget w = build();
                Anchors.register(w);
                return w;
            }
        }
    }

    private Anchors() {}

    public static Corner corner(Element element) {
        return UiConfig.get().corners.getOrDefault(element, element.fallback);
    }

    /** Угол по умолчанию встроенного элемента (1.23). */
    public static Corner fallback(Element element) {
        return element.fallback;
    }

    // --- виджеты модов (1.23) ---

    public static synchronized void register(Widget widget) {
        WIDGETS.put(widget.id(), widget);
    }

    public static synchronized void unregister(String id) {
        WIDGETS.remove(id);
    }

    public static synchronized @Nullable Widget widget(String id) {
        return WIDGETS.get(id);
    }

    /** Виджеты модов по порядку стопки: {@link Widget#order()}, затем id. */
    public static synchronized List<Widget> widgets() {
        List<Widget> out = new ArrayList<>(WIDGETS.values());
        out.sort(Comparator.comparingInt(Widget::order).thenComparing(Widget::id));
        return out;
    }

    /** Угол виджета мода: выбор игрока, иначе угол по умолчанию; у незнакомого id правый низ. */
    public static Corner corner(String widgetId) {
        Corner chosen = UiConfig.get().widgets.get(widgetId);
        if (chosen != null) return chosen;
        Widget w = widget(widgetId);
        return w != null ? w.fallback() : Corner.BOTTOM_RIGHT;
    }

    /** Ставит виджет мода в угол и пишет выбор в {@code config/ryscore/ui.json} (поле {@code widgets}). */
    public static void setCorner(String widgetId, Corner corner) {
        Objects.requireNonNull(corner);
        if (UiConfig.get().widgets.get(widgetId) == corner) return;
        UiConfig.get().widgets.put(widgetId, corner);
        UiConfig.save();
    }

    /** Следующий угол по кругу (для кнопки «переставить» в окне мода): левый верх, правый верх, правый низ, левый низ. */
    public static Corner next(Corner corner) {
        return switch (corner) {
            case TOP_LEFT -> Corner.TOP_RIGHT;
            case TOP_RIGHT -> Corner.BOTTOM_RIGHT;
            case BOTTOM_RIGHT -> Corner.BOTTOM_LEFT;
            case BOTTOM_LEFT -> Corner.TOP_LEFT;
        };
    }

    /** Место виджета мода в его углу, в стопке с остальными элементами угла за этот кадр. */
    public static int[] place(String widgetId, int w, int h, int marginX, int marginY) {
        return place(corner(widgetId), w, h, marginX, marginY);
    }

    /**
     * Рисует все виджеты модов. Зовёт загрузчиковая часть ядра поверх HUD игры внутри {@link UiScale#render}; моды сами
     * этого не делают. Виджет, который бросил исключение, на этот кадр пропускается.
     */
    public static void renderWidgets(GuiGraphics g, Theme t, float partialTick) {
        for (Widget w : widgets()) {
            try {
                int[] size = w.body().size(t);
                if (size == null || size.length < 2 || size[0] <= 0 || size[1] <= 0) continue;
                Corner corner = corner(w.id());
                int[] at = place(corner, size[0], size[1], w.marginX, w.marginY);
                w.body().draw(g, t, at[0], at[1], size[0], size[1], corner, partialTick);
            } catch (RuntimeException e) {
                WidgetLog.failed(w.id(), e);
            }
        }
    }

    /** Встроенные элементы, которые уже стояли на экране в эту игру (их мод стоит и рисует). */
    public static synchronized List<Element> seenElements() {
        return List.copyOf(SEEN);
    }

    /** Окно «Расположение на экране»: углы встроенных элементов и виджетов модов. Открывается из колеса и окна «Клавиши». */
    public static void openLayout(@Nullable Screen parent) {
        Minecraft.getInstance().setScreen(new HudLayoutScreen(parent));
    }

    /** Открыто ли сейчас окно «Расположение на экране» (1.26): в нём строки виджетов можно нажимать мышью. */
    public static boolean layoutOpen() {
        return Minecraft.getInstance().screen instanceof HudLayoutScreen;
    }

    /** Есть ли что расставлять: виджеты модов, встроенные элементы, уже побывавшие на экране, или указатели на места. */
    public static synchronized boolean hasLayout() {
        return !WIDGETS.isEmpty() || !SEEN.isEmpty() || pointerRow();
    }

    /** Строка указателей в окне расстановки: их уже ставил мод или игрок их когда-то переставил либо выключил. */
    static boolean pointerRow() {
        return works.repka.ryscore.world.Pointers.everUsed() || pointerPlace() != PointerPlace.EDGE;
    }

    /** Где стоят указатели на места (1.30). */
    public static PointerPlace pointerPlace() {
        return UiConfig.get().pointer;
    }

    /** Выбор игрока, пишется в {@code config/ryscore/ui.json} (поле {@code pointer}). */
    public static void setPointerPlace(PointerPlace place) {
        if (UiConfig.get().pointer == Objects.requireNonNull(place)) return;
        UiConfig.get().pointer = place;
        UiConfig.save();
    }

    /** Ошибка виджета пишется в лог один раз на id, а не каждый кадр. */
    private static final class WidgetLog {
        private static final Set<String> REPORTED = new java.util.HashSet<>();

        static void failed(String id, RuntimeException e) {
            if (REPORTED.add(id)) org.slf4j.LoggerFactory.getLogger(Anchors.class).error("HUD widget {} failed", id, e);
        }
    }

    public static void setCorner(Element element, Corner corner) {
        UiConfig.get().corners.put(element, corner);
        UiConfig.save();
    }

    public static Corner mapCorner() {
        return UiConfig.get().mapCorner;
    }

    /**
     * Угол зоны карты (1.13): карта сообщает угол, который выбрал игрок, и соседи (закреплённые квесты, карточка
     * команды, приглашения) подвигаются по нему. Пишется в {@code config/ryscore/ui.json}.
     */
    public static void setMapCorner(Corner corner) {
        if (UiConfig.get().mapCorner == corner) return;
        UiConfig.get().mapCorner = java.util.Objects.requireNonNull(corner);
        UiConfig.save();
    }

    /** Сколько живёт замер карты ({@link #reportMap}): карта рисуется каждый кадр, спрятанная замолкает. */
    private static final long MAP_REPORT_NS = 500_000_000L;
    private static int mapReported;
    private static long mapReportedAt;

    /**
     * Карта говорит, сколько единиц от края экрана она заняла в этом кадре вместе со строками под ней (1.27): доля экрана
     * из настроек этого не знает, и на небольшом окне виджет под картой ложился на её строки. Зовётся каждый кадр, пока
     * карта видна; без вызова через полсекунды зона снова считается долей экрана.
     */
    public static void reportMap(int height) {
        mapReported = Math.max(0, height);
        mapReportedAt = System.nanoTime();
    }

    /** Высота занятой картой зоны в единицах интерфейса: доля экрана, но не меньше того, что карта заняла на деле. */
    public static int mapHeight() {
        int share = (int) Math.ceil(UiScale.height() * UiConfig.get().mapPercent / 100.0);
        return mapReported > share && System.nanoTime() - mapReportedAt < MAP_REPORT_NS ? mapReported : share;
    }

    /** Нижний край зоны карты, если карта в этом верхнем углу; иначе 0. */
    public static int topInset(Corner corner) {
        return mapCorner() == corner ? mapHeight() : 0;
    }

    /**
     * Левый верхний угол прямоугольника w×h для элемента. Элементы в одном углу за кадр выстраиваются стопкой
     * и не заходят на зону карты.
     */
    public static int[] place(Element element, int w, int h, int marginX, int marginY) {
        synchronized (Anchors.class) {
            SEEN.add(element);
        }
        return place(corner(element), w, h, marginX, marginY);
    }

    private static int[] place(Corner corner, int w, int h, int marginX, int marginY) {
        long now = Minecraft.getInstance().getFrameTimeNs();
        if (now != frame) {
            frame = now;
            USED.clear();
            USED_WIDTH.clear();
        }
        int offset = USED.getOrDefault(corner, 0);
        boolean top = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT;
        boolean left = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT;
        int inset = mapCorner() == corner ? mapHeight() : 0;
        int x = left ? marginX : UiScale.width() - w - marginX;
        int y = top ? marginY + inset + offset : UiScale.height() - h - marginY - inset - offset;
        USED.put(corner, offset + h + STACK_GAP);
        USED_WIDTH.merge(corner, w + marginX, Math::max);
        return new int[] {x, y};
    }

    /**
     * Сколько места занято в углу экрана, {ширина, высота} от самого угла в единицах интерфейса (1.30): зона карты и стопка
     * элементов последнего кадра. Для того, кто ходит по экрану и должен углы обойти (указатель на место).
     */
    public static int[] occupied(Corner corner) {
        boolean fresh = Math.abs(Minecraft.getInstance().getFrameTimeNs() - frame) < USED_NS;
        int stack = fresh ? USED.getOrDefault(corner, 0) : 0;
        int map = mapCorner() == corner ? mapHeight() : 0;
        return new int[] {Math.max(map, fresh ? USED_WIDTH.getOrDefault(corner, 0) : 0), stack + map};
    }
}
