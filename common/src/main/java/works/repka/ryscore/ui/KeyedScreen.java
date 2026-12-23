package works.repka.ryscore.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import works.repka.ryscore.action.Actions;

/**
 * Окно семьи, в котором клавиша инвентаря из настроек управления делает то же, что Esc (с 1.29, решение автора 24.12):
 * закрывает раскрытое, потом само окно. Наследник разбирает ввод в {@link #onKey}, {@link #onChar} и {@link #onPress},
 * говорит, где игрок печатает ({@link #typing}) и что занято самим окном.
 *
 * <p>Клавиша инвентаря приходит в {@link #onKey} уже как Esc, поэтому окну, которое разбирает Esc само, больше ничего не
 * нужно. {@link #layerOpen} нужен только окну, где раскрытое закрывается мимо {@link #onKey}.
 */
public abstract class KeyedScreen extends ScaledScreen {
    /** Буква той же клавиши приходит следом за нажатием, в той же пачке событий. */
    private static final long CHAR_MS = 100;
    /** До этого времени буква клавиши, которая сработала как Esc, никуда не печатается: ни сюда, ни в окно под закрытым. */
    private static long mutedUntil;
    /** Клавишу инвентаря не отпускали с прошлого нажатия или с открытия окна: её повторы окно не закрывают. */
    private boolean held;

    protected KeyedScreen(Component title) {
        super(title);
    }

    private static KeyMapping inventory() {
        return Minecraft.getInstance().options.keyInventory;
    }

    /** Фокус в поле ввода: буквы идут туда. */
    protected boolean typing() {
        return false;
    }

    /** Окно ждёт любую клавишу или кнопку (назначение): всё, даже Esc, приходит в {@link #onKey} и {@link #onPress} как есть. */
    protected boolean grabsKeys() {
        return false;
    }

    /** Раскрыт список или карточка: Esc и клавиша инвентаря сначала закрывают их через {@link #closeLayer}. */
    protected boolean layerOpen() {
        return false;
    }

    protected void closeLayer() {}

    /** Нажатие занято самим окном, даже если на этой клавише инвентарь. По умолчанию: сочетания с Ctrl и Alt (Ctrl + Z). */
    protected boolean shortcut(int key, int scan, int mods) {
        return CloseKey.combo(Actions.modsOf(inventory()), mods);
    }

    /** Кнопка мыши нужна самому окну: с инвентарём на ней она закрывает, только когда нажатие никому не пригодилось. */
    protected boolean ownButton(int button) {
        return button <= GLFW.GLFW_MOUSE_BUTTON_MIDDLE;
    }

    /** Нажатие клавиши; клавиша инвентаря вне поля ввода приходит сюда как Esc. */
    protected boolean onKey(int key, int scan, int mods) {
        return super.keyPressed(key, scan, mods);
    }

    protected boolean onChar(char c, int mods) {
        return super.charTyped(c, mods);
    }

    /** Кнопка мыши в единицах окна. */
    protected boolean onPress(double x, double y, int button) {
        return super.onClick(x, y, button);
    }

    /** Следующая буква того же нажатия никуда не печатается: клавиша уже сработала («/» ставит курсор в поиск). */
    protected static void muteChar() {
        mutedUntil = Util.getMillis() + CHAR_MS;
    }

    /** Буква нажатия, которое уже сработало: загрузчик не отдаёт её и чужому окну под закрытым (поиск творческого режима). */
    public static boolean charMuted() {
        return Util.getMillis() < mutedUntil;
    }

    /** Окно показано, в том числе снова, когда закрылось окно над ним: зажатая клавиша его не закроет, пока не отпустят. */
    @Override
    public void added() {
        super.added();
        InputConstants.Key k = InputConstants.getKey(inventory().saveString());
        held = k.getType() == InputConstants.Type.KEYSYM && k.getValue() > 0
            && InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), k.getValue());
    }

    @Override
    public final boolean keyPressed(int key, int scan, int mods) {
        mutedUntil = 0;
        boolean inv = inventory().matches(key, scan);
        boolean again = held;
        if (inv) held = true;
        CloseKey.Act act = CloseKey.key(key == GLFW.GLFW_KEY_ESCAPE, inv, again, grabsKeys(), typing(), layerOpen(), shortcut(key, scan, mods));
        if (act == CloseKey.Act.PASS) return onKey(key, scan, mods);
        if (key == GLFW.GLFW_KEY_ESCAPE) return perform(act, scan, mods);
        muteChar();
        perform(act, 0, 0);
        return true;
    }

    @Override
    public final boolean keyReleased(int key, int scan, int mods) {
        if (inventory().matches(key, scan)) held = false;
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public final boolean charTyped(char c, int mods) {
        return charMuted() || onChar(c, mods);
    }

    @Override
    protected final boolean onClick(double x, double y, int button) {
        if (!inventory().matchesMouse(button)) return onPress(x, y, button);
        boolean own = ownButton(button), grabs = grabsKeys(), typing = typing(), layer = layerOpen();
        boolean used = (own || grabs) && onPress(x, y, button);
        CloseKey.Act act = CloseKey.mouse(own, used, grabs, typing, layer);
        if (act == CloseKey.Act.PASS) return used;
        perform(act, 0, 0);
        return true;
    }

    private boolean perform(CloseKey.Act act, int scan, int mods) {
        return switch (act) {
            case LAYER -> {
                closeLayer();
                yield true;
            }
            case ESC -> onKey(GLFW.GLFW_KEY_ESCAPE, scan, mods);
            default -> true;
        };
    }
}
