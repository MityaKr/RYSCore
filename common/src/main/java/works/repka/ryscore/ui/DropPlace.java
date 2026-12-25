package works.repka.ryscore.ui;

/** Ширина и место раскрытого списка {@link Kit#dropdownList} (1.33): чистый расчёт без игры, под JUnit. */
final class DropPlace {
    /** Зазор списка до края окна или экрана. */
    static final int MARGIN = 4;

    private DropPlace() {}

    /**
     * Ширина списка: не уже кнопки и запрошенной ширины, по самой длинной строке ({@code content}), но не шире места между
     * {@code left} и {@code right}.
     */
    static int width(int asked, int button, float content, int left, int right) {
        int want = Math.max(Math.max(asked, button), (int) Math.ceil(content));
        return Math.max(1, Math.min(want, right - left));
    }

    /** Левый край: список шире кнопки стоит правым краем по ней, но не выходит за {@code left…right}. */
    static int x(int buttonX, int buttonW, int w, int left, int right) {
        int x = w > buttonW ? buttonX + buttonW - w : buttonX;
        return Math.max(left, Math.min(x, right - w));
    }

    /**
     * Границы списка {левый, правый}: окно с зазором, если кнопка стоит в нём, иначе экран.
     *
     * @param frame {левый край, правый край} окна или {@code null}, если оно неизвестно
     */
    static int[] bounds(int screenW, float[] frame, int buttonX, int buttonW) {
        int left = MARGIN, right = screenW - MARGIN;
        if (frame == null || buttonX < frame[0] || buttonX + buttonW > frame[1]) return new int[] {left, right};
        int l = Math.max(left, (int) Math.ceil(frame[0]) + MARGIN), r = Math.min(right, (int) Math.floor(frame[1]) - MARGIN);
        // кнопка у самого края окна: список не уже неё
        return new int[] {Math.min(l, buttonX), Math.max(r, buttonX + buttonW)};
    }
}
