package dev.overflight.fabric;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.AirspaceLog;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.FlightRequests;
import dev.overflight.core.traffic.OverheadQueue;
import net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Server commands: the sky as everyone sees it.
 *
 * Deliberately a different root from the client's own {@code /overflight}. That
 * one answers for the player who typed it and works on any server, vanilla
 * included; this one puts an aircraft over everybody. Sharing a root would mean
 * one of the two silently shadowing the other depending on what the server
 * happened to have installed.
 *
 * Nothing about the ambient sky is sent -- that already agrees everywhere. Only
 * the request for a hand-placed flight travels.
 */
public final class AirspaceCommands {
    private static final AircraftCatalog CATALOG = AircraftCatalog.defaults();
    /**
     * The same bar as /time or /weather. 26.2 replaced numeric permission levels
     * with named checks, and gamemaster is where the old level two landed.
     */
    private static final int PERMISSION =
            2;

    private static final Logger LOGGER = LogManager.getLogger(OverflightCommon.MOD_ID);

    /** What has been put in the sky on this server, for players who join later. */
    private static final AirspaceLog LOG = new AirspaceLog();

    /** Commands given with "run", each until its aircraft passes over the point it was called to. */
    private static final OverheadQueue<Runnable> OVERHEAD = new OverheadQueue<Runnable>();

    private AirspaceCommands() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, dedicated) -> build(dispatcher));
        // A player who joins after the operator asked still gets the aircraft: once their
        // client says it can hear the channel, the requests still in the air are replayed.
        S2CPlayChannelEvents.REGISTER.register((handler, sender, server, channels) -> {
            if (channels.contains(AirspacePayload.TYPE)) {
                // Queued, never run inline: the event can fire while the player is still being
                // placed (Quilt does), when asking whether they can receive throws. tell()
                // always waits for the next task slot, unlike execute() on the server thread.
                server.tell(new TickTask(server.getTickCount(), () -> replay(server, handler)));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(AirspaceCommands::runOverhead);
        // The log belongs to one server run; a singleplayer world reopened in the same game
        // must not inherit another world's aircraft.
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> forgetAll());
    }

    /**
     * Connections already given the replay. A client may register its channels more than once
     * (1.20.1 does it twice on join), and every repeat would double the aircraft. Server thread only.
     */
    private static final Set<ServerGamePacketListenerImpl> REPLAYED =
            Collections.newSetFromMap(new WeakHashMap<ServerGamePacketListenerImpl, Boolean>());

    private static void replay(MinecraftServer server, ServerGamePacketListenerImpl handler) {
        ServerPlayer player = handler.player;
        // Whatever goes wrong here must not stand between a player and the server.
        try {
            if (player.hasDisconnected() || !ServerPlayNetworking.canSend(player, AirspacePayload.TYPE)) {
                return;
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Could not tell whether {} can receive airspace requests; not replaying them",
                    player.getScoreboardName(), e);
            return;
        }
        if (!REPLAYED.add(handler)) {
            return;
        }
        List<AirspaceLog.Request> active = LOG.active(gameTick(server));
        for (AirspaceLog.Request request : active) {
            ServerPlayNetworking.send(player, AirspacePayload.TYPE, AirspacePayload.spawn(request).toBuffer());
        }
        if (!active.isEmpty()) {
            LOGGER.info("Replayed {} airspace request(s) to {}", active.size(),
                    player.getScoreboardName());
        }
    }

    private static void runOverhead(MinecraftServer server) {
        for (Runnable command : OVERHEAD.takeDue(gameTick(server))) {
            command.run();
        }
    }

    /** Drops the requests and the commands waiting for them, returning how many commands. */
    private static int forgetAll() {
        LOG.clear();
        return OVERHEAD.clear();
    }

    private static long gameTick(MinecraftServer server) {
        return server == null ? AirspacePayload.NO_TICK : server.overworld().getGameTime();
    }

    private static void build(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("airspace")
                .requires(source -> source.hasPermission(PERMISSION))
                .then(Commands.literal("spawn")
                        .then(orders(Commands.argument("type", StringArgumentType.word())
                                        .suggests(AirspaceCommands::suggestType),
                                context -> spawn(context, 0, 90.0, Flight.Condition.NORMAL))
                                .then(orders(Commands.argument("fl", IntegerArgumentType.integer(50, 700)),
                                        context -> spawn(context, flightLevel(context), 90.0,
                                                Flight.Condition.NORMAL))
                                        .then(orders(Commands.argument("heading",
                                                        DoubleArgumentType.doubleArg(0.0, 360.0)),
                                                context -> spawn(context, flightLevel(context),
                                                        heading(context), Flight.Condition.NORMAL))
                                                .then(orders(Commands.literal("smoking"),
                                                        context -> spawn(context, flightLevel(context),
                                                                heading(context), Flight.Condition.SMOKING)))
                                                .then(orders(Commands.literal("burning"),
                                                        context -> spawn(context, flightLevel(context),
                                                                heading(context), Flight.Condition.BURNING)))))))
                .then(Commands.literal("convoy")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 24))
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests(AirspaceCommands::suggestType)
                                        .executes(context -> convoy(context, "vee"))
                                        .then(orders(Commands.argument("formation", StringArgumentType.word())
                                                        .suggests((context, builder) -> {
                                                            builder.suggest("line");
                                                            builder.suggest("vee");
                                                            builder.suggest("echelon");
                                                            return builder.buildFuture();
                                                        }),
                                                context -> convoy(context, StringArgumentType.getString(
                                                        context, "formation")))))))
                .then(Commands.literal("clear").executes(AirspaceCommands::clear)));
    }

    /** Lets a node order aircraft, either alone or with "run" and a command after it. */
    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T orders(
            T node, Command<CommandSourceStack> order) {
        return node.executes(order)
                .then(Commands.literal("run")
                        .then(Commands.argument("command", StringArgumentType.greedyString())
                                .suggests(AirspaceCommands::suggestCommand)
                                .executes(order)));
    }

    private static CompletableFuture<Suggestions> suggestType(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        for (AircraftType type : CATALOG.types()) {
            builder.suggest(type.id);
        }
        return builder.buildFuture();
    }

    /** Completes the command after "run" as if it had been typed on its own. */
    private static CompletableFuture<Suggestions> suggestCommand(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        CommandDispatcher<CommandSourceStack> dispatcher =
                context.getSource().getServer().getCommands().getDispatcher();
        StringReader reader = new StringReader(builder.getInput());
        reader.setCursor(builder.getStart());
        if (reader.canRead() && reader.peek() == '/') {
            reader.skip();
        }
        return dispatcher.getCompletionSuggestions(dispatcher.parse(reader, context.getSource()));
    }

    /**
     * The command after "run", or null if there is none. One that cannot run is refused here,
     * before the aircraft is sent, rather than when it arrives.
     */
    private static String commandToRun(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        String command;
        try {
            command = StringArgumentType.getString(context, "command");
        } catch (IllegalArgumentException absent) {
            return null;
        }
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        ParseResults<CommandSourceStack> parsed = context.getSource().getServer().getCommands()
                .getDispatcher().parse(command, context.getSource());
        CommandSyntaxException error = Commands.getParseException(parsed);
        if (error != null) {
            throw error;
        }
        if (parsed.getContext().getLastChild().getCommand() == null) {
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand()
                    .createWithContext(parsed.getReader());
        }
        return command;
    }

    private static int flightLevel(CommandContext<CommandSourceStack> context) {
        return IntegerArgumentType.getInteger(context, "fl");
    }

    private static double heading(CommandContext<CommandSourceStack> context) {
        return DoubleArgumentType.getDouble(context, "heading");
    }

    private static int spawn(CommandContext<CommandSourceStack> context, int flightLevel,
                             double heading, Flight.Condition condition) throws CommandSyntaxException {
        String typeId = StringArgumentType.getString(context, "type");
        return send(context, typeId, flightLevel, heading, condition, 1, "line",
                "Put a " + typeId + " over the sky");
    }

    private static int convoy(CommandContext<CommandSourceStack> context, String formation)
            throws CommandSyntaxException {
        int count = IntegerArgumentType.getInteger(context, "count");
        String typeId = StringArgumentType.getString(context, "type");
        String shape = FlightRequests.normaliseFormation(formation);
        return send(context, typeId, 0, 90.0, Flight.Condition.NORMAL, count, shape,
                "Put a " + shape + " of " + count + " " + typeId + " over the sky");
    }

    private static int send(CommandContext<CommandSourceStack> context, String typeId,
                            int flightLevel, double heading, Flight.Condition condition,
                            int count, String formation, String message)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        AircraftType type = CATALOG.byId(typeId);
        if (type == null) {
            source.sendFailure(new net.minecraft.network.chat.TextComponent("No such aircraft type: " + typeId));
            return 0;
        }
        String command = commandToRun(context);

        Vec3 at = source.getPosition();
        MinecraftServer server = source.getServer();
        AirspaceLog.Request request = new AirspaceLog.Request(typeId, at.x, at.z, flightLevel,
                heading, condition.ordinal(), count, formation, gameTick(server));
        LOG.record(request);
        if (command != null) {
            // Without the callback, or an /execute store around this one would be given a second
            // result long after it finished.
            CommandSourceStack runner = source.withCallback((run, success, result) -> { });
            OVERHEAD.add(request.issuedTick + FlightRequests.ticksToOverhead(type, flightLevel),
                    () -> server.getCommands().performCommand(runner, command));
        }
        int reached = broadcast(server, AirspacePayload.spawn(request));

        source.sendSuccess(new net.minecraft.network.chat.TextComponent(message + " for " + reached
                + " player" + (reached == 1 ? "" : "s")), true);
        if (command != null) {
            source.sendSuccess(new net.minecraft.network.chat.TextComponent("Overhead in "
                    + FlightRequests.secondsToOverhead(type, flightLevel)
                    + " s, and then this runs: " + command), false);
        }
        if (reached == 0) {
            source.sendSuccess(new net.minecraft.network.chat.TextComponent(
                    "Nobody on this server has Overflight installed, so nobody will see it."),
                    false);
        }
        return 1;
    }

    private static int clear(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        int waiting = forgetAll();
        int reached = broadcast(source.getServer(), AirspacePayload.clearAll());
        source.sendSuccess(new net.minecraft.network.chat.TextComponent(
                "Cleared hand-placed aircraft for " + reached + " player"
                        + (reached == 1 ? "" : "s")
                        + (waiting == 0 ? "" : ", and " + waiting + " command"
                                + (waiting == 1 ? "" : "s") + " waiting for them")), true);
        return 1;
    }

    /** Sends to everyone whose client can actually receive it. */
    private static int broadcast(MinecraftServer server, AirspacePayload payload) {
        if (server == null) {
            return 0;
        }
        Collection<ServerPlayer> players = PlayerLookup.all(server);
        int reached = 0;
        for (ServerPlayer player : players) {
            if (ServerPlayNetworking.canSend(player, AirspacePayload.TYPE)) {
                ServerPlayNetworking.send(player, AirspacePayload.TYPE, payload.toBuffer());
                reached++;
            }
        }
        return reached;
    }
}
