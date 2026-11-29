package dev.overflight.forge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AirspaceLog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.event.server.FMLServerStoppedEvent;
import net.minecraft.command.CommandSource;
import net.minecraft.command.Commands;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.util.math.vector.Vector3d;

import java.util.Collection;
import java.util.List;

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
        // The log belongs to one server run; a singleplayer world reopened in the same game
        // must not inherit another world's aircraft.
        MinecraftForge.EVENT_BUS.addListener((FMLServerStoppedEvent event) -> LOG.clear());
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

    private static long gameTick(MinecraftServer server) {
        return server == null ? AirspacePayload.NO_TICK : server.overworld().getGameTime();
    }

    private static void build(CommandDispatcher<CommandSource> dispatcher) {
        dispatcher.register(Commands.literal("airspace")
                .requires(source -> source.hasPermission(PERMISSION))
                .then(Commands.literal("spawn")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (AircraftType type : CATALOG.types()) {
                                        builder.suggest(type.id);
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> spawn(context,
                                        StringArgumentType.getString(context, "type"),
                                        0, 90.0, Flight.Condition.NORMAL))
                                .then(Commands.argument("fl", IntegerArgumentType.integer(50, 700))
                                        .executes(context -> spawn(context,
                                                StringArgumentType.getString(context, "type"),
                                                IntegerArgumentType.getInteger(context, "fl"),
                                                90.0, Flight.Condition.NORMAL))
                                        .then(Commands.argument("heading",
                                                        DoubleArgumentType.doubleArg(0.0, 360.0))
                                                .executes(context -> spawn(context,
                                                        StringArgumentType.getString(context, "type"),
                                                        IntegerArgumentType.getInteger(context, "fl"),
                                                        DoubleArgumentType.getDouble(context, "heading"),
                                                        Flight.Condition.NORMAL))
                                                .then(Commands.literal("smoking")
                                                        .executes(context -> spawn(context,
                                                                StringArgumentType.getString(context, "type"),
                                                                IntegerArgumentType.getInteger(context, "fl"),
                                                                DoubleArgumentType.getDouble(context, "heading"),
                                                                Flight.Condition.SMOKING)))
                                                .then(Commands.literal("burning")
                                                        .executes(context -> spawn(context,
                                                                StringArgumentType.getString(context, "type"),
                                                                IntegerArgumentType.getInteger(context, "fl"),
                                                                DoubleArgumentType.getDouble(context, "heading"),
                                                                Flight.Condition.BURNING)))))))
                .then(Commands.literal("convoy")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 24))
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            for (AircraftType type : CATALOG.types()) {
                                                builder.suggest(type.id);
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(context -> convoy(context,
                                                IntegerArgumentType.getInteger(context, "count"),
                                                StringArgumentType.getString(context, "type"),
                                                "vee"))
                                        .then(Commands.argument("formation", StringArgumentType.word())
                                                .suggests((context, builder) -> {
                                                    builder.suggest("line");
                                                    builder.suggest("vee");
                                                    builder.suggest("echelon");
                                                    return builder.buildFuture();
                                                })
                                                .executes(context -> convoy(context,
                                                        IntegerArgumentType.getInteger(context, "count"),
                                                        StringArgumentType.getString(context, "type"),
                                                        StringArgumentType.getString(context, "formation")))))))
                .then(Commands.literal("clear").executes(AirspaceCommands::clear)));
    }

    private static int spawn(CommandContext<CommandSource> context, String typeId,
                             int flightLevel, double heading, Flight.Condition condition) {
        return send(context, typeId, flightLevel, heading, condition, 1, "line",
                "Put a " + typeId + " over the sky");
    }

    private static int convoy(CommandContext<CommandSource> context, int count,
                              String typeId, String formation) {
        String shape = dev.overflight.core.traffic.FlightRequests.normaliseFormation(formation);
        return send(context, typeId, 0, 90.0, Flight.Condition.NORMAL, count, shape,
                "Put a " + shape + " of " + count + " " + typeId + " over the sky");
    }

    private static int send(CommandContext<CommandSource> context, String typeId,
                            int flightLevel, double heading, Flight.Condition condition,
                            int count, String formation, String message) {
        CommandSource source = context.getSource();
        if (CATALOG.byId(typeId) == null) {
            source.sendFailure(new net.minecraft.util.text.StringTextComponent("No such aircraft type: " + typeId));
            return 0;
        }

        Vector3d at = source.getPosition();
        MinecraftServer server = source.getServer();
        AirspaceLog.Request request = new AirspaceLog.Request(typeId, at.x, at.z, flightLevel,
                heading, condition.ordinal(), count, formation, gameTick(server));
        LOG.record(request);
        int reached = broadcast(server, AirspacePayload.spawn(request));

        source.sendSuccess(new net.minecraft.util.text.StringTextComponent(message + " for " + reached
                + " player" + (reached == 1 ? "" : "s")), true);
        if (reached == 0) {
            source.sendSuccess(new net.minecraft.util.text.StringTextComponent(
                    "Nobody on this server has Overflight installed, so nobody will see it."),
                    false);
        }
        return 1;
    }

    private static int clear(CommandContext<CommandSource> context) {
        CommandSource source = context.getSource();
        LOG.clear();
        int reached = broadcast(source.getServer(), AirspacePayload.clearAll());
        source.sendSuccess(new net.minecraft.util.text.StringTextComponent(
                "Cleared hand-placed aircraft for " + reached + " player"
                        + (reached == 1 ? "" : "s")), true);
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
