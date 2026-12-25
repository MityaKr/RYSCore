package works.repka.ryscore.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import works.repka.ryscore.DocExample;

/** Пример из docs/for-mods.md компилируется и работает: текст в документации тот же, что здесь между метками. */
class PlayerMovesDocExampleTest {
    // doc-example:start
    /** Дома игрока: у каждого своя таблица «название, место». */
    static final class HomesMove implements PlayerMoves.Provider {
        @Override public String modId() { return "mymod"; }
        @Override public Component name() { return Component.translatable("mymod.move.name"); }   // «Дома»
        @Override public int order() { return 40; }

        @Override
        public PlayerMoves.Findings preview(PlayerMoves.Context c) {
            HomeStore store = HomeStore.get(c.server());
            Map<String, BlockPos> old = store.homes.get(c.from()), own = store.homes.get(c.to());
            if (old == null || old.isEmpty()) return PlayerMoves.Findings.nothing();
            PlayerMoves.Findings out = PlayerMoves.Findings.found(Component.translatable("mymod.move.homes", old.size()));
            if (own != null && !own.isEmpty()) out.kept(Component.translatable("mymod.move.homes", own.size()));
            return out;
        }

        @Override
        public PlayerMoves.Report move(PlayerMoves.Context c) {
            HomeStore store = HomeStore.get(c.server());
            // сначала считаем в стороне: исключение здесь ничего не испортит
            Map<String, BlockPos> all = new HashMap<>(store.homes.getOrDefault(c.to(), Map.of()));
            store.homes.get(c.from()).forEach((name, pos) -> {
                String free = name;
                for (int i = 2; all.containsKey(free); i++) free = name + " " + i;
                all.put(free, pos);
            });
            // потом меняем: новому всё, у старого пусто, поэтому повтор ничего не удвоит
            store.homes.put(c.to(), all);
            store.homes.remove(c.from());
            store.setDirty();
            return PlayerMoves.Report.create().line(Component.translatable("mymod.move.homes", all.size()));
        }
    }
    // doc-example:end

    static final class HomeStore extends SavedData {
        static final HomeStore ONE = new HomeStore();
        final Map<UUID, Map<String, BlockPos>> homes = new HashMap<>();

        static HomeStore get(MinecraftServer server) {
            return ONE;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            return tag;
        }
    }

    /** Подсказка с UUID у ника поднимает реестры игры. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void docShowsThisCode() throws Exception {
        String source = Files.readString(DocExample.doc().getParent().getParent().resolve("common/src/test/java/works/repka/ryscore/player/PlayerMovesDocExampleTest.java"), StandardCharsets.UTF_8).replace("\r\n", "\n");
        String start = "    // doc-example:start\n";
        int a = source.indexOf(start) + start.length();
        String code = source.substring(a, source.indexOf("    // doc-example:end", a)).stripTrailing().stripIndent();
        String doc = Files.readString(DocExample.doc(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertTrue(doc.contains("```java\n" + code + "\n```"), "docs/for-mods.md: copy the example from the test");
    }

    @Test
    void exampleMovesOnce(@TempDir Path world) {
        PlayerMoves.reset();
        PlayerMoves.register(new HomesMove());
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        HomeStore.ONE.homes.put(a, new HashMap<>(Map.of("base", new BlockPos(1, 2, 3))));
        HomeStore.ONE.homes.put(b, new HashMap<>(Map.of("base", new BlockPos(4, 5, 6))));
        PlayerMoves.Context c = new PlayerMoves.Context(null, world, null, a, "Old", b, "New", false);
        assertTrue(PlayerMoves.apply(PlayerMoves.plan(c)).clean());
        assertEquals(Map.of("base", new BlockPos(4, 5, 6), "base 2", new BlockPos(1, 2, 3)), HomeStore.ONE.homes.get(b));
        PlayerMoves.Plan again = PlayerMoves.plan(c);
        assertTrue(!again.anything());
        PlayerMoves.apply(again);
        assertEquals(2, HomeStore.ONE.homes.get(b).size());
        PlayerMoves.reset();
    }
}
