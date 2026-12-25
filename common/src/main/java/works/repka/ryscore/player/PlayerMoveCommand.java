package works.repka.ryscore.player;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import works.repka.ryscore.player.PlayerNames.Who;

/**
 * {@code /rys player move <старый> <новый> [replace]} показывает, {@code /rys player confirm} переносит (1.34). Уровень 4, как
 * у {@code /rys migrate}. Ветку к {@code /rys} цепляет точка входа ядра.
 */
public final class PlayerMoveCommand {
    private static final int LEVEL = 4;
    /** Сколько ждём подтверждения. */
    static final long CONFIRM_MS = 60_000;
    private static final Pending PENDING = new Pending(Util::getMillis);

    private PlayerMoveCommand() {}

    /** Показанный план каждого оператора: подтвердить можно только последний и только в срок. */
    static final class Pending {
        private record Shown(PlayerMoves.Plan plan, long until) {}

        private final Map<String, Shown> shown = new HashMap<>();
        private final LongSupplier clock;

        Pending(LongSupplier clock) {
            this.clock = clock;
        }

        void put(String who, PlayerMoves.Plan plan) {
            shown.put(who, new Shown(plan, clock.getAsLong() + CONFIRM_MS));
        }

        void drop(String who) {
            shown.remove(who);
        }

        /** Забирает план: второй раз тем же подтверждением не перенести. */
        @Nullable PlayerMoves.Plan take(String who) {
            Shown s = shown.remove(who);
            return s == null || clock.getAsLong() > s.until() ? null : s.plan();
        }

        void clear() {
            shown.clear();
        }
    }

    /** Мир закрыт: план чужого мира подтверждать нечем. */
    public static void serverStopped() {
        PENDING.clear();
    }

    /**
     * Кто набрал команду. {@code getPlayer()} после {@code /execute as} отдаёт того, за кого её выполнили, а сам отправитель в
     * чистой игре закрыт: точнее отвечает точка входа.
     */
    private static Function<CommandSourceStack, ServerPlayer> typed = CommandSourceStack::getPlayer;

    /** @param whoTyped игрок, набравший команду, или {@code null} у консоли */
    public static LiteralArgumentBuilder<CommandSourceStack> tree(Function<CommandSourceStack, ServerPlayer> whoTyped) {
        typed = whoTyped;
        return tree();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> tree() {
        return Commands.literal("player").requires(s -> s.hasPermission(LEVEL))
            .then(Commands.literal("move").then(Commands.argument("old", StringArgumentType.word()).suggests(NAMES)
                .then(Commands.argument("new", StringArgumentType.word()).suggests(NAMES).executes(c -> show(c, false))
                    .then(Commands.literal("replace").executes(c -> show(c, true))))))
            .then(Commands.literal("confirm").executes(PlayerMoveCommand::confirm));
    }

    private static final SuggestionProvider<CommandSourceStack> NAMES = (c, b) ->
        SharedSuggestionProvider.suggest(cache(c.getSource().getServer()).values().stream().distinct(), b);

    private static Map<UUID, String> cache(MinecraftServer server) {
        return PlayerNames.userCache(server.getServerDirectory().resolve("usercache.json"));
    }

    private static Path world(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).normalize();
    }

    private static int show(CommandContext<CommandSourceStack> c, boolean replace) {
        CommandSourceStack source = c.getSource();
        MinecraftServer server = source.getServer();
        PENDING.drop(source.getTextName());
        String oldArg = StringArgumentType.getString(c, "old"), newArg = StringArgumentType.getString(c, "new");
        Map<UUID, String> names = new LinkedHashMap<>(cache(server));
        PlayerMoves.knownNames(server).forEach(names::putIfAbsent);
        PlayerNames known = new PlayerNames(names, PlayerNames.worldPlayers(world(server).resolve("playerdata")), !server.usesAuthentication());
        List<Who> from = known.find(oldArg, false), to = known.find(newArg, true);
        // один ник у двух UUID: если второй игрок назван точно, остаётся другой
        if (to.size() == 1) from = without(from, to.getFirst());
        else if (from.size() == 1) to = without(to, from.getFirst());
        if (from.size() != 1) return unclear(source, oldArg, from, id -> command(id, newArg, replace));
        if (to.size() != 1) return unclear(source, newArg, to, id -> command(oldArg, id, replace));
        Who a = from.getFirst(), b = to.getFirst();
        if (a.id().equals(b.id())) return fail(source, PlayerMoveText.tr("same", "This is one and the same player"));
        Component online = online(server, a.id(), a.label(), b.id(), b.label());
        if (online != null) return fail(source, online);
        PlayerMoves.Plan plan = PlayerMoves.plan(new PlayerMoves.Context(server, world(server), null, a.id(), a.label(), b.id(), b.label(), replace));
        return present(source, plan, b.seen());
    }

    private static int present(CommandSourceStack source, PlayerMoves.Plan plan, boolean seen) {
        PlayerMoves.Context p = plan.context();
        for (Component line : PlayerMoveText.plan(plan)) source.sendSuccess(() -> line, false);
        if (!seen) source.sendSuccess(() -> PlayerMoveText.tr("never", "%s has never joined this world: check the name or UUID", p.toName()).withStyle(ChatFormatting.YELLOW), false);
        if (plan.conflicts() && !p.replace()) {
            String cmd = command(p.from().toString(), p.to().toString(), true);
            source.sendSuccess(() -> PlayerMoveText.tr("offer.replace", "What the new player has can be replaced, it will go to the backup: %s",
                click(PlayerMoveText.tr("button.replace", "[Show with replacement]"), cmd)), false);
        }
        if (!plan.anything()) {
            source.sendSuccess(() -> PlayerMoveText.tr("offer.none", "There is nothing to move"), false);
            return 0;
        }
        PENDING.put(source.getTextName(), plan);
        source.sendSuccess(() -> PlayerMoveText.tr("others", "Pets, blocks of other mods, operator rights and the whitelist keep the old UUID").withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> PlayerMoveText.tr("offer.confirm", "Nothing has changed yet. %s Confirm within %s seconds: %s",
            click(PlayerMoveText.tr("button.move", "[Move]").withStyle(ChatFormatting.GREEN), "/rys player confirm"), CONFIRM_MS / 1000, "/rys player confirm"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int confirm(CommandContext<CommandSourceStack> c) {
        CommandSourceStack source = c.getSource();
        PlayerMoves.Plan shown = PENDING.take(source.getTextName());
        if (shown == null) return fail(source, PlayerMoveText.tr("expired", "Nothing to confirm: run /rys player move first, the answer is awaited for %s seconds", CONFIRM_MS / 1000));
        PlayerMoves.Context p = shown.context();
        Component online = online(source.getServer(), p.from(), p.fromName(), p.to(), p.toName());
        if (online != null) return fail(source, online);
        PlayerMoves.Plan now = PlayerMoves.plan(p);
        if (!now.sameAs(shown)) {
            source.sendFailure(PlayerMoveText.tr("changed", "Something has changed since then, look again:"));
            present(source, now, true);
            return 0;
        }
        ServerPlayer by = typed.apply(source);
        PlayerMoves.Result r = PlayerMoves.apply(now, by == null ? null : by.getUUID(), by == null ? "Server" : by.getGameProfile().getName());
        for (Component line : PlayerMoveText.result(r)) {
            if (r.error().isEmpty()) source.sendSuccess(() -> line, false);
            else source.sendFailure(line);
        }
        return r.clean() ? Command.SINGLE_SUCCESS : 0;
    }

    /**
     * Хозяин ли это одиночного мира. После смены ника игра держит его под прежним UUID из {@code level.dat}, а в профиле уже
     * новый, поэтому подходят оба.
     *
     * @param owner профиль хозяина, {@code null} на выделенном сервере
     * @param here  профиль того, кто сейчас в мире под этим UUID
     */
    static boolean hosts(@Nullable GameProfile owner, UUID id, @Nullable GameProfile here) {
        return owner != null && (id.equals(owner.getId()) || here != null && here.getName().equalsIgnoreCase(owner.getName()));
    }

    private static List<Who> without(List<Who> list, Who other) {
        return list.size() < 2 ? list : list.stream().filter(w -> !w.id().equals(other.id())).toList();
    }

    /** Почему сейчас нельзя: хозяин одиночного мира всегда в нём, остальных можно попросить выйти. */
    private static @Nullable Component online(MinecraftServer server, UUID a, String aName, UUID b, String bName) {
        for (Who w : List.of(new Who(a, aName, true), new Who(b, bName, true))) {
            ServerPlayer p = server.getPlayerList().getPlayer(w.id());
            if (hosts(server.getSingleplayerProfile(), w.id(), p == null ? null : p.getGameProfile())) return PlayerMoveText.tr("host",
                "%s owns this single-player world. No move is needed here: after a name change the game keeps the owner's items and progress by itself. If the world now runs on a server, use the command there",
                PlayerMoveText.who(w.name(), w.id()));
        }
        List<Component> on = new ArrayList<>();
        if (server.getPlayerList().getPlayer(a) != null) on.add(PlayerMoveText.who(aName, a));
        if (server.getPlayerList().getPlayer(b) != null) on.add(PlayerMoveText.who(bName, b));
        return on.isEmpty() ? null : PlayerMoveText.tr("online", "On the server now: %s. Ask to leave and run the command again", PlayerMoveText.join(on));
    }

    /** Никого или двое: во втором случае каждый UUID нажимается и подставляется в команду. */
    private static int unclear(CommandSourceStack source, String arg, List<Who> found, Function<String, String> command) {
        if (found.isEmpty()) return fail(source, PlayerMoveText.tr("unknown", "Player %s is unknown here. Type the UUID or let them join once", arg));
        source.sendFailure(PlayerMoveText.tr("two", "The name %s belongs to several players, choose the UUID:", arg));
        for (Who w : found) {
            MutableComponent id = click(Component.literal(w.id().toString()), command.apply(w.id().toString()));
            source.sendFailure(w.seen() ? PlayerMoveText.tr("two.seen", "%s, has played in this world", id) : PlayerMoveText.tr("two.never", "%s, has never joined this world", id));
        }
        return 0;
    }

    private static String command(String from, String to, boolean replace) {
        return "/rys player move " + from + " " + to + (replace ? " replace" : "");
    }

    /** Нажатие подставляет команду в строку чата, а не выполняет: перенос начинают осознанно. */
    private static MutableComponent click(MutableComponent text, String command) {
        return text.withStyle(s -> s.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command)));
    }

    private static int fail(CommandSourceStack source, Component text) {
        source.sendFailure(text);
        return 0;
    }
}
