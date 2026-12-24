package works.repka.ryscore.team;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;

/** 1.32.1: моды подписываются из конструкторов в разных потоках: никто не теряется, порядок одного мода прежний. */
class RegistryThreadsTest {
    private static final int THREADS = 8, EACH = 200;

    private record Mark(int thread, int index) implements TeamsApi.Listener {}

    /** Каждый поток зовёт {@code body} со своим номером, все стартуют разом. */
    private static void together(IntConsumer body) throws InterruptedException {
        CountDownLatch start = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int t = 0; t < THREADS; t++) {
            int id = t;
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    return;
                }
                body.accept(id);
            });
            thread.start();
            threads.add(thread);
        }
        start.countDown();
        for (Thread thread : threads) thread.join();
    }

    private static void check(List<Mark> seen) {
        for (int t = 0; t < THREADS; t++) {
            int id = t;
            List<Integer> own = seen.stream().filter(m -> m.thread == id).map(Mark::index).toList();
            assertEquals(EACH, own.size());
            for (int i = 0; i < EACH; i++) assertEquals(i, own.get(i));
        }
    }

    @Test
    void teamListeners() throws InterruptedException {
        together(t -> {
            for (int i = 0; i < EACH; i++) TeamsApi.listen(new Mark(t, i));
        });
        check(TeamsApi.listeners().stream().filter(Mark.class::isInstance).map(Mark.class::cast).toList());
    }

    @Test
    void teamCards() throws InterruptedException {
        List<Mark> asked = new ArrayList<>();
        together(t -> {
            for (int i = 0; i < EACH; i++) {
                Mark mark = new Mark(t, i);
                TeamCards.register(() -> {
                    asked.add(mark);
                    return null;
                });
            }
        });
        TeamCards.current();
        check(asked);
    }
}
