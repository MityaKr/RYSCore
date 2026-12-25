package works.repka.ryscore.player;

import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.UserBanList;
import net.minecraft.server.players.UserBanListEntry;
import org.jetbrains.annotations.Nullable;

/**
 * Бан из списка игры при переносе (1.34.2): новому UUID та же запись (срок, день, причина, кто дал), у старого она остаётся.
 * Идёт раньше всех частей; не вышло, значит {@link PlayerMoves} не трогает и остальное: иначе перенос снял бы бан.
 */
final class GameBans implements PlayerMoves.Provider {
    static final String ID = "minecraft:bans";

    private final Function<PlayerMoves.Context, UserBanList> list;

    /** @param list список банов игры, {@code null} без сервера */
    GameBans(Function<PlayerMoves.Context, UserBanList> list) {
        this.list = list;
    }

    static @Nullable UserBanList ofServer(PlayerMoves.Context c) {
        return c.server() == null ? null : c.server().getPlayerList().getBans();
    }

    @Override
    public String modId() {
        return "minecraft";
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Component name() {
        return PlayerMoveText.tr("ban", "Ban");
    }

    @Override
    public int order() {
        return Integer.MIN_VALUE;
    }

    @Override
    public PlayerMoves.Findings preview(PlayerMoves.Context c) {
        UserBanListEntry ban = carried(list.apply(c), c.from(), c.to());
        return ban == null ? PlayerMoves.Findings.nothing() : PlayerMoves.Findings.found(describe(ban));
    }

    @Override
    public PlayerMoves.Report move(PlayerMoves.Context c) throws IOException {
        UserBanList bans = list.apply(c);
        UserBanListEntry old = carried(bans, c.from(), c.to());
        if (old == null) return null;
        // список лежит рядом с миром, а не в нём: общая копия его не берёт
        Path file = bans.getFile().toPath();
        if (Files.isRegularFile(file)) {
            Path copy = c.backupDir().resolve("server").resolve(file.getFileName().toString());
            Files.createDirectories(copy.getParent());
            Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
        }
        bans.add(new UserBanListEntry(new GameProfile(c.to(), c.toName()), old.getCreated(), old.getSource(), old.getExpires(), old.getReason()));
        // add() сбой записи только пишет в лог, а после перезапуска бана бы не стало
        bans.save();
        return null;
    }

    static @Nullable UserBanListEntry entry(UserBanList bans, UUID id) {
        return bans.get(new GameProfile(id, ""));
    }

    /** Бан старого, если он строже того, что есть у нового. Просроченный игра не отдаёт. */
    private static @Nullable UserBanListEntry carried(@Nullable UserBanList bans, UUID from, UUID to) {
        if (bans == null) return null;
        UserBanListEntry old = entry(bans, from), own = entry(bans, to);
        if (old == null || own == null) return old;
        if (own.getExpires() == null) return null;
        return old.getExpires() == null || old.getExpires().after(own.getExpires()) ? old : null;
    }

    private static Component describe(UserBanListEntry ban) {
        String until = ban.getExpires() == null ? null
            : DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()).format(ban.getExpires().toInstant());
        return until == null ? PlayerMoveText.tr("ban.forever", "permanent, reason: %s, the old UUID stays banned too", ban.getReason())
            : PlayerMoveText.tr("ban.until", "until %s, reason: %s, the old UUID stays banned too", until, ban.getReason());
    }
}
