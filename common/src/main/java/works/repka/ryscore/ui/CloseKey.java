package works.repka.ryscore.ui;

/**
 * Что делает нажатие в окне семьи: клавиша инвентаря закрывает его так же, как Esc. Чистый счёт без игры, исполняет
 * {@link KeyedScreen}.
 */
final class CloseKey {
    enum Act {
        /** Не наше: окно разбирает нажатие само. */
        PASS,
        /** Съесть молча: повтор клавиши, которую держат. */
        IGNORE,
        /** Закрыть то, что раскрыто поверх окна или внутри него. */
        LAYER,
        /** Сделать то, что в этом месте делает Esc. */
        ESC
    }

    private CloseKey() {}

    /**
     * Клавиша.
     *
     * @param esc      это Esc
     * @param inv      это клавиша инвентаря
     * @param held     она не отпущена с прошлого нажатия или с открытия окна
     * @param grabs    окно ждёт любую клавишу (назначение)
     * @param typing   фокус в поле ввода
     * @param layer    раскрыт список или карточка
     * @param shortcut сочетание или клавиша заняты самим окном
     */
    static Act key(boolean esc, boolean inv, boolean held, boolean grabs, boolean typing, boolean layer, boolean shortcut) {
        if (grabs) return Act.PASS;
        if (esc) return layer ? Act.LAYER : Act.ESC;
        if (typing || !inv || shortcut) return Act.PASS;
        if (held) return Act.IGNORE;
        return layer ? Act.LAYER : Act.ESC;
    }

    /**
     * Кнопка мыши, на которую назначен инвентарь. Букву она не печатает, поэтому в поле ввода работает как Esc. Кнопки,
     * нужные самому окну, закрывают его, только когда нажатие никому не пригодилось.
     *
     * @param own    кнопка нужна самому окну
     * @param used   окно уже взяло нажатие (только для {@code own})
     * @param grabs  окно ждёт любую кнопку (назначение)
     * @param typing фокус в поле ввода был до нажатия
     * @param layer  список или карточка были раскрыты до нажатия
     */
    static Act mouse(boolean own, boolean used, boolean grabs, boolean typing, boolean layer) {
        if (grabs || own && (used || typing)) return Act.PASS;
        return layer ? Act.LAYER : Act.ESC;
    }

    /**
     * Занята ли клавиша инвентаря сочетанием: зажат Ctrl, Alt или Win, а сама она назначена без модификатора; или она
     * назначена с модификатором, а он не зажат. Флаги GLFW.
     */
    static boolean combo(int need, int mods) {
        return need != 0 ? (mods & need) != need : (mods & (2 | 4 | 8)) != 0;
    }
}
