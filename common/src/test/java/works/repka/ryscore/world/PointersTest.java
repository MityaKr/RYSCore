package works.repka.ryscore.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 1.30: указатели на места: предел, важность, срок, приход и возвращение, другое измерение; именованные места. */
class PointersTest {
    private static final long NOW = System.currentTimeMillis();

    @AfterEach
    void clean() {
        Pointers.clear();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("test", path);
    }

    private static Pointers.Pointer.Builder at(String path, double x) {
        return Pointers.Pointer.builder(id(path)).pos(Level.OVERWORLD, x, 64, 0).name(Component.literal(path));
    }

    private static List<String> shown() {
        return Pointers.shown(Level.OVERWORLD).stream().map(p -> p.id().getPath()).toList();
    }

    @Test
    void noMoreThanTwoImportantFirstThenLatest() {
        Pointers.show(at("a", 100).build());
        Pointers.show(at("b", 200).build());
        assertEquals(List.of("b", "a"), shown(), "из равных первым тот, что поставлен позже");
        Pointers.show(at("c", 300).priority(-1).build());
        assertEquals(List.of("b", "a"), shown());
        Pointers.show(at("d", 400).priority(10).build());
        assertEquals(List.of("d", "b"), shown());
        assertTrue(Pointers.has(id("a")), "вытесненный ждёт");
        assertTrue(Pointers.remove(id("d")));
        assertFalse(Pointers.remove(id("d")));
        assertEquals(List.of("b", "a"), shown());
        Pointers.removeAll("test");
        assertEquals(List.of(), shown());
    }

    @Test
    void goneWhenThePlayerArrives() {
        AtomicInteger arrived = new AtomicInteger();
        Pointers.show(at("rock", 100).radius(5).onArrive(arrived::incrementAndGet).build());
        Pointers.tick(NOW, Level.OVERWORLD, 90, 64, 0);
        assertEquals(List.of("rock"), shown());
        Pointers.tick(NOW, Level.NETHER, 100, 64, 0);
        assertEquals(List.of("rock"), shown(), "те же координаты в другом измерении это не приход");
        Pointers.tick(NOW, Level.OVERWORLD, 96, 64, 0);
        assertEquals(List.of(), shown());
        assertFalse(Pointers.has(id("rock")));
        assertEquals(1, arrived.get());
    }

    @Test
    void returnsWhenThePlayerLeftFarEnough() {
        AtomicInteger arrived = new AtomicInteger();
        Pointers.Pointer rock = at("rock", 0).radius(5).returnsAt(64).onArrive(arrived::incrementAndGet).build();
        Pointers.show(rock);
        Pointers.tick(NOW, Level.OVERWORLD, 1, 64, 0);
        assertEquals(List.of(), shown());
        assertTrue(Pointers.has(id("rock")));
        Pointers.show(at("rock", 0).name(Component.literal("другое имя")).radius(5).returnsAt(64).build());
        assertEquals(List.of(), shown(), "то же место: игрок там уже был");
        Pointers.tick(NOW, Level.OVERWORLD, 60, 64, 0);
        assertEquals(List.of(), shown());
        Pointers.tick(NOW, Level.OVERWORLD, 70, 64, 0);
        assertEquals(List.of("rock"), shown(), "возродился далеко: указатель снова ведёт");
        Pointers.tick(NOW, Level.OVERWORLD, 1, 64, 0);
        Pointers.show(at("rock", 500).build());
        assertEquals(List.of("rock"), shown(), "место переехало");
        assertEquals(1, arrived.get());
    }

    @Test
    void arrivalMayShowTheNextOne() {
        Pointers.show(at("first", 0).onArrive(() -> Pointers.show(at("second", 50).build())).build());
        Pointers.tick(NOW, Level.OVERWORLD, 0, 64, 0);
        assertEquals(List.of("second"), shown());
    }

    @Test
    void lifetimeAndDimension() {
        Pointers.show(at("brief", 100).until(NOW + 60_000).build());
        Pointers.show(Pointers.Pointer.builder(id("nether")).pos(Level.NETHER, 0, 64, 0).priority(5).build());
        assertEquals(List.of("brief"), shown(), "другое измерение места не занимает");
        assertEquals(1, Pointers.shown(Level.NETHER).size());
        Pointers.tick(NOW + 59_000, Level.OVERWORLD, 0, 64, 0);
        assertTrue(Pointers.has(id("brief")));
        Pointers.tick(NOW + 61_000, Level.NETHER, 500, 64, 0);
        assertFalse(Pointers.has(id("brief")), "срок идёт в любом измерении");
    }

    @Test
    void namedPlaces() {
        ResourceLocation rock = id("iron_rock");
        assertNull(Places.find(rock));
        Places.provide(rock, () -> null);
        assertTrue(Places.known(rock));
        assertNull(Places.find(rock), "места сейчас нет");
        Places.provide(rock, () -> Places.Place.builder(Level.OVERWORLD, 1, 2, 3).name(Component.literal("скала")).radius(9).build());
        Places.Place place = Places.find(rock);
        assertNotNull(place);
        Pointers.Pointer p = Pointers.Pointer.builder(rock).at(place).build();
        assertEquals("скала", p.name().getString());
        assertEquals(9, p.radius());
        assertEquals(3, p.z());
        Places.provide(rock, () -> {
            throw new IllegalStateException("чужая ошибка");
        });
        assertNull(Places.find(rock));
        Places.unregister(rock);
        assertFalse(Places.known(rock));
    }
}
