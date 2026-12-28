package dev.overflight.forge;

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
import dev.overflight.core.traffic.AirspaceLog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.FlightRequests;
import dev.overflight.core.traffic.OverheadQueue;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.event.server.FMLServerStoppedEvent;
import net.minecraftforge.fml.server.ServerLifecycleHooks;
import net.minecraft.command.CommandSource;
import net.minecraft.command.Commands;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.util.math.vector.Vector3d;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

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
    private static final org.apache.logging.log4j.Logger LOGGER =
            org.apache.logging.log4j.LogManager.getLogger(OverflightCommon.MOD_ID);
    /**
     * The same bar as /time or /weather. 26.2 replaced numeric permission levels
     * with named checks, and gamemaster is where the old level two landed.
     */
    private static final int PERMISSION =
            2;

    /** What has been put in the sky on this server, for players who join later. */
    private static final AirspaceLog LOG = new AirspaceLog();

    /** Commands given with "run", each until its aircraft passes over the point it was called to. */
    private static final OverheadQueue<Runnable> OVERHEAD = new OverheadQueue<Runnable>();

    private AirspaceCommands() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> build(event.getDispatcher()));
        // A player who joins after the operator asked still gets the aircraft. The Forge
        // handshake has already told us whether their client has the channel.
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getPlayer() instanceof ServerPlayerEntity) {
                replay((ServerPlayerEntity) event.getPlayer());
            }
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (event.phase == TickEvent.Phase.END && server != null) {
                runOverhead(server);
            }
        });
        // The log belongs to one server run; a singleplayer world reopened in the same game
        // must not inherit another world's aircraft.
        MinecraftForge.EVENT_BUS.addListener((FMLServerStoppedEvent event) -> forgetAll());
    }

    private static void replay(ServerPlayerEntity player) {
        if (!AirspaceNet.canReach(player)) {
            return;
        }
        int replayed = 0;
        for (AirspaceLog.Request request : LOG.active(gameTick(player.getServer()))) {
            AirspaceNet.send(player, AirspacePayload.spawn(request));
            replayed++;
        }
        if (replayed > 0) {
            LOGGER.info("Replayed {} airspace request(s) to {}", replayed,
                    player.getGameProfile().getName());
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

    private static void build(CommandDispatcher<CommandSource> dispatcher) {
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
    private static <T extends ArgumentBuilder<CommandSource, T>> T orders(
            T node, Command<CommandSource> order) {
        return node.executes(order)
                .then(Commands.literal("run")
                        .then(Commands.argument("command", StringArgumentType.greedyString())
                                .suggests(AirspaceCommands::suggestCommand)
                                .executes(order)));
    }

    private static CompletableFuture<Suggestions> suggestType(
            CommandContext<CommandSource> context, SuggestionsBuilder builder) {
        for (AircraftType type : CATALOG.types()) {
            builder.suggest(type.id);
        }
        return builder.buildFuture();
    }

    /** Completes the command after "run" as if it had been typed on its own. */
    private static CompletableFuture<Suggestions> suggestCommand(
            CommandContext<CommandSource> context, SuggestionsBuilder builder) {
        CommandDispatcher<CommandSource> dispatcher =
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
    private static String commandToRun(CommandContext<CommandSource> context)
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
        ParseResults<CommandSource> parsed = context.getSource().getServer().getCommands()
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

    private static int flightLevel(CommandContext<CommandSource> context) {
        return IntegerArgumentType.getInteger(context, "fl");
    }

    private static double heading(CommandContext<CommandSource> context) {
        return DoubleArgumentType.getDouble(context, "heading");
    }

    private static int spawn(CommandContext<CommandSource> context, int flightLevel,
                             double heading, Flight.Condition condition) throws CommandSyntaxException {
        String typeId = StringArgumentType.getString(context, "type");
        return send(context, typeId, flightLevel, heading, condition, 1, "line",
                "Put a " + typeId + " over the sky");
    }

    private static int convoy(CommandContext<CommandSource> context, String formation)
            throws CommandSyntaxException {
        int count = IntegerArgumentType.getInteger(context, "count");
        String typeId = StringArgumentType.getString(context, "type");
        String shape = FlightRequests.normaliseFormation(formation);
        return send(context, typeId, 0, 90.0, Flight.Condition.NORMAL, count, shape,
                "Put a " + shape + " of " + count + " " + typeId + " over the sky");
    }

    private static int send(CommandContext<CommandSource> context, String typeId,
                            int flightLevel, double heading, Flight.Condition condition,
                            int count, String formation, String message)
            throws CommandSyntaxException {
        CommandSource source = context.getSource();
        AircraftType type = CATALOG.byId(typeId);
        if (type == null) {
            source.sendFailure(new net.minecraft.util.text.StringTextComponent("No such aircraft type: " + typeId));
            return 0;
        }
        String command = commandToRun(context);

        Vector3d at = source.getPosition();
        MinecraftServer server = source.getServer();
        AirspaceLog.Request request = new AirspaceLog.Request(typeId, at.x, at.z, flightLevel,
                heading, condition.ordinal(), count, formation, gameTick(server));
        LOG.record(request);
        if (command != null) {
            // Without the callback, or an /execute store around this one would be given a second
            // result long after it finished.
            CommandSource runner = source.withCallback((run, success, result) -> { });
            OVERHEAD.add(request.issuedTick + FlightRequests.ticksToOverhead(type, flightLevel),
                    () -> server.getCommands().performCommand(runner, command));
        }
        int reached = broadcast(server, AirspacePayload.spawn(request));

        source.sendSuccess(new net.minecraft.util.text.StringTextComponent(message + " for " + reached
                + " player" + (reached == 1 ? "" : "s")), true);
        if (command != null) {
            source.sendSuccess(new net.minecraft.util.text.StringTextComponent("Overhead in "
                    + FlightRequests.secondsToOverhead(type, flightLevel)
                    + " s, and then this runs: " + command), false);
        }
        if (reached == 0) {
            source.sendSuccess(new net.minecraft.util.text.StringTextComponent(
                    "Nobody on this server has Overflight installed, so nobody will see it."),
                    false);
        }
        return 1;
    }

    private static int clear(CommandContext<CommandSource> context) {
        CommandSource source = context.getSource();
        int waiting = forgetAll();
        int reached = broadcast(source.getServer(), AirspacePayload.clearAll());
        source.sendSuccess(new net.minecraft.util.text.StringTextComponent(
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
        Collection<ServerPlayerEntity> players = server.getPlayerList().getPlayers();
        int reached = 0;
        for (ServerPlayerEntity player : players) {
            if (AirspaceNet.canReach(player)) {
                AirspaceNet.send(player, payload);
                reached++;
            }
        }
        return reached;
    }
}
