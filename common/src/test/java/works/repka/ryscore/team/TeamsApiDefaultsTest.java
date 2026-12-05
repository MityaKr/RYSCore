package works.repka.ryscore.team;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Новые методы 1.23 со значениями по умолчанию: старые реализации компилируются и работают без правок. */
class TeamsApiDefaultsTest {
    /** Реализация в духе модов до 1.23: только обязательные методы. */
    private static final TeamsApi OLD = new TeamsApi() {
        @Override
        public UUID teamOf(UUID player) {
            return player;
        }

        @Override
        public Collection<UUID> members(UUID team) {
            return List.of(team, UUID.randomUUID());
        }

        @Override
        public boolean can(UUID player, String permission) {
            return true;
        }

        @Override
        public void post(UUID team, Post post) {}
    };

    @Test
    void withoutServerNobodyIsOnline() {
        UUID team = UUID.randomUUID();
        assertTrue(OLD.onlineMembers(team).isEmpty());
        assertFalse(OLD.anyOnline(team));
        assertTrue(TeamsApi.get().onlineMembers(team).isEmpty(), "соло без сервера");
    }

    @Test
    void anyOnlineFollowsOnlineMembers() {
        UUID team = UUID.randomUUID(), player = UUID.randomUUID();
        TeamsApi api = new TeamsApi() {
            @Override
            public UUID teamOf(UUID p) {
                return team;
            }

            @Override
            public Collection<UUID> members(UUID t) {
                return List.of(player);
            }

            @Override
            public Collection<UUID> onlineMembers(UUID t) {
                return List.of(player);
            }

            @Override
            public boolean can(UUID p, String permission) {
                return true;
            }

            @Override
            public void post(UUID t, Post post) {}
        };
        assertTrue(api.anyOnline(team));
    }

    @Test
    void oldListenerIgnoresCreated() {
        TeamsApi.Listener old = new TeamsApi.Listener() {
            @Override
            public void onDisbanded(UUID team) {}
        };
        assertDoesNotThrow(() -> old.onCreated(UUID.randomUUID(), null));
    }
}
