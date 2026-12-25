package works.repka.ryscore.ui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import works.repka.ryscore.RYSCore;

/**
 * Общие уведомления семьи (1.9.2). Каждое уведомление — настоящий тост игры ({@link Toast}): очередь и места даёт колонка
 * тостов игры, она рисует их поверх мира, открытых окон и чужих панелей и прячет на F1. С 1.17 место выбирает игрок
 * ({@link #place()}): справа (по умолчанию) колонка тостов встаёт под карту и табло в этом углу ({@link Anchors#occupied}), по центру и слева
 * уведомления семьи идут своей стопкой (по центру под боссбарами). Уведомление выезжает сверху вниз и уходит вверх. Ядро добавляет к этому вид по теме, паузу при наведении, клик и крестик в открытом окне,
 * клавишу мода в мире ({@link #press}), сводку для серии и свои звуки вместо шороха тоста игры.
 *
 * <p>С 1.33, пока открыто окно семьи ({@link ScaledScreen}), карточки встают мимо его рамки ({@link NoticeSpot}), а если окно
 * во весь экран, чужие неважные ждут в очереди ({@link NoticeHold}) и показываются, когда оно закроется.
 *
 * <p>Моды друг о друге не знают: каждый отдаёт {@link Notice} со своим источником. Правило семьи: своих тостов
 * в других местах экрана моды не рисуют.
 */
public final class Notices {
    /**
     * Где стоят уведомления (1.17, {@code config/ryscore/ui.json}, поле {@code noticePlace}). Справа: колонка тостов игры
     * под зоной карты, если карта в правом верхнем углу. По центру: под боссбарами; подсказка Jade по умолчанию тоже сверху
     * по центру и может лечь рядом. Слева: под зоной карты, если карта в левом верхнем углу.
     */
    public enum Place { RIGHT, CENTER, LEFT }

    /** Сколько карточек источника видно до того, как следующие сложатся в сводку; в низком окне — одна. */
    private static final int CARDS_BEFORE_SUMMARY = 2;
    private static final int LOW_WINDOW = 540;
    /** Звук квеста в серии не чаще раза в 1,5 с. */
    private static final long QUEST_SOUND_GAP = 1500;
    private static final List<NoticeToast> ACTIVE = new ArrayList<>();
    private static final List<String> PLAYED = new ArrayList<>();
    /** Чужие неважные, пришедшие при открытом окне семьи во весь экран (1.33). */
    private static final NoticeHold<NoticeToast> HELD = new NoticeHold<>();
    private static final String MORE = "more";
    private static long lastQuestSound;

    private Notices() {}

    /** Показывает уведомление или обновляет видимое с тем же источником и id. Из другого потока уходит в поток клиента. */
    public static void show(Notice notice) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(() -> show(notice));
            return;
        }
        prune();
        NoticeToast same = find(notice.source, notice.id);
        if (same != null) {
            if (same.replace(notice)) return;
            // новое содержимое выше прежнего: старая карточка уходит, новая встаёт в колонку заново
            same.dismiss();
        }
        HELD.remove(notice.source, notice.id);
        if (holds(notice)) {
            HELD.add(notice.source, notice.id, notice.weight(), new NoticeToast(notice));
            return;
        }
        if (notice.kind == Notice.Kind.CARD && notice.summaryTitle != null) {
            int limit = mc.getWindow().getHeight() < LOW_WINDOW ? 1 : CARDS_BEFORE_SUMMARY;
            int cards = 0;
            NoticeToast summary = null;
            for (NoticeToast t : ACTIVE) {
                if (!t.notice.source.equals(notice.source) || t.leaving()) continue;
                if (t.notice.kind == Notice.Kind.SUMMARY) summary = t;
                else if (t.notice.kind == Notice.Kind.CARD && t.notice.summaryTitle != null) cards++;
            }
            if (summary != null) {
                summary.absorb(notice);
                playOnce(notice.sound);
                return;
            }
            if (cards >= limit) {
                Notice sum = Notice.summary(notice.source, "summary");
                sum.summaryTitle = notice.summaryTitle;
                sum.summaryLine = notice.summaryLine;
                sum.key = notice.key;
                sum.hidden = notice.hidden;
                sum.sound = notice.sound;
                NoticeToast toast = new NoticeToast(sum);
                toast.absorb(notice);
                add(mc, toast);
                return;
            }
        }
        add(mc, new NoticeToast(notice));
    }

    private static void add(Minecraft mc, NoticeToast toast) {
        ACTIVE.add(toast);
        mc.getToasts().addToast(toast);
    }

    /** Убирает уведомление, если оно видно или ждёт места. */
    public static void dismiss(String source, String id) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(() -> dismiss(source, id));
            return;
        }
        HELD.remove(source, id);
        NoticeToast t = find(source, id);
        if (t != null) t.dismiss();
    }

    /** Видно ли уведомление, ждёт ли оно места в колонке или закрытия окна. */
    public static boolean showing(String source, String id) {
        prune();
        if (HELD.contains(source, id)) return true;
        NoticeToast t = find(source, id);
        return t != null && !t.leaving();
    }

    /**
     * Клавиша мода в мире: самое новое видимое уведомление источника с действием выполняет его и уходит.
     * @return было ли такое уведомление; если нет, клавиша работает как обычно
     */
    public static boolean press(String source) {
        prune();
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            NoticeToast t = ACTIVE.get(i);
            if (t.notice.source.equals(source) && t.onScreen() && t.notice.action != null) {
                t.notice.action.run();
                t.dismiss();
                return true;
            }
        }
        return false;
    }

    /**
     * Клавиши ядра «Принять» и «Отказать» (1.14): верхнее видимое уведомление, у которого есть кнопка {@link Notice#accept}
     * или {@link Notice#decline}, выполняет её и уходит.
     * @return было ли такое уведомление
     */
    public static boolean answer(boolean yes) {
        prune();
        for (NoticeToast t : List.copyOf(ACTIVE)) {
            if (!t.onScreen() || t.leaving()) continue;
            Notice.Button b = yes ? t.notice.accept : t.notice.decline;
            if (b == null) continue;
            b.action().run();
            t.dismiss();
            return true;
        }
        return false;
    }

    /** Общая настройка семьи «Звук уведомлений». */
    public static boolean soundOn() {
        return UiConfig.get().noticeSound;
    }

    public static void setSoundOn(boolean on) {
        UiConfig.get().noticeSound = on;
        UiConfig.save();
    }

    /** Громкость звуков уведомлений, 0–1. По умолчанию обычная (1). */
    public static float volume() {
        return Math.max(0, Math.min(100, UiConfig.get().noticeVolume)) / 100f;
    }

    /** Место уведомлений, выбранное игроком. */
    public static Place place() {
        Place p = UiConfig.get().noticePlace;
        return p == null ? Place.RIGHT : p;
    }

    public static void setPlace(Place place) {
        if (UiConfig.get().noticePlace == place) return;
        UiConfig.get().noticePlace = java.util.Objects.requireNonNull(place);
        UiConfig.save();
    }

    // --- придержанные, пока открыто окно во весь экран (1.33) ---

    /** Открыто ли окно семьи, рядом с которым не встаёт даже узкая карточка. Ещё не нарисованное считается таким же. */
    private static boolean covered() {
        if (!(Minecraft.getInstance().screen instanceof ScaledScreen s)) return false;
        if (!s.seenDrawn()) return true;
        NoticeSpot.Box frame = s.seenFrame();
        return frame != null && NoticeSpot.full(Minecraft.getInstance().getWindow().getGuiScaledWidth(), frame, (float) NoticeToast.gui(NoticeToast.NARROW));
    }

    private static boolean holds(Notice n) {
        return !n.urgent() && covered() && Minecraft.getInstance().screen instanceof ScaledScreen s && !s.ownsNotice(n.source);
    }

    /**
     * Карточка встала на экран или стоит на нём, а поверх открылось чужое окно: уходит без следа и ждёт в очереди; та, что
     * уже показана больше чем наполовину, второй раз не придёт. Спрятанную самим модом ({@link Notice#hiddenWhen}) не трогаем.
     */
    static boolean pull(NoticeToast toast) {
        if (toast.leaving() || !holds(toast.notice) || toast.hiddenNow()) return false;
        ACTIVE.remove(toast);
        if (!toast.mostlySeen()) HELD.add(toast.notice.source, toast.notice.id, toast.notice.weight(), NoticeToast.again(toast));
        return true;
    }

    /** Каждый тик клиента (зовёт загрузчик): окно закрылось, придержанные показываются по порядку, свёрнутые одним числом. */
    public static void clientTick() {
        if (HELD.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            HELD.clear();
            return;
        }
        if (covered()) return;
        for (NoticeToast t : HELD.drain(t -> !t.hiddenNow())) {
            // сводка уже сложена, карточка идёт обычным путём и может сложиться с соседними
            if (t.notice.kind == Notice.Kind.SUMMARY || t.rang()) add(mc, t);
            else show(t.notice);
        }
        int more = HELD.takeFolded();
        if (more > 0) {
            Notice.row(Notice.CORE, MORE).icon(Icons.Shape.BELL)
                .title(net.minecraft.network.chat.Component.translatable("ryscore.notice.more", more).getString()).millis(3500).show();
        }
    }

    // --- для загрузчика ---

    private static long bossFrame = -1;
    private static int bossBottom;

    /** Нижний край боссбара, нарисованного в этом кадре, в единицах GUI игры: уведомления по центру встают ниже. */
    public static void bossBar(int bottom) {
        long frame = Minecraft.getInstance().getFrameTimeNs();
        if (frame != bossFrame) {
            bossFrame = frame;
            bossBottom = 0;
        }
        bossBottom = Math.max(bossBottom, bottom);
    }

    private static long windowFrame = -1;
    private static double windowRight;

    /** Правый край открытого окна семьи в единицах интерфейса (1.31), говорит {@link Kit#close} в кадре окна. */
    static void windowRight(double right) {
        long frame = Minecraft.getInstance().getFrameTimeNs();
        double at = UiScale.toGui(right);
        windowRight = frame == windowFrame ? Math.max(windowRight, at) : at;
        windowFrame = frame;
    }

    /** Сколько единиц GUI игры свободно справа от окна семьи этого кадра; окна нет или место не справа: без предела. */
    static double freeRight() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null || place() != Place.RIGHT || windowFrame != mc.getFrameTimeNs()) return Double.MAX_VALUE;
        return mc.getWindow().getGuiScaledWidth() - windowRight - NoticePlace.GAP;
    }

    /** Кадр открытого окна семьи: рамка, место от окна и верх колонок. Нет окна или его рамка неизвестна: {@code null}. */
    static NoticeSpot.@org.jetbrains.annotations.Nullable View view() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof ScaledScreen s) || s.seenFrame() == null) return null;
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        return new NoticeSpot.View(place(), sw, sh, s.seenFrame(), s.seenArea(), columnTop(Anchors.Corner.TOP_RIGHT, sh), columnTop(Anchors.Corner.TOP_LEFT, sh),
            NoticePlace.base(bossBottom()), UiScale.pixels(), works.repka.ryscore.theme.ThemeManager.get().id);
    }

    /** Верх колонки в верхнем углу: под картой и табло. */
    private static float columnTop(Anchors.Corner corner, int screenH) {
        return NoticePlace.under((float) UiScale.toGui(Anchors.topInset(corner)), (float) UiScale.toGui(Anchors.occupied(corner)[1]), screenH);
    }

    /** Место уведомления мимо открытого окна: колонка сбоку, ряд над окном или под ним, место внутри или середина шапки. */
    private static float[] besideWindow(NoticeToast n, NoticeSpot.Spot at, int screenW, int index, float vanillaX) {
        List<NoticeToast> above = ACTIVE.stream().filter(t -> t != n && t.slot >= 0 && t.slot < index && t.onScreen())
            .filter(t -> t.spot() != null && t.spot().kind() == at.kind()).sorted(java.util.Comparator.comparingInt(t -> t.slot)).toList();
        int w = n.width(), h = n.height();
        float[] before = new float[above.size()];
        int[] heights = new int[above.size()];
        int[][] column = new int[above.size()][];
        for (int i = 0; i < above.size(); i++) {
            NoticeToast t = above.get(i);
            before[i] = t.width();
            heights[i] = t.height();
            column[i] = new int[] {t.slot, heights[i]};
        }
        // справа стоят и тосты игры: там места их колонки, иначе своя стопка
        float target = at.kind() == NoticeSpot.Kind.RIGHT ? at.top() + NoticePlace.column(index, column)
            : at.kind().row() ? at.top() : NoticePlace.stack(at.top(), heights);
        float top = n.stackTo(index, target);
        return new float[] {NoticeSpot.x(at, place(), screenW, w, before), NoticePlace.slide(top, h, NoticePlace.progress(screenW, w, vanillaX))};
    }

    /** Нижний край уведомлений справа в единицах интерфейса или 0: указатель на место стоит ниже и под ними не прячется (1.31). */
    public static int bottomRight() {
        if (place() != Place.RIGHT) return 0;
        double bottom = 0;
        for (NoticeToast t : ACTIVE) if (t.onScreen()) bottom = Math.max(bottom, t.bounds()[1] + t.bounds()[3]);
        return (int) Math.ceil(UiScale.fromGui(bottom));
    }

    private static int bossBottom() {
        return bossFrame == Minecraft.getInstance().getFrameTimeNs() ? bossBottom : 0;
    }

    /**
     * Место тоста игры в колонке: колонка поставила его в {@code (x, y)} (выезд справа, место {@code index}), ядро
     * возвращает, куда его поставить на самом деле. Уведомление семьи стоит по выбору игрока и выезжает сверху; чужой тост
     * при месте «справа» сдвигается под зону карты вместе с колонкой, иначе остаётся где был.
     */
    public static float[] toastAt(Toast toast, int screenW, int index, float x, float y) {
        Place place = place();
        boolean notice = toast instanceof NoticeToast;
        if (toast instanceof NoticeToast n) {
            NoticeSpot.Spot at = n.spot();
            if (at != null) return besideWindow(n, at, screenW, index, x);
        }
        if (place == Place.RIGHT) {
            float base = columnTop(Anchors.Corner.TOP_RIGHT, Minecraft.getInstance().getWindow().getGuiScaledHeight());
            if (!notice) return new float[] {x, y + base};
            NoticeToast n = (NoticeToast) toast;
            int[][] above = ACTIVE.stream().filter(t -> t != n && t.slot >= 0 && t.slot < index && t.onScreen())
                .sorted(java.util.Comparator.comparingInt(t -> t.slot)).map(t -> new int[] {t.slot, t.height()}).toArray(int[][]::new);
            float top = n.stackTo(index, base + NoticePlace.column(index, above));
            return new float[] {NoticePlace.x(place, screenW, toast.width()), NoticePlace.slide(top, toast.height(), NoticePlace.progress(screenW, toast.width(), x))};
        }
        if (!notice) return new float[] {x, y};
        NoticeToast n = (NoticeToast) toast;
        float zone = place == Place.CENTER ? bossBottom() : (float) UiScale.toGui(Anchors.topInset(Anchors.Corner.TOP_LEFT));
        int[] above = ACTIVE.stream().filter(t -> t != n && t.slot >= 0 && t.slot < index && t.onScreen()).mapToInt(NoticeToast::height).toArray();
        float top = n.stackTo(index, NoticePlace.stack(NoticePlace.base(zone), above));
        return new float[] {NoticePlace.x(place, screenW, toast.width()), NoticePlace.slide(top, toast.height(), NoticePlace.progress(screenW, toast.width(), x))};
    }

    /**
     * Нажатие мыши в открытом окне, координаты в единицах GUI игры.
     * @return попало ли нажатие в уведомление; тогда в окно под ним оно не идёт
     */
    public static boolean click(double x, double y, int button) {
        prune();
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            if (ACTIVE.get(i).click(x, y, button)) return true;
        }
        return false;
    }

    /** Лежит ли курсор на уведомлении: отпускание кнопки над ним тоже не уходит в окно. */
    public static boolean over(double x, double y) {
        for (NoticeToast t : ACTIVE) {
            if (t.contains(x, y)) return true;
        }
        return false;
    }

    /** Тост игры, у которого свой звук: шорох появления и ухода тоста игры для него не играет. */
    public static boolean silent(Toast toast) {
        return toast instanceof NoticeToast;
    }

    // --- внутри ядра ---

    static void finished(NoticeToast toast) {
        ACTIVE.remove(toast);
    }

    private static NoticeToast find(String source, String id) {
        for (NoticeToast t : ACTIVE) {
            if (t.notice.source.equals(source) && t.notice.id.equals(id) && !t.leaving()) return t;
        }
        return null;
    }

    /** Колонка тостов игры очищается при смене мира: что игра забыла, забываем и мы. */
    private static void prune() {
        var toasts = Minecraft.getInstance().getToasts();
        ACTIVE.removeIf(t -> toasts.getToast(NoticeToast.class, t.getToken()) == null);
    }

    /** Звук карточки, когда она показалась. Серия квестов звенит один раз. */
    static void playOnce(Notice.Sound sound) {
        if (sound == Notice.Sound.NONE) return;
        long now = System.currentTimeMillis();
        if (sound == Notice.Sound.QUEST) {
            if (now - lastQuestSound < QUEST_SOUND_GAP) return;
            lastQuestSound = now;
        }
        play(sound);
    }

    /**
     * Мягкие короткие звуки из звуков игры, громкость обычная. Нота «колокольчик» нотного блока (в звуках игры громкость 1)
     * даёт звон, перелив аметиста (в звуках игры громкость 0,2, поэтому тише сам по себе) — мягкий хвост.
     * Квест: один звон. Веха: две ноты вверх. Глава: три ноты вверх. Эпоха: три ноты и аккорд с колоколом. Шаг нот 100 мс.
     */
    static void play(Notice.Sound sound) {
        if (!soundOn() || sound == Notice.Sound.NONE) return;
        float v = volume();
        SoundEvent chime = SoundEvents.NOTE_BLOCK_CHIME.value(), bell = SoundEvents.NOTE_BLOCK_BELL.value();
        SoundEvent shimmer = SoundEvents.AMETHYST_BLOCK_CHIME;
        switch (sound) {
            case QUEST -> {
                note(chime, 1.26f, v, 0);
                note(shimmer, 1.2f, v, 0);
            }
            case MILESTONE -> {
                note(chime, 1.0f, v, 0);
                note(chime, 1.5f, v, 2);
                note(shimmer, 1.2f, v, 2);
            }
            case CHAPTER -> {
                note(chime, 1.0f, v, 0);
                note(chime, 1.26f, v, 2);
                note(chime, 1.5f, v, 4);
                note(shimmer, 1.2f, v, 4);
            }
            case EPOCH -> {
                note(chime, 1.0f, v, 0);
                note(chime, 1.26f, v, 2);
                note(chime, 1.5f, v, 4);
                note(chime, 2.0f, v, 6);
                note(bell, 1.0f, v, 6);
                note(shimmer, 1.0f, v, 6);
            }
            case INVITE -> {
                note(chime, 1.5f, v, 0);
                note(chime, 1.26f, v, 2);
            }
            default -> {
            }
        }
    }

    private static void note(SoundEvent event, float pitch, float volume, int ticks) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        SimpleSoundInstance instance = SimpleSoundInstance.forUI(event, pitch, volume);
        if (ticks <= 0) sounds.play(instance);
        else sounds.playDelayed(instance, ticks);
        String line = event.getLocation() + " volume " + volume + " pitch " + pitch + " delay " + ticks * 50 + "ms";
        PLAYED.add(line);
        if (PLAYED.size() > 64) PLAYED.removeFirst();
        RYSCore.LOG.debug("Notice sound: {}", line);
    }

    // --- для автотестов ---

    /** Сыгранные звуки уведомлений (событие, громкость, тон, задержка), последние 64. */
    public static List<String> playedForTest() {
        return List.copyOf(PLAYED);
    }

    /** Видимые и ждущие уведомления: «источник/id вид». */
    public static List<String> activeForTest() {
        prune();
        List<String> out = new ArrayList<>();
        for (NoticeToast t : ACTIVE) out.add(t.notice.source + "/" + t.notice.id + " " + t.notice.kind + (t.onScreen() ? " on" : " queued"));
        return out;
    }

    /** Прямоугольник уведомления на экране в единицах GUI игры (x, y, w, h), или null. */
    public static int[] boundsForTest(String source, String id) {
        NoticeToast t = find(source, id);
        return t == null || !t.onScreen() ? null : t.bounds();
    }

    /** Придержанные, пока открыто окно во весь экран: сколько ждёт целиком и сколько свернулось в число (1.33). */
    public static int[] heldForTest() {
        return new int[] {HELD.size(), HELD.folded()};
    }

    /** Где стоит уведомление у открытого окна семьи: {@code RIGHT, LEFT, ABOVE, BELOW, AREA, OVER} или пусто (1.33). */
    public static String spotForTest(String source, String id) {
        NoticeToast t = find(source, id);
        return t == null || !t.onScreen() || t.spot() == null ? "" : t.spot().kind().name();
    }

    /** Рамка открытого окна семьи в единицах GUI игры (x, y, w, h) или null (1.33). */
    public static float[] windowForTest() {
        NoticeSpot.View v = view();
        return v == null ? null : new float[] {v.frame().x(), v.frame().y(), v.frame().w(), v.frame().h()};
    }

    public static void clearForTest() {
        HELD.clear();
        for (NoticeToast t : List.copyOf(ACTIVE)) t.dismiss();
        Minecraft.getInstance().getToasts().clear();
        ACTIVE.clear();
    }
}
