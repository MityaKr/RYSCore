package works.repka.ryscore.player;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.RYSCore;

/**
 * Кого назвал оператор (1.34): ник или UUID, только из файлов на диске. {@code GameProfileCache.get(ник)} не годится: за
 * незнакомым ником он идёт в сеть и держит сервер.
 */
final class PlayerNames {
    private static final Pattern PLAIN = Pattern.compile("[0-9a-fA-F]{32}");

    /** Кто нашёлся: {@code name} пустой, если ник неизвестен; {@code seen} есть ли его файл в мире. */
    record Who(UUID id, String name, boolean seen) {
        /** Ник, а без него начало UUID. */
        String label() {
            return name.isEmpty() ? id.toString().substring(0, 8) : name;
        }
    }

    private final Map<UUID, String> names;
    private final Set<UUID> world;
    private final boolean offline;

    /**
     * @param names   известные ники
     * @param world   у кого есть файл в мире
     * @param offline сервер без лицензии: UUID нового ника известен заранее
     */
    PlayerNames(Map<UUID, String> names, Set<UUID> world, boolean offline) {
        this.names = names;
        this.world = world;
        this.offline = offline;
    }

    /** Все, кого можно так назвать. У одного ника бывает два UUID: с лицензией и без. */
    List<Who> find(String arg, boolean target) {
        UUID id = uuid(arg);
        if (id != null) return List.of(who(id, ""));
        Set<UUID> out = new LinkedHashSet<>();
        Set<String> spelled = new LinkedHashSet<>();
        names.forEach((u, n) -> {
            if (!n.equalsIgnoreCase(arg)) return;
            out.add(u);
            spelled.add(n);
        });
        // UUID без лицензии считается из ника: старый файл находится, даже если ник из памяти сервера уже выпал
        if (world.contains(offlineId(arg))) out.add(offlineId(arg));
        if (spelled.isEmpty()) spelled.add(arg);
        // на сервере без лицензии новый войдёт именно под таким UUID, даже если ещё не заходил
        for (String n : spelled) if (target && offline || world.contains(offlineId(n))) out.add(offlineId(n));
        return out.stream().map(u -> who(u, arg)).toList();
    }

    private Who who(UUID id, String fallback) {
        return new Who(id, names.getOrDefault(id, fallback), world.contains(id));
    }

    static UUID offlineId(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    /** UUID с дефисами или без них; иначе {@code null}. */
    static @Nullable UUID uuid(String s) {
        String t = PLAIN.matcher(s).matches() ? s.substring(0, 8) + "-" + s.substring(8, 12) + "-" + s.substring(12, 16) + "-" + s.substring(16, 20) + "-" + s.substring(20) : s;
        if (t.length() != 36) return null;
        try {
            return UUID.fromString(t);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** {@code usercache.json} игры: UUID и ник. Битый или пустой файл: никого. */
    static Map<UUID, String> userCache(Path file) {
        Map<UUID, String> out = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) return out;
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            for (JsonElement e : root.isJsonArray() ? root.getAsJsonArray() : new JsonArray()) {
                if (!e.isJsonObject()) continue;
                JsonObject o = e.getAsJsonObject();
                if (!o.has("uuid") || !o.has("name")) continue;
                UUID id = uuid(o.get("uuid").getAsString());
                if (id != null) out.putIfAbsent(id, o.get("name").getAsString());
            }
        } catch (IOException | RuntimeException e) {
            RYSCore.LOG.warn("{} {} not read", PlayerMoves.TAG, file, e);
        }
        return out;
    }

    /** У кого есть файл в {@code playerdata}. */
    static Set<UUID> worldPlayers(Path playerdata) {
        Set<UUID> out = new HashSet<>();
        if (!Files.isDirectory(playerdata)) return out;
        List<String> files = new ArrayList<>();
        try (var list = Files.list(playerdata)) {
            list.forEach(f -> files.add(f.getFileName().toString()));
        } catch (IOException e) {
            RYSCore.LOG.warn("{} {} not read", PlayerMoves.TAG, playerdata, e);
        }
        for (String n : files) {
            UUID id = n.endsWith(".dat") ? uuid(n.substring(0, n.length() - 4)) : null;
            if (id != null) out.add(id);
        }
        return out;
    }
}
