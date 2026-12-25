package works.repka.ryscore.player;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import works.repka.ryscore.DocExample;
import works.repka.ryscore.testkit.PlayerMovesKit;

/** План, конфликты, копия, повтор и файлы игры при переносе игрока. Без игры. */
class PlayerMovesTest {
    static final UUID A = UUID.fromString("11111111-2222-3333-4444-555555555555"), B = UUID.fromString("aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee");
    @TempDir Path world;
    final List<String> ran = new ArrayList<>();

    /** Подсказка с UUID у ника поднимает реестры игры. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach void clean() { PlayerMoves.reset(); }
    @AfterEach void after() { PlayerMoves.reset(); }

    PlayerMoves.Context ctx(boolean replace) {
        return new PlayerMoves.Context(null, world, null, A, "Old", B, "New", replace);
    }

    /** Мод с одной строкой на игрока; {@code fail} роняет перенос. */
    final class Mod implements PlayerMoves.Provider {
        final String id;
        final int order;
        final Map<UUID, String> data = new HashMap<>();
        boolean fail, failPreview, failFlush;

        Mod(String id, int order) {
            this.id = id;
            this.order = order;
            PlayerMoves.register(this);
        }

        @Override public String modId() { return id; }
        @Override public int order() { return order; }
        @Override public void flush(PlayerMoves.Context c) { if (failFlush) throw new IllegalStateException("flush"); }

        @Override public PlayerMoves.Findings preview(PlayerMoves.Context c) {
            if (failPreview) throw new IllegalStateException("preview");
            if (!data.containsKey(c.from())) return PlayerMoves.Findings.nothing();
            PlayerMoves.Findings f = PlayerMoves.Findings.found(Component.literal(data.get(c.from())));
            return data.containsKey(c.to()) ? f.conflict(Component.literal(data.get(c.to()))) : f;
        }

        @Override public PlayerMoves.Report move(PlayerMoves.Context c) {
            assertNotNull(c.backupDir());
            if (fail) throw new IllegalStateException("broken " + id);
            ran.add(id);
            data.put(c.to(), data.remove(c.from()));
            return null;
        }
    }

    private void player(UUID id, int stacks) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("UUID", id);
        ListTag items = new ListTag();
        for (int i = 0; i < stacks; i++) {
            CompoundTag item = new CompoundTag();
            item.putInt("Slot", i);
            item.putUUID("owner", id);
            item.putString("ownerText", id.toString());
            items.add(item);
        }
        tag.put("Inventory", items);
        ListTag friends = new ListTag();
        friends.add(NbtUtils.createUUID(id));
        friends.add(NbtUtils.createUUID(new UUID(7, 7)));
        tag.put("ids", friends);
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf(id.toString()));
        tag.put("strings", strings);
        Path dir = Files.createDirectories(world.resolve("playerdata"));
        NbtIo.writeCompressed(tag, dir.resolve(id + ".dat"));
        NbtIo.writeCompressed(tag, dir.resolve(id + ".dat_old"));
        Files.writeString(Files.createDirectories(world.resolve("stats")).resolve(id + ".json"), "{\"stats\":" + stacks + "}");
    }

    private CompoundTag read(UUID id) throws IOException {
        return NbtIo.readCompressed(world.resolve("playerdata/" + id + ".dat"), NbtAccounter.unlimitedHeap());
    }

    private static Map<String, PlayerMoves.Status> statuses(PlayerMoves.Result r) {
        Map<String, PlayerMoves.Status> out = new HashMap<>();
        r.outcomes().forEach(o -> out.put(o.entry().provider().id(), o.status()));
        return out;
    }

    @Test
    void previewChangesNothing() throws Exception {
        player(A, 3);
        Mod teams = new Mod("teams", 10);
        teams.data.put(A, "VENIK");
        PlayerMoves.Plan p = PlayerMoves.plan(ctx(false));
        assertTrue(p.anything());
        PlayerMoveText.plan(p).forEach(Component::getString);
        assertEquals(Map.of(A, "VENIK"), teams.data);
        assertFalse(Files.exists(world.resolve("rys")));
        assertTrue(Files.exists(world.resolve("playerdata/" + A + ".dat")));
    }

    @Test
    void orderFailureAndRepeat() {
        Mod map = new Mod("map", 40), claims = new Mod("claims", 30), teams = new Mod("teams", 10);
        for (Mod m : List.of(map, claims, teams)) m.data.put(A, m.id);
        claims.fail = true;
        PlayerMoves.Result r = PlayerMoves.apply(PlayerMoves.plan(ctx(false)));
        assertEquals(List.of("teams", "map"), ran);
        assertEquals(PlayerMoves.Status.FAILED, statuses(r).get("claims"));
        assertFalse(r.clean());
        assertTrue(PlayerMoveText.result(r).stream().anyMatch(l -> l.getString().contains("broken claims")));

        claims.fail = false;
        r = PlayerMoves.apply(PlayerMoves.plan(ctx(false)));
        assertTrue(r.clean());
        assertEquals(List.of("teams", "map", "claims"), ran);
        assertEquals("teams", teams.data.get(B));
        assertFalse(PlayerMoves.plan(ctx(false)).anything());
    }

    @Test
    void conflictNeedsReplace() {
        Mod teams = new Mod("teams", 10);
        teams.data.put(A, "VENIK");
        teams.data.put(B, "ALPHA");
        PlayerMoves.Plan p = PlayerMoves.plan(ctx(false));
        assertTrue(p.conflicts());
        assertFalse(p.anything());
        assertEquals(PlayerMoves.Status.SKIPPED, statuses(PlayerMoves.apply(p)).get("teams"));
        assertEquals("ALPHA", teams.data.get(B));
        assertTrue(PlayerMoves.apply(PlayerMoves.plan(ctx(true))).clean());
        assertEquals(Map.of(B, "VENIK"), teams.data);
    }

    @Test
    void brokenPreviewOrFlushDoesNotMove() {
        Mod a = new Mod("a", 10), b = new Mod("b", 20), c = new Mod("c", 30);
        for (Mod m : List.of(a, b, c)) m.data.put(A, m.id);
        a.failPreview = true;
        b.failFlush = true;
        Map<String, PlayerMoves.Status> s = statuses(PlayerMoves.apply(PlayerMoves.plan(ctx(false))));
        assertEquals(PlayerMoves.Status.FAILED, s.get("a"));
        assertEquals(PlayerMoves.Status.FAILED, s.get("b"));
        assertEquals(PlayerMoves.Status.MOVED, s.get("c"));
        assertEquals(List.of("c"), ran);
    }

    @Test
    void listenersHearOnceAndCannotBreakTheMove() {
        Mod teams = new Mod("teams", 10), claims = new Mod("claims", 20), map = new Mod("map", 30);
        new Mod("empty", 40);
        for (Mod m : List.of(teams, claims, map)) m.data.put(A, m.id);
        claims.fail = true;
        map.data.put(B, "own");
        List<PlayerMoves.Done> heard = new ArrayList<>();
        PlayerMoves.Listener l = heard::add;
        PlayerMoves.listen(d -> { throw new IllegalStateException("listener"); });
        PlayerMoves.listen(l);
        PlayerMoves.listen(l);
        UUID op = new UUID(1, 1);
        PlayerMoves.Plan plan = PlayerMoves.plan(ctx(false));
        assertNull(plan.context().operator());
        assertEquals("", plan.context().operatorName());
        PlayerMoves.Result r = PlayerMoves.apply(plan, op, "Dev");
        assertEquals("teams", teams.data.get(B));
        assertTrue(Files.exists(world.resolve("rys/player-move.txt")), "the move went on after the broken listener");
        assertEquals(1, heard.size());
        PlayerMoves.Done d = heard.getFirst();
        assertEquals(A, d.context().from());
        assertEquals(B, d.context().to());
        assertEquals(op, d.context().operator());
        assertEquals("Dev", d.context().operatorName());
        assertEquals(r.backup(), d.context().backupDir());
        assertEquals(List.of("teams"), d.moved().stream().map(PlayerMoves.Part::modId).toList());
        assertEquals(List.of("map"), d.skipped().stream().map(PlayerMoves.Part::id).toList());
        assertEquals(List.of("claims"), d.failed().stream().map(PlayerMoves.Part::id).toList());
        assertEquals("broken claims", d.failed().getFirst().lines().getFirst().getString());
        assertTrue(d.partial().isEmpty());
    }

    @Test
    void providerSeesWhoConfirmed() {
        List<String> seen = new ArrayList<>();
        PlayerMoves.register(new PlayerMoves.Provider() {
            @Override public String modId() { return "m"; }
            @Override public PlayerMoves.Findings preview(PlayerMoves.Context c) { return PlayerMoves.Findings.found(Component.literal("x")); }
            @Override public PlayerMoves.Report move(PlayerMoves.Context c) {
                seen.add(c.operator() + " " + c.operatorName());
                return null;
            }
        });
        PlayerMovesKit.run(PlayerMovesKit.context(world, A, "Old", B, "New", false), null, "Server");
        assertEquals(List.of("null Server"), seen);
    }

    @Test
    void failedSaveMovesNothing() {
        Mod teams = new Mod("teams", 10);
        teams.data.put(A, "VENIK");
        PlayerMoves.loader(Map::of, s -> { throw new IllegalStateException("disk"); });
        PlayerMoves.listen(d -> fail("nothing was moved"));
        PlayerMoves.Result r = PlayerMoves.apply(PlayerMoves.plan(ctx(false)));
        assertEquals("disk", r.error());
        assertFalse(r.clean());
        assertTrue(ran.isEmpty());
    }

    @Test
    void silentModsAreNamed() {
        PlayerMoves.loader(() -> Map.of("rysmap", "RYSMap", "rysteams", "RYSTeams", "rysindex", "RYSIndex"), s -> {});
        new Mod("rysteams", 10);
        PlayerMoves.nothingToMove("rysindex");
        PlayerMoves.Plan p = PlayerMoves.plan(ctx(false));
        assertEquals(List.of("RYSMap"), p.silent());
        assertTrue(PlayerMoveText.plan(p).stream().anyMatch(l -> l.getString().contains("RYSMap")));
    }

    @Test
    void changedPlanIsNoticed() {
        Mod teams = new Mod("teams", 10);
        teams.data.put(A, "VENIK");
        PlayerMoves.Plan shown = PlayerMoves.plan(ctx(false));
        assertTrue(PlayerMoves.plan(ctx(false)).sameAs(shown));
        teams.data.put(B, "ALPHA");
        assertFalse(PlayerMoves.plan(ctx(false)).sameAs(shown));
        assertFalse(PlayerMoves.plan(ctx(true)).sameAs(shown));
    }

    @Test
    void backupHoldsUntouchedData() throws Exception {
        Files.writeString(Files.createDirectories(world.resolve("data")).resolve("rysteams.dat"), "old");
        Files.writeString(world.resolve("data/raids.dat"), "game");
        Mod teams = new Mod("teams", 10);
        teams.data.put(A, "VENIK");
        PlayerMoves.Result r = PlayerMoves.apply(PlayerMoves.plan(ctx(false)));
        assertEquals("old", Files.readString(r.backup().resolve("data/rysteams.dat")));
        assertFalse(Files.exists(r.backup().resolve("data/raids.dat")));
        String report = Files.readString(world.resolve("rys/player-move.txt"));
        assertTrue(report.contains(A.toString()));
        assertTrue(report.contains("Undo: /rys player move " + B + " " + A), report);
        assertTrue(report.contains("delete the files " + B + ".* in"), report);
        assertNotEquals(r.backup(), PlayerMoves.apply(PlayerMoves.plan(ctx(false))).backup());
    }

    @Test
    void pathOutsideWorldIsRefused() {
        PlayerMoves.register(new PlayerMoves.Provider() {
            @Override public String modId() { return "bad"; }
            @Override public List<String> files(PlayerMoves.Context c) { return List.of("../secret"); }
            @Override public PlayerMoves.Findings preview(PlayerMoves.Context c) { return PlayerMoves.Findings.found(Component.literal("x")); }
            @Override public PlayerMoves.Report move(PlayerMoves.Context c) { return fail("moved without a backup"); }
        });
        assertEquals(PlayerMoves.Status.FAILED, statuses(PlayerMoves.apply(PlayerMoves.plan(ctx(false)))).get("bad"));
    }

    @Test
    void itemsMoveOnceAndCarryNewUuid() throws Exception {
        player(A, 3);
        PlayerMoves.Result r = PlayerMoves.apply(PlayerMoves.plan(ctx(false)));
        assertTrue(r.clean());
        CompoundTag now = read(B);
        assertEquals(B, now.getUUID("UUID"));
        assertEquals(3, now.getList("Inventory", 10).size());
        assertEquals(B, now.getList("Inventory", 10).getCompound(0).getUUID("owner"));
        assertEquals(B.toString(), now.getList("Inventory", 10).getCompound(0).getString("ownerText"));
        assertEquals(B, NbtUtils.loadUUID(now.getList("ids", 11).get(0)));
        assertEquals(new UUID(7, 7), NbtUtils.loadUUID(now.getList("ids", 11).get(1)));
        assertEquals(B.toString(), now.getList("strings", 8).getString(0));
        assertTrue(GameFiles.of(world.resolve("playerdata"), A).isEmpty());
        assertTrue(Files.exists(r.backup().resolve("playerdata/" + A + ".dat")));
        assertTrue(Files.exists(world.resolve("stats/" + B + ".json")));
        assertFalse(PlayerMoves.plan(ctx(false)).anything());
        try (var l = Files.list(world.resolve("playerdata"))) {
            assertEquals(2, l.count());
        }
    }

    @Test
    void ownItemsStayUntilReplace() throws Exception {
        player(A, 3);
        player(B, 1);
        PlayerMoves.Result r = PlayerMoves.apply(PlayerMoves.plan(ctx(false)));
        assertEquals(PlayerMoves.Status.SKIPPED, statuses(r).get("minecraft:playerdata"));
        assertEquals(1, read(B).getList("Inventory", 10).size());
        assertEquals(3, read(A).getList("Inventory", 10).size());
        r = PlayerMoves.apply(PlayerMoves.plan(ctx(true)));
        assertTrue(r.clean());
        assertEquals(3, read(B).getList("Inventory", 10).size());
        assertEquals(1, NbtIo.readCompressed(r.backup().resolve("playerdata/" + B + ".dat"), NbtAccounter.unlimitedHeap()).getList("Inventory", 10).size());
        assertFalse(Files.exists(world.resolve("playerdata/" + A + ".dat")));
    }

    @Test
    void noBackupNoTransferAndBrokenSpareIsSkipped() throws Exception {
        player(A, 3);
        Path dir = world.resolve("playerdata"), backup = Files.createDirectories(world.resolve("b"));
        assertThrows(IOException.class, () -> GameFiles.transfer(dir, backup, A, B, false));
        assertEquals(3, read(A).getList("Inventory", 10).size());
        assertTrue(GameFiles.of(dir, B).isEmpty());

        Files.write(dir.resolve(A + ".dat_old"), new byte[0]);
        assertTrue(PlayerMoves.apply(PlayerMoves.plan(ctx(false))).clean());
        assertEquals(List.of(dir.resolve(B + ".dat")), GameFiles.of(dir, B));
        assertTrue(GameFiles.of(dir, A).isEmpty());
    }

    @Test
    void failedTransferPutsEverythingBack() throws Exception {
        player(A, 3);
        player(B, 1);
        // основной файл старого битый: перенос падает до первой перестановки
        Path dir = world.resolve("playerdata"), backup = Files.createDirectories(world.resolve("b"));
        Files.write(dir.resolve(A + ".dat"), new byte[] {1, 2, 3});
        for (UUID id : List.of(A, B)) for (Path f : GameFiles.of(dir, id)) Files.copy(f, backup.resolve(f.getFileName().toString()));
        assertThrows(IOException.class, () -> GameFiles.transfer(dir, backup, A, B, true));
        assertEquals(1, read(B).getList("Inventory", 10).size());
        assertEquals(2, GameFiles.of(dir, A).size());
        try (var l = Files.list(dir)) {
            assertEquals(4, l.count());
        }
    }

    @Test
    void confirmationIsOnceAndInTime() {
        long[] now = {0};
        PlayerMoveCommand.Pending p = new PlayerMoveCommand.Pending(() -> now[0]);
        PlayerMoves.Plan plan = PlayerMoves.plan(ctx(false));
        p.put("Server", plan);
        assertNull(p.take("Kifa"));
        assertSame(plan, p.take("Server"));
        assertNull(p.take("Server"));
        p.put("Server", plan);
        now[0] = PlayerMoveCommand.CONFIRM_MS + 1;
        assertNull(p.take("Server"));
    }

    @Test
    void namesAndUuids() throws Exception {
        UUID off = PlayerNames.offlineId("Kifa");
        PlayerNames online = new PlayerNames(Map.of(A, "Kifa", B, "Venik"), Set.of(A, off), false);
        assertEquals(List.of(A, off), online.find("kifa", false).stream().map(PlayerNames.Who::id).toList());
        assertEquals("Kifa", online.find(A.toString().replace("-", ""), false).getFirst().name());
        assertTrue(online.find("Nobody", true).isEmpty());
        // сервер без лицензии: новый ник ещё не заходил, UUID известен заранее; написание берём известное
        PlayerNames offline = new PlayerNames(Map.of(A, "Kifa"), Set.of(A), true);
        assertEquals(List.of(PlayerNames.offlineId("Nobody")), offline.find("Nobody", true).stream().map(PlayerNames.Who::id).toList());
        assertTrue(offline.find("Nobody", false).isEmpty());
        assertEquals(List.of(A, off), offline.find("kifa", true).stream().map(PlayerNames.Who::id).toList());
        assertNull(PlayerNames.uuid("Kifa"));

        Path cache = world.resolve("usercache.json");
        Files.writeString(cache, "[{\"name\":\"Kifa\",\"uuid\":\"" + A + "\",\"expiresOn\":\"x\"},{\"name\":\"bad\"}]");
        assertEquals(Map.of(A, "Kifa"), PlayerNames.userCache(cache));
        Files.writeString(cache, "[{");
        assertEquals(Map.of(), PlayerNames.userCache(cache));
    }

    /** Каждый ключ есть в обеих локалях, английский тот же, что в коде, мест для чисел поровну. */
    @Test
    void wordsMatchBothLanguages() throws Exception {
        Path common = DocExample.doc().getParent().getParent().resolve("common/src/main");
        JsonObject en = JsonParser.parseString(Files.readString(common.resolve("resources/assets/ryscore/lang/en_us.json"))).getAsJsonObject();
        JsonObject ru = JsonParser.parseString(Files.readString(common.resolve("resources/assets/ryscore/lang/ru_ru.json"))).getAsJsonObject();
        Set<String> used = new HashSet<>(Set.of("ryscore.player.game.playerdata", "ryscore.player.game.stats", "ryscore.player.game.advancements"));
        Pattern call = Pattern.compile("\\btr\\(\"([a-z_.]+)\",\\s*\"([^\"]*)\"");
        try (var files = Files.list(common.resolve("java/works/repka/ryscore/player"))) {
            for (Path f : files.toList()) {
                Matcher m = call.matcher(Files.readString(f));
                while (m.find()) {
                    String key = "ryscore.player." + m.group(1);
                    used.add(key);
                    assertTrue(en.has(key), key);
                    assertEquals(en.get(key).getAsString(), m.group(2), key);
                }
            }
        }
        for (String key : used) {
            assertTrue(ru.has(key), key);
            assertEquals(en.get(key).getAsString().split("%s", -1).length, ru.get(key).getAsString().split("%s", -1).length, key);
        }
        for (String key : en.keySet()) if (key.startsWith("ryscore.player.")) assertTrue(used.contains(key), "unused " + key);
    }
}
