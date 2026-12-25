package works.repka.ryscore.player;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.players.UserBanList;
import net.minecraft.server.players.UserBanListEntry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Бан игры при переносе (1.34.2): срок и причина те же, у старого остаётся, без него не переезжает ничего. */
class GameBansTest {
    static final UUID A = new UUID(1, 1), B = new UUID(2, 2);
    @TempDir Path world, server;
    // список игры хранит время до секунды
    final Date day = new Date((System.currentTimeMillis() + 86_400_000L) / 1000 * 1000), week = new Date(day.getTime() + 6 * 86_400_000L);
    final List<String> ran = new ArrayList<>();
    UserBanList bans;
    boolean modFails;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void open() {
        PlayerMoves.reset();
        bans = new UserBanList(server.resolve("banned-players.json").toFile());
        PlayerMoves.register(new GameBans(c -> bans));
        // мод наказаний с самым ранним порядком и сбоем: бан от него не зависит
        PlayerMoves.register(new PlayerMoves.Provider() {
            @Override public String modId() { return "helm"; }
            @Override public int order() { return -1000; }
            @Override public PlayerMoves.Findings preview(PlayerMoves.Context c) { return PlayerMoves.Findings.found(Component.literal("x")); }
            @Override public PlayerMoves.Report move(PlayerMoves.Context c) {
                if (modFails) throw new IllegalStateException("broken");
                ran.add("helm");
                return null;
            }
        });
    }

    @AfterEach void close() { PlayerMoves.reset(); }

    private void ban(UUID id, Date until) {
        bans.add(new UserBanListEntry(new GameProfile(id, "Old"), new Date(1_000_000), "Dev", until, "griefing"));
    }

    private PlayerMoves.Plan plan() {
        return PlayerMoves.plan(new PlayerMoves.Context(null, world, null, A, "Old", B, "New", false));
    }

    private static PlayerMoves.Entry banOf(PlayerMoves.Plan p) {
        return p.entries().stream().filter(e -> e.provider() instanceof GameBans).findFirst().orElseThrow();
    }

    @Test
    void banIsShownAndCarriedOnce() throws Exception {
        ban(A, week);
        PlayerMoves.Plan p = plan();
        assertTrue(PlayerMoveText.plan(p).stream().anyMatch(l -> l.getString().contains("Ban (until ") && l.getString().contains("griefing")));
        assertNull(GameBans.entry(bans, B), "показ ничего не меняет");
        PlayerMoves.Result r = PlayerMoves.apply(p);
        assertTrue(r.clean());
        bans.load();
        UserBanListEntry now = GameBans.entry(bans, B);
        assertEquals(week, now.getExpires());
        assertEquals("griefing", now.getReason());
        assertEquals("Dev", now.getSource());
        assertEquals(new Date(1_000_000), now.getCreated());
        assertEquals(week, GameBans.entry(bans, A).getExpires(), "под старым UUID бан остаётся");
        assertFalse(Files.readString(r.backup().resolve("server/banned-players.json")).contains(B.toString()), "копия снята до переноса");
        assertEquals(PlayerMoves.State.NOTHING, banOf(plan()).state(), "повтор ничего не меняет");
    }

    @Test
    void stricterWins() {
        ban(A, null);
        ban(B, day);
        PlayerMoves.apply(plan());
        assertNull(GameBans.entry(bans, B).getExpires(), "навсегда строже дня");
        ban(A, day);
        assertEquals(PlayerMoves.State.NOTHING, banOf(plan()).state());
        assertNull(GameBans.entry(bans, B).getExpires());
    }

    @Test
    void expiredIsNotCarried() {
        ban(A, new Date(System.currentTimeMillis() - 60_000));
        assertEquals(PlayerMoves.State.NOTHING, banOf(plan()).state());
    }

    @Test
    void brokenModDoesNotLiftTheBan() {
        ban(A, null);
        modFails = true;
        assertFalse(PlayerMoves.apply(plan()).clean());
        assertNotNull(GameBans.entry(bans, B));
    }

    @Test
    void nothingMovesWithoutTheBan() throws Exception {
        ban(A, null);
        PlayerMoves.Plan p = plan();
        // список банов записать некуда: файл стал папкой
        Files.move(server.resolve("banned-players.json"), server.resolve("was.json"));
        Files.createDirectories(server.resolve("banned-players.json"));
        PlayerMoves.Result r = PlayerMoves.apply(p);
        assertTrue(ran.isEmpty(), "остальное не тронуто");
        assertEquals(2, r.outcomes().stream().filter(o -> o.status() == PlayerMoves.Status.FAILED).count());
        assertFalse(r.clean());
    }

    @Test
    void reportSaysStartedBeforeAnyChange() throws Exception {
        Path report = world.resolve("rys/player-move.txt");
        String[] seen = {null};
        PlayerMoves.register(new PlayerMoves.Provider() {
            @Override public String modId() { return "reader"; }
            @Override public PlayerMoves.Findings preview(PlayerMoves.Context c) { return PlayerMoves.Findings.found(Component.literal("x")); }
            @Override public PlayerMoves.Report move(PlayerMoves.Context c) throws Exception {
                seen[0] = Files.readString(report);
                return null;
            }
        });
        PlayerMoves.Result r = PlayerMoves.apply(plan(), null, "Server");
        assertTrue(seen[0].contains(A + " -> " + B + ", by Server, started, backup: rys/backup/" + r.backup().getFileName()));
        assertFalse(seen[0].contains("finished"));
        String all = Files.readString(report);
        assertTrue(all.startsWith(seen[0]) && all.indexOf("finished") > all.indexOf("started"));
    }

    @Test
    void ownerOfSinglePlayerWorld() {
        GameProfile owner = new GameProfile(B, "Dev");
        assertTrue(PlayerMoveCommand.hosts(owner, B, null), "новый UUID из профиля");
        assertTrue(PlayerMoveCommand.hosts(owner, A, new GameProfile(A, "dev")), "в мире он под прежним");
        assertFalse(PlayerMoveCommand.hosts(owner, A, new GameProfile(A, "Guest")));
        assertFalse(PlayerMoveCommand.hosts(null, B, new GameProfile(B, "Dev")), "выделенный сервер");
    }
}
