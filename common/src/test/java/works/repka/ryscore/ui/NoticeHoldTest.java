package works.repka.ryscore.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** 1.33: придержанные уведомления: порядок, замена по ключу, предел, свои и чужие окна. */
class NoticeHoldTest {
    @Test
    void keepsOrderAndReplacesByKey() {
        NoticeHold<String> q = new NoticeHold<>(4);
        q.add("quests", "a", 1, "a1");
        q.add("teams", "a", 0, "t");
        q.add("quests", "a", 1, "a2");
        assertTrue(q.contains("quests", "a"));
        assertEquals(List.of("t", "a2"), q.drain(v -> true), "новое с тем же ключом одно и стоит по времени прихода");
        assertTrue(q.isEmpty());
        assertEquals(0, q.takeFolded());
    }

    @Test
    void foldsTheOldestOfTheLightest() {
        NoticeHold<String> q = new NoticeHold<>(3);
        q.add("quests", "chapter", 2, "chapter");
        q.add("teams", "row1", 0, "row1");
        q.add("quests", "card", 1, "card");
        q.add("teams", "row2", 0, "row2");
        q.add("quests", "epoch", 2, "epoch");
        q.add("quests", "card2", 1, "card2");
        assertEquals(3, q.size());
        assertEquals(3, q.folded());
        assertEquals(List.of("chapter", "epoch", "card2"), q.drain(v -> true), "крупное сворачивается последним");
        assertEquals(3, q.takeFolded());
        assertTrue(q.isEmpty());
    }

    @Test
    void nothingIsLostOrCountedTwice() {
        NoticeHold<Integer> q = new NoticeHold<>();
        for (int i = 0; i < 40; i++) q.add("m", "id" + i, i % 3, i);
        assertEquals(40, q.size() + q.folded());
        assertEquals(NoticeHold.LIMIT, q.size());
        NoticeHold<String> same = new NoticeHold<>(1);
        same.add("m", "a", 0, "a");
        same.add("m", "b", 1, "b");
        same.add("m", "a", 0, "a again");
        assertEquals(1, same.folded(), "мигающее уведомление в счёте одно");
        assertEquals(1, same.size());
    }

    @Test
    void removeAndWaitingOnes() {
        NoticeHold<String> q = new NoticeHold<>(3);
        q.add("m", "a", 1, "a");
        q.add("m", "b", 1, "b");
        assertTrue(q.remove("m", "a"));
        assertFalse(q.remove("m", "a"));
        assertEquals(List.of(), q.drain(v -> !v.equals("b")), "ещё спрятанное ждёт дальше");
        assertTrue(q.contains("m", "b"));
        q.clear();
        assertTrue(q.isEmpty());
    }

    @Test
    void ownWindows() {
        assertTrue(NoticeHold.own("works.repka.rysquests.client.screen.BookScreen", Notice.QUESTS));
        assertTrue(NoticeHold.own("works.repka.rysmap.screen.MapScreen", Notice.CLAIMS), "земля живёт в окне карты");
        assertTrue(NoticeHold.own("works.repka.rysclaims.client.LandScreen", Notice.MAP));
        assertTrue(NoticeHold.own("works.repka.rysindex.ui.RecipeScreen", Notice.SCOPE));
        assertTrue(NoticeHold.own("works.repka.ryscore.action.KeysScreen", Notice.CORE));
        assertTrue(NoticeHold.own("works.repka.corebreaker.client.ConsoleScreen", "corebreaker"));
        assertTrue(NoticeHold.own("works.repka.rysmachines.client.window.MachineScreen", "rysmachines"));
        assertFalse(NoticeHold.own("works.repka.rysmap.screen.MapScreen", Notice.QUESTS));
        assertFalse(NoticeHold.own("works.repka.rysquests.client.screen.BookScreen", Notice.TEAMS));
        assertFalse(NoticeHold.own("works.repka.other.Quests", Notice.QUESTS), "имя класса не пакет");
    }
}
