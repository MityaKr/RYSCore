package works.repka.ryscore.player;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Файлы самой игры при переносе игрока (1.34): вещи и место, статистика, достижения. Каждый вид переезжает отдельно, если у
 * нового его нет или оператор выбрал замену. Старые файлы уходят в копию, а не остаются на месте: иначе вошедший под старым
 * UUID получил бы те же вещи второй раз.
 */
final class GameFiles implements PlayerMoves.Provider {
    static final List<PlayerMoves.Provider> ALL = List.of(new GameBans(GameBans::ofServer), new GameFiles("playerdata", "Items and position"),
        new GameFiles("stats", "Statistics"), new GameFiles("advancements", "Advancements"));
    private static final String TEMP = ".rys-move-";

    private final String dir, english;

    private GameFiles(String dir, String english) {
        this.dir = dir;
        this.english = english;
    }

    @Override
    public String modId() {
        return "minecraft";
    }

    @Override
    public String id() {
        return "minecraft:" + dir;
    }

    @Override
    public Component name() {
        return PlayerMoveText.tr("game." + dir, english);
    }

    @Override
    public int order() {
        return 0;
    }

    @Override
    public List<String> files(PlayerMoves.Context c) {
        List<String> out = new ArrayList<>();
        try {
            for (UUID id : new UUID[] {c.from(), c.to()}) for (Path f : of(c.worldDir().resolve(dir), id)) out.add(dir + "/" + f.getFileName());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }

    @Override
    public PlayerMoves.Findings preview(PlayerMoves.Context c) throws IOException {
        Path root = c.worldDir().resolve(dir);
        List<Path> old = of(root, c.from()), own = of(root, c.to());
        if (old.isEmpty()) return PlayerMoves.Findings.nothing();
        PlayerMoves.Findings p = PlayerMoves.Findings.found(describe(root, c.from(), old));
        return own.isEmpty() ? p : p.conflict(describe(root, c.to(), own));
    }

    @Override
    public PlayerMoves.Report move(PlayerMoves.Context c) throws IOException {
        transfer(c.worldDir().resolve(dir), c.backupDir().resolve(dir), c.from(), c.to(), c.replace());
        return null;
    }

    /**
     * Файлы игрока в папке: {@code <uuid>.dat}, {@code <uuid>.dat_old} и то, что рядом кладут другие моды
     * ({@code <uuid>.cosarmor}). Отложенные игрой битые копии ({@code <uuid>_corrupted_…}) не наши.
     */
    static List<Path> of(Path dir, UUID id) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        String prefix = id + ".";
        try (var list = Files.list(dir)) {
            return list.filter(f -> f.getFileName().toString().startsWith(prefix) && Files.isRegularFile(f)).sorted().toList();
        }
    }

    private Component describe(Path root, UUID id, List<Path> files) throws IOException {
        long last = 0;
        for (Path f : files) last = Math.max(last, Files.getLastModifiedTime(f).toMillis());
        String when = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(last));
        Path main = root.resolve(id + ".dat");
        if (!dir.equals("playerdata") || !Files.isRegularFile(main)) return PlayerMoveText.tr("game.saved", "saved %s", when);
        CompoundTag tag = NbtIo.readCompressed(main, NbtAccounter.unlimitedHeap());
        return PlayerMoveText.tr("game.items", "stacks: %s, in the ender chest: %s, level %s, saved %s",
            tag.getList("Inventory", Tag.TAG_COMPOUND).size(), tag.getList("EnderItems", Tag.TAG_COMPOUND).size(), tag.getInt("XpLevel"), when);
    }

    /**
     * Старое под новое имя. Порядок: проверить копию, подготовить новые файлы рядом, убрать в копию то, что было у нового,
     * поставить новые, убрать в копию старые. Сбой посередине возвращает обоим прежнее. Обрыв питания между двумя последними
     * шагами оставит вещи у обоих UUID, а не ни у кого: повтор увидит у нового своё и сам ничего не затрёт.
     */
    static void transfer(Path dir, Path backup, UUID from, UUID to, boolean replace) throws IOException {
        List<Path> old = of(dir, from), own = of(dir, to);
        if (old.isEmpty()) return;
        if (!own.isEmpty() && !replace) throw new IOException("the new player already has files in " + dir.getFileName());
        for (List<Path> list : List.of(old, own)) for (Path f : list) {
            Path copy = backup.resolve(f.getFileName().toString());
            if (!Files.isRegularFile(copy) || Files.mismatch(f, copy) != -1) throw new IOException("no exact backup of " + f.getFileName());
        }
        Map<Path, Path> ready = new LinkedHashMap<>();
        List<Path> placed = new ArrayList<>();
        try {
            for (Path f : old) {
                String name = to + f.getFileName().toString().substring(from.toString().length());
                Path temp = dir.resolve(TEMP + name);
                ready.put(temp, dir.resolve(name));
                if (name.endsWith(".dat")) rewrite(f, temp, from, to);
                else if (name.endsWith(".dat_old")) {
                    try {
                        rewrite(f, temp, from, to);
                    } catch (IOException e) {
                        // запасной файл игры битый: он уйдёт в копию, а перенос держится на основном
                        if (!Files.isRegularFile(dir.resolve(from + ".dat"))) throw e;
                        ready.remove(temp);
                        Files.deleteIfExists(temp);
                    }
                } else Files.copy(f, temp, StandardCopyOption.REPLACE_EXISTING);
            }
            for (Path f : own) Files.move(f, backup.resolve(f.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
            for (Map.Entry<Path, Path> e : ready.entrySet()) {
                placed.add(e.getValue());
                Files.move(e.getKey(), e.getValue());
            }
            for (Path f : old) Files.move(f, backup.resolve(f.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            restore(backup, old, own, placed, e);
            throw e;
        } finally {
            for (Path temp : ready.keySet()) Files.deleteIfExists(temp);
        }
    }

    private static void restore(Path backup, List<Path> old, List<Path> own, List<Path> placed, Exception cause) {
        try {
            for (Path f : placed) Files.deleteIfExists(f);
            for (List<Path> list : List.of(old, own)) for (Path f : list) {
                if (!Files.exists(f)) Files.copy(backup.resolve(f.getFileName().toString()), f, StandardCopyOption.COPY_ATTRIBUTES);
            }
        } catch (IOException e) {
            cause.addSuppressed(e);
        }
    }

    /** Файл игрока с новым UUID внутри: игра берёт UUID вошедшего из файла, со старым он вошёл бы прежним игроком. */
    private static void rewrite(Path from, Path to, UUID old, UUID now) throws IOException {
        CompoundTag tag = (CompoundTag) swap(NbtIo.readCompressed(from, NbtAccounter.unlimitedHeap()), old, now);
        tag.put("UUID", new IntArrayTag(UUIDUtil.uuidToIntArray(now)));
        NbtIo.writeCompressed(tag, to);
    }

    /** Меняет старый UUID на новый везде, где он стоит целиком: и у самого игрока, и в вещах, привязанных к хозяину. */
    static Tag swap(@Nullable Tag tag, UUID old, UUID now) {
        if (tag instanceof CompoundTag c) {
            for (String key : List.copyOf(c.getAllKeys())) c.put(key, swap(c.get(key), old, now));
            return c;
        }
        if (tag instanceof ListTag l) {
            // тип элементов тот же, поэтому список принимает замену
            for (int i = 0; i < l.size(); i++) l.set(i, swap(l.get(i), old, now));
            return l;
        }
        if (tag instanceof IntArrayTag a && a.size() == 4 && UUIDUtil.uuidFromIntArray(a.getAsIntArray()).equals(old)) return new IntArrayTag(UUIDUtil.uuidToIntArray(now));
        if (tag instanceof StringTag s && s.getAsString().equalsIgnoreCase(old.toString())) return StringTag.valueOf(now.toString());
        return tag;
    }
}
