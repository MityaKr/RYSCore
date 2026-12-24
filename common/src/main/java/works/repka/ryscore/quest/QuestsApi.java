package works.repka.ryscore.quest;

import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.Preview;

/**
 * Квесты для модов семьи (1.21): моды и машины двигают задания книги, не завися от RYSQuests. Только сервер, поток
 * сервера; с 1.30 ещё вызовы клиента: открыть книгу, открыть её на задании, узнать текущий шаг сюжета и что о нём сейчас на экране.
 * Реализует RYSQuests ({@link #provide}); без него книги нет: значения не хранятся, чтение отвечает 0, запись ничего не делает.
 *
 * <p>Два пути. Именованный счётчик ({@link #addCounter}) это число владельца прогресса под id вида {@code prolom:sections}:
 * задания типа {@code rysquests:counter} с этим id сами читают его, мод не знает, какие квесты его ждут, и квест, открытый
 * позже, видит накопленное. Прогресс отдельной задачи ({@link #setTaskProgress}) пишет значение одной задачи одного квеста.
 *
 * <p>Владелец: UUID игрока или команды. Книга сама приводит его к своему владельцу прогресса: в командном режиме игрок
 * считается за свою команду, в общем за сервер. Владелец может быть не в игре.
 *
 * <pre>{@code
 * QuestsApi.get().addCounter(team, ResourceLocation.parse("prolom:sections"), 1);
 * long held = QuestsApi.get().counter(player.getUUID(), ResourceLocation.parse("prolom:held"));
 * }</pre>
 */
@Preview(until = "rysquests 1.0")
public interface QuestsApi {
    /** Установлен ли RYSQuests. */
    default boolean present() {
        return false;
    }

    /** Чей прогресс двигает игрок: его команда, он сам или сервер, по режиму книги. Без RYSQuests это сам игрок. */
    default UUID ownerOf(ServerPlayer player) {
        return player.getUUID();
    }

    /** Значение счётчика владельца, 0 если его ещё нет. */
    long counter(UUID owner, ResourceLocation counter);

    /** Ставит значение счётчика (не меньше 0). @return новое значение */
    long setCounter(UUID owner, ResourceLocation counter, long value);

    /** Прибавляет к счётчику, можно отрицательное (не ниже 0). @return новое значение */
    long addCounter(UUID owner, ResourceLocation counter, long delta);

    /** Значение задачи квеста (номер с 0) у владельца; -1, если такого квеста или задачи нет. */
    int taskProgress(UUID owner, ResourceLocation quest, int task);

    /**
     * Ставит значение задачи, от 0 до цели задачи. Задача, которую книга опрашивает сама (предметы, статистика), может
     * перезаписать значение при следующем опросе. Квест, у которого после записи выполнены все задачи, завершается.
     *
     * @return false, если такого квеста или задачи нет или квест уже сделан
     */
    boolean setTaskProgress(UUID owner, ResourceLocation quest, int task, int value);

    /** Прибавляет к значению задачи, как {@link #setTaskProgress}. */
    boolean addTaskProgress(UUID owner, ResourceLocation quest, int task, int delta);

    // --- книга на экране (1.30), только клиент, главный поток ---

    /** Открывает книгу, как её клавиша. @return false: книги нет */
    default boolean openBook() {
        return false;
    }

    /**
     * Открывает книгу на задании: его карточка раскрыта, карта стоит на нём. Окно, открытое сейчас, закрывается.
     *
     * @return false, и ничего не открылось: книги нет, она ещё не пришла с сервера, такого задания нет или игроку рано о нём
     *     знать (скрытое, за стадией)
     */
    default boolean openQuest(ResourceLocation quest) {
        return false;
    }

    /**
     * Текущий шаг сюжета книги ({@code hud.story} в {@code book.json}): то, что игроку делать сейчас. Отвечает и тогда, когда
     * игрок снял шаг с экрана. {@code null}: у книги нет сюжетной цепочки, она пройдена или следующий шаг ещё закрыт.
     */
    default @Nullable ResourceLocation storyStep() {
        return null;
    }

    /**
     * Дело сюжета, как его видит игрок (1.31).
     *
     * @param quest задание
     * @param title его название
     * @param onScreen карточка задания сейчас на экране игры. Открытое окно не считается: под ним карточка та же. {@code false}:
     *     игрок снял её, спрятал карточки или им не хватило места
     * @param place куда ведёт указатель задания, или {@code null}: места у него нет или игрок уже дошёл
     */
    record StoryCard(ResourceLocation quest, Component title, boolean onScreen, @Nullable GlobalPos place) {}

    /**
     * Шаг сюжета вместе с его карточкой: свой экран мода не повторяет словами то, что уже говорит карточка книги, и не зовёт в
     * другую сторону. {@code null}, когда {@link #storyStep()} отвечает {@code null}; книга старее 1.31 тоже отвечает
     * {@code null}, тогда мод показывает своё как раньше. Можно звать каждый кадр.
     */
    default @Nullable StoryCard storyCard() {
        return null;
    }

    /**
     * Задание книги для чипа чужого окна (1.32).
     *
     * @param quest задание, для {@link #openQuest}
     * @param title его название
     */
    record QuestRef(ResourceLocation quest, Component title) {}

    /**
     * Задание, которое сейчас ждёт эту постройку (1.32): открытое игроку, видимое и ещё не сделанное. Несколько: шаг сюжета,
     * затем первое по порядку книги. {@code null}: такого нет, книги нет, она ещё не пришла с сервера или старше 1.32; тогда мод
     * ничего не показывает. Клиент, главный поток, можно звать каждую секунду.
     *
     * @param build id постройки из {@code builds.Builds}, у машин RYSMachines id машины
     */
    default @Nullable QuestRef questFor(ResourceLocation build) {
        return null;
    }

    /** Текущая реализация: «книги нет» или установленный RYSQuests. */
    static QuestsApi get() {
        return Holder.current;
    }

    /** Вызывает RYSQuests при запуске. */
    static void provide(QuestsApi implementation) {
        Holder.current = implementation;
    }

    final class Holder {
        private static volatile QuestsApi current = new QuestsApi() {
            @Override
            public long counter(UUID owner, ResourceLocation counter) {
                return 0;
            }

            @Override
            public long setCounter(UUID owner, ResourceLocation counter, long value) {
                return 0;
            }

            @Override
            public long addCounter(UUID owner, ResourceLocation counter, long delta) {
                return 0;
            }

            @Override
            public int taskProgress(UUID owner, ResourceLocation quest, int task) {
                return -1;
            }

            @Override
            public boolean setTaskProgress(UUID owner, ResourceLocation quest, int task, int value) {
                return false;
            }

            @Override
            public boolean addTaskProgress(UUID owner, ResourceLocation quest, int task, int delta) {
                return false;
            }
        };

        private Holder() {}
    }
}
