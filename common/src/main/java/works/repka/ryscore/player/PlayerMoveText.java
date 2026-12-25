package works.repka.ryscore.player;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import works.repka.ryscore.player.PlayerMoves.Entry;
import works.repka.ryscore.player.PlayerMoves.Outcome;
import works.repka.ryscore.player.PlayerMoves.Plan;
import works.repka.ryscore.player.PlayerMoves.Result;
import works.repka.ryscore.player.PlayerMoves.State;
import works.repka.ryscore.player.PlayerMoves.Status;

/** Слова команды переноса (1.34): ключи {@code ryscore.player.*} с английским запасом, как у {@code /rys migrate}. */
final class PlayerMoveText {
    private PlayerMoveText() {}

    static MutableComponent tr(String key, String english, Object... args) {
        Object[] a = args.clone();
        for (int i = 0; i < a.length; i++) if (!(a[i] instanceof Component)) a[i] = String.valueOf(a[i]);
        return Component.translatableWithFallback("ryscore.player." + key, english, a);
    }

    static Component join(List<? extends Component> parts) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(parts.get(i));
        }
        return out;
    }

    private static Component names(List<Entry> entries) {
        return join(entries.stream().map(Entry::name).toList());
    }

    /** Показ: что переедет, чего нет, что мешает и кто не умеет. */
    static List<Component> plan(Plan p) {
        boolean replace = p.context().replace();
        List<Component> out = new ArrayList<>();
        out.add(tr("title", "Moving player %s to %s", who(p.context().fromName(), p.context().from()), who(p.context().toName(), p.context().to())).withStyle(ChatFormatting.GOLD));
        List<Entry> empty = new ArrayList<>();
        for (Entry e : p.entries()) {
            PlayerMoves.Findings v = e.preview();
            switch (e.state()) {
                case NOTHING -> empty.add(e);
                case READY -> {
                    out.add(tr("plan.ready", "Will move: %s (%s)", e.name(), join(v.found())));
                    if (!v.keptLines().isEmpty()) out.add(tr("plan.kept", "  The new player keeps: %s", join(v.keptLines())).withStyle(ChatFormatting.GRAY));
                }
                case CONFLICT -> out.add(replace
                    ? tr("plan.replace", "Will move with replacement: %s (%s). The new player has this, it goes to the backup: %s", e.name(), join(v.found()), join(v.conflicts())).withStyle(ChatFormatting.YELLOW)
                    : tr("plan.conflict", "Will not move: %s. The new player already has: %s. The old one has: %s", e.name(), join(v.conflicts()), join(v.found())).withStyle(ChatFormatting.YELLOW));
                case REFUSED -> out.add(tr("plan.refused", "Will not move: %s, %s", e.name(), v.refusal()).withStyle(ChatFormatting.YELLOW));
                case FAILED -> out.add(tr("plan.failed", "Will not move: %s, error: %s", e.name(), e.error()).withStyle(ChatFormatting.RED));
            }
        }
        if (!empty.isEmpty()) out.add(tr("plan.nothing", "The old player has nothing here: %s", names(empty)).withStyle(ChatFormatting.GRAY));
        silent(p, out);
        return out;
    }

    private static void silent(Plan p, List<Component> out) {
        if (!p.silent().isEmpty()) {
            out.add(tr("silent", "These mods do not support moving: %s. Their data stays with the old UUID", String.join(", ", p.silent())).withStyle(ChatFormatting.YELLOW));
        }
    }

    static List<Component> result(Result r) {
        List<Component> out = new ArrayList<>();
        PlayerMoves.Context c = r.plan().context();
        if (!r.error().isEmpty()) {
            out.add(tr("backup_failed", "The backup failed, nothing was moved: %s", r.error()).withStyle(ChatFormatting.RED));
            return out;
        }
        out.add(tr("done", "Player moved: %s to %s", who(c.fromName(), c.from()), who(c.toName(), c.to())).withStyle(ChatFormatting.GOLD));
        for (Outcome o : r.outcomes()) {
            Component name = o.entry().name();
            switch (o.status()) {
                case MOVED -> out.add(tr("done.moved", "Moved: %s (%s)", name, join(o.lines())).withStyle(ChatFormatting.GREEN));
                case PARTIAL -> out.add(tr("done.partial", "Moved partly: %s. Left with the old player: %s", name, join(o.lines())).withStyle(ChatFormatting.YELLOW));
                case SKIPPED -> out.add((o.entry().state() == State.REFUSED ? tr("plan.refused", "Will not move: %s, %s", name, join(o.lines()))
                    : tr("done.skipped", "Not moved: %s. The new player already has: %s", name, join(o.lines()))).withStyle(ChatFormatting.YELLOW));
                case FAILED -> out.add(tr("done.failed", "Not moved: %s, error: %s", name, o.error()).withStyle(ChatFormatting.RED));
                case NOTHING -> {}
            }
        }
        silent(r.plan(), out);
        out.add(tr("done.backup", "Backup: %s", PlayerMoves.relative(c, r.backup())).withStyle(ChatFormatting.GRAY));
        if (r.outcomes().stream().anyMatch(o -> o.status() == Status.FAILED || o.status() == Status.PARTIAL)) {
            out.add(tr("done.again", "You can run the command again: what has moved will not move twice"));
        }
        return out;
    }

    /**
     * Только для отчёта (1.34.3): как вернуть. Обратный перенос первым, он не трогает остальных игроков; при возврате из копии
     * забытые файлы нового оставили бы вещи у обоих.
     */
    static List<Component> undo(Result r) {
        PlayerMoves.Context c = r.plan().context();
        return List.of(tr("report.undo", "Undo: %s", "/rys player move " + c.to() + " " + c.from()),
            tr("report.undo_backup", "Undo from the backup: stop the server, delete the files %s in %s, copy the backup into the world folder, and what is in its folder %s next to server.properties. Land, teams and quests of all players go back to the moment of the move",
                c.to() + ".*", "playerdata, stats, advancements", "server"));
    }

    static Component who(String name, java.util.UUID id) {
        return Component.literal(name).withStyle(s -> s
            .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.literal(id.toString())))
            .withInsertion(id.toString()));
    }
}
