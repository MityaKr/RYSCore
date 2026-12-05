package works.repka.ryscore.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 1.24: реестр меток с сервера: замена по id, кто видит, ревизия, очистка при остановке сервера. */
class ServerMarkersTest {
    static final ResourceLocation NODES = ResourceLocation.fromNamespaceAndPath("prolom", "nodes");
    static final UUID TEAM = UUID.randomUUID(), PLAYER = UUID.randomUUID(), OTHER = UUID.randomUUID();

    @AfterEach
    void clean() {
        ServerMarkers.clearAll();
    }

    private static ServerMarkers.Marker marker(UUID id, String label, ServerMarkers.Audience who) {
        return ServerMarkers.Marker.builder(NODES, id).pos(Level.OVERWORLD, 10, 64, 20).label(Component.literal(label)).audience(who).build();
    }

    @Test
    void putReplaceRemove() {
        UUID a = UUID.randomUUID();
        long r0 = ServerMarkers.revision();
        ServerMarkers.put(marker(a, "Узел", ServerMarkers.Audience.everyone()));
        ServerMarkers.put(marker(a, "Узел Коры", ServerMarkers.Audience.everyone()));
        assertEquals(1, ServerMarkers.markers().size());
        assertEquals("Узел Коры", ServerMarkers.markers().get(0).label().getString());
        assertTrue(ServerMarkers.revision() > r0);
        long r1 = ServerMarkers.revision();
        assertFalse(ServerMarkers.remove(NODES, UUID.randomUUID()), "чужой id");
        assertEquals(r1, ServerMarkers.revision(), "ничего не изменилось");
        assertTrue(ServerMarkers.remove(NODES, a));
        assertTrue(ServerMarkers.markers().isEmpty());
    }

    @Test
    void audience() {
        ServerMarkers.put(marker(UUID.randomUUID(), "все", ServerMarkers.Audience.everyone()));
        ServerMarkers.put(marker(UUID.randomUUID(), "команда", ServerMarkers.Audience.team(TEAM)));
        ServerMarkers.put(marker(UUID.randomUUID(), "игрок", ServerMarkers.Audience.player(PLAYER)));
        assertEquals(List.of("все", "команда", "игрок"), labels(ServerMarkers.visibleTo(PLAYER, TEAM)));
        assertEquals(List.of("все", "команда"), labels(ServerMarkers.visibleTo(OTHER, TEAM)));
        assertEquals(List.of("все"), labels(ServerMarkers.visibleTo(OTHER, OTHER)));
    }

    @Test
    void clearAllKeepsLayers() {
        ServerMarkers.layer(ServerMarkers.Layer.builder(NODES).name(Component.literal("Узлы")).icon("TARGET").build());
        ServerMarkers.put(marker(UUID.randomUUID(), "узел", ServerMarkers.Audience.everyone()));
        ServerMarkers.clearAll();
        assertTrue(ServerMarkers.markers().isEmpty());
        assertEquals("Узлы", ServerMarkers.layerById(NODES).name().getString());
    }

    @Test
    void markerNeedsPlace() {
        assertThrows(NullPointerException.class, () -> ServerMarkers.Marker.builder(NODES, UUID.randomUUID()).build());
    }

    private static List<String> labels(List<ServerMarkers.Marker> markers) {
        return markers.stream().map(m -> m.label().getString()).toList();
    }
}
