package works.repka.ryscore.neoforge;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import works.repka.ryscore.RYSCore;
import works.repka.ryscore.perm.Perms;
import works.repka.ryscore.perm.Roles;
import net.neoforged.neoforge.event.entity.player.PermissionsChangedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import works.repka.ryscore.migrate.Migrations;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import works.repka.ryscore.flow.Meters;
import works.repka.ryscore.flow.MetersNet;
import works.repka.ryscore.player.PlayerMoveCommand;
import works.repka.ryscore.player.PlayerMoves;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforgespi.language.IModInfo;

/**
 * Общая часть кора на обеих сторонах (1.11): знает запущенный сервер и запускает серверные шаги переезда с FTB.
 * Клиентская часть живёт в {@link RYSCoreNeoForgeClient}.
 */
@Mod(RYSCore.MOD_ID)
public final class RYSCoreNeoForge {
    public RYSCoreNeoForge(IEventBus modBus) {
        meters(modBus);
        Migrations.loader(id -> ModList.get().isLoaded(id),
            id -> id.isEmpty() ? "" : ModList.get().getModContainerById(id).map(c -> c.getModInfo().getVersion().toString()).orElse(""));
        PlayerMoves.loader(RYSCoreNeoForge::family, RYSCoreNeoForge::saveData);
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> RYSCore.server(e.getServer()));
        // после всех модов: их хранилища уже подняты в этом же событии; игроков сервер ещё не принимает
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ServerStartedEvent e) -> {
            try {
                Migrations.runServer(e.getServer());
            } catch (Throwable t) {
                RYSCore.LOG.error("{} migration did not start", Migrations.TAG, t);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            RYSCore.server(null);
            Roles.invalidateAll();
            // метки карты принадлежат миру: в одиночной игре следующий мир их не видит (1.24)
            works.repka.ryscore.map.ServerMarkers.clearAll();
            Meters.clearServer();
            PlayerMoveCommand.serverStopped();
        });
        // роль в памяти ядра забывается при /op, /deop и выходе игрока (1.15)
        NeoForge.EVENT_BUS.addListener((PermissionsChangedEvent e) -> Roles.invalidate(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            Roles.invalidate(e.getEntity().getUUID());
            Meters.forget(e.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> commands(e.getDispatcher()));
        permissions();
    }

    /** Моды, которые стоят на ядре: те из них, кто переносить игрока не умеет, в итоге названы (1.34). */
    private static Map<String, String> family() {
        Map<String, String> out = new LinkedHashMap<>();
        for (IModInfo mod : ModList.get().getMods()) {
            if (mod.getDependencies().stream().anyMatch(d -> d.getModId().equals(RYSCore.MOD_ID))) out.put(mod.getModId(), mod.getDisplayName());
        }
        return out;
    }

    /** Данные всех измерений на диск; пишет их поток NeoForge, поэтому ждём его. */
    private static void saveData(MinecraftServer server) {
        // без сервера сохранять нечего
        if (server == null) return;
        for (ServerLevel level : server.getAllLevels()) level.getDataStorage().save();
        IOUtilities.waitUntilIOWorkerComplete();
    }

    /**
     * Счётчики на экране (1.26, {@link Meters}): пакеты закреплённого и строк. Канал необязательный: клиент с ядром входит
     * на сервер без него и наоборот, тогда строки просто не отвечают.
     */
    private static void meters(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1").optional();
            r.playToServer(MetersNet.Pins.TYPE, MetersNet.Pins.CODEC, (p, ctx) -> {
                if (ctx.player() instanceof ServerPlayer sp) Meters.receivePins(sp, p.pins());
            });
            r.playToClient(MetersNet.Update.TYPE, MetersNet.Update.CODEC, (p, ctx) -> Meters.clientReceive(p));
        });
        Meters.toPlayer = (player, update) -> {
            if (player.connection != null && player.connection.hasChannel(MetersNet.Update.TYPE)) PacketDistributor.sendToPlayer(player, update);
        };
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Meters.serverTick(e.getServer()));
    }

    /** Узлы прав NeoForge для {@link Perms}: имя узла {@code modid.имя}, умолчание по таблице ролей RYSHelm или роли узла. */
    private static final Map<String, PermissionNode<Boolean>> NODES = new ConcurrentHashMap<>();

    private static void permissions() {
        NeoForge.EVENT_BUS.addListener((PermissionGatherEvent.Nodes e) -> {
            NODES.clear();
            for (Perms.Node node : Perms.nodes()) {
                PermissionNode<Boolean> pn = new PermissionNode<>(node.modid(), node.name(), PermissionTypes.BOOLEAN, (player, id, ctx) -> {
                    MinecraftServer server = player != null ? player.server : RYSCore.server();
                    return server != null && Perms.resolveDefault(server, id, node);
                });
                pn.setInformation(node.label(), Component.literal(node.defaultRole()));
                NODES.put(node.id(), pn);
                e.addNodes(pn);
            }
        });
        Perms.checker((player, id, node) -> {
            PermissionNode<Boolean> pn = NODES.get(node.id());
            if (pn == null || !PermissionAPI.getRegisteredNodes().contains(pn)) return null;
            try {
                return player != null ? PermissionAPI.getPermission(player, pn) : PermissionAPI.getOfflinePermission(id, pn);
            } catch (RuntimeException ex) {
                return null;
            }
        });
    }

    private static final SuggestionProvider<CommandSourceStack> STEPS = (c, b) ->
        SharedSuggestionProvider.suggest(Migrations.steps().stream().filter(s -> s.side() == Migrations.Side.SERVER).map(Migrations.Step::id), b);

    /** {@code /rys migrate status | run <шаг> | undo <шаг>} и {@code /rys player …}: уровень 4, отчёт в чат и лог. */
    private static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("rys").then(PlayerMoveCommand.tree(s -> s.source instanceof ServerPlayer p ? p : null))
            .then(Commands.literal("migrate").requires(s -> s.hasPermission(4))
                .then(Commands.literal("status").executes(c -> {
                    MinecraftServer server = c.getSource().getServer();
                    for (Component line : Migrations.describeText(server.getServerDirectory(), server.getWorldPath(LevelResource.ROOT).normalize())) {
                        c.getSource().sendSuccess(() -> line, false);
                    }
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("run").then(Commands.argument("step", StringArgumentType.word()).suggests(STEPS)
                    .executes(c -> reply(c, Migrations.runManual(StringArgumentType.getString(c, "step"), c.getSource().getServer())))))
                .then(Commands.literal("undo").then(Commands.argument("step", StringArgumentType.word()).suggests(STEPS)
                    .executes(c -> reply(c, Migrations.undo(StringArgumentType.getString(c, "step"), c.getSource().getServer())))))));
    }

    private static int reply(CommandContext<CommandSourceStack> c, Migrations.Outcome o) {
        Component text = o.text();
        if (o.status() == Migrations.Status.FAILED || o.status() == Migrations.Status.NOT_NEEDED || o.status() == Migrations.Status.ALREADY_DONE) {
            c.getSource().sendFailure(text);
            return 0;
        }
        c.getSource().sendSuccess(() -> text, true);
        return Command.SINGLE_SUCCESS;
    }
}
