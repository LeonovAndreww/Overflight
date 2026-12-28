package dev.overflight.fabric175;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.command.AbstractCommand;
import net.minecraft.command.Command;
import net.minecraft.command.CommandException;
import net.minecraft.command.CommandSource;
import net.minecraft.command.IncorrectUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.AirspaceLog;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.FlightRequests;
import dev.overflight.core.traffic.RunClause;

/**
 * Server command: the sky as everyone sees it. A different root from the client's own /overflight, which answers for
 * the player who typed it and works on any server. /airspace spawn type [fl] [heading] [smoking|burning]
 * | convoy count type [formation] | clear; the first two may end in "run command".
 */
public final class AirspaceCommand extends AbstractCommand {

    private static final AircraftCatalog CATALOG = AircraftCatalog.defaults();
    private static final double DEFAULT_HEADING = 90.0;

    @Override
    public String getCommandName() {
        return "airspace";
    }

    @Override
    public String getUsageTranslationKey(CommandSource source) {
        return "/airspace spawn <type> [flightLevel] [heading] [smoking|burning] [run <command>]"
            + " | convoy <count> <type> [line|vee|echelon] [run <command>] | clear";
    }

    /** The bar of /time and /weather. */
    @Override
    public int getPermissionLevel() {
        return 2;
    }

    /** Tab completion; yarn has no name for it in 1.7.5. */
    @Override
    public List method_3276(CommandSource source, String[] args) {
        String command = RunClause.command(args);
        if (command != null) {
            return MinecraftServer.getServer().getCommandManager().method_3311(source, command);
        }
        if (args.length == 1) {
            return method_2894(args, "spawn", "convoy", "clear");
        }
        if (args.length == 2 && "spawn".equals(args[0]) || args.length == 3 && "convoy".equals(args[0])) {
            return method_2894(args, typeIds());
        }
        if (args.length == 4 && "convoy".equals(args[0])) {
            return method_2894(args, "line", "vee", "echelon");
        }
        if (args.length == 5 && "spawn".equals(args[0])) {
            return method_2894(args, "smoking", "burning");
        }
        return null;
    }

    @Override
    public void execute(CommandSource source, String[] words) {
        String[] args = RunClause.order(words);
        String command = RunClause.command(words);
        if (args.length == 1 && "clear".equals(args[0]) && command == null) {
            int waiting = AirspaceServer.clear();
            say(source, "Cleared hand-placed aircraft for everyone"
                + (waiting == 0 ? "" : ", and " + waiting + " command" + (waiting == 1 ? "" : "s") + " waiting for them")
                + ".");
        } else if (args.length >= 2 && args.length <= 5 && "spawn".equals(args[0])) {
            String typeId = knownType(args[1]);
            int flightLevel = args.length > 2 ? getClampedInt(source, args[2], 50, 700) : 0;
            double heading = args.length > 3 ? getClampedDouble(source, args[3], 0.0, 360.0) : DEFAULT_HEADING;
            Flight.Condition condition = args.length > 4 ? condition(source, args[4]) : Flight.Condition.NORMAL;
            issue(source, typeId, flightLevel, heading, condition, 1, "line", command,
                "Put a " + typeId + " over the sky for everyone.");
        } else if (args.length >= 3 && args.length <= 4 && "convoy".equals(args[0])) {
            int count = getClampedInt(source, args[1], 1, 24);
            String typeId = knownType(args[2]);
            String formation = FlightRequests.normaliseFormation(args.length > 3 ? args[3] : "vee");
            issue(source, typeId, 0, DEFAULT_HEADING, Flight.Condition.NORMAL, count, formation, command,
                "Put a " + formation + " of " + count + " " + typeId + " over the sky for everyone.");
        } else {
            throw usage(source);
        }
    }

    /** AbstractCommand has this too, but only as a bridge method, which the compiler does not count. */
    @Override
    public int compareTo(Object other) {
        return compareTo((Command) other);
    }

    private void issue(CommandSource source, String typeId, int flightLevel, double heading,
            Flight.Condition condition, int count, String formation, String command, String done) {
        if (command != null) {
            checkCommand(source, command);
        }
        BlockPos at = source.getPosition();
        AirspaceServer.issue(new AirspaceLog.Request(typeId, at.x + 0.5, at.z + 0.5, flightLevel, heading,
            condition.ordinal(), count, formation, AirspaceServer.gameTick()));
        say(source, done);
        if (command != null) {
            AircraftType type = CATALOG.byId(typeId);
            AirspaceServer.whenOverhead(type, flightLevel, new OverheadCommand(source, command));
            say(source, "Overhead in " + FlightRequests.secondsToOverhead(type, flightLevel)
                + " s, and then this runs: " + command);
        }
    }

    /** Refuses what the game would refuse at once: only the command itself can tell whether its arguments make sense. */
    private void checkCommand(CommandSource source, String command) {
        if (command.trim().isEmpty()) {
            throw usage(source);
        }
        Command known = (Command) MinecraftServer.getServer().getCommandManager().getCommandMap()
            .get(RunClause.name(command));
        if (known == null) {
            throw new CommandException("commands.generic.notFound");
        }
        if (!known.isAccessible(source)) {
            throw new CommandException("commands.generic.permission");
        }
    }

    private Flight.Condition condition(CommandSource source, String name) {
        if ("smoking".equals(name)) {
            return Flight.Condition.SMOKING;
        }
        if ("burning".equals(name)) {
            return Flight.Condition.BURNING;
        }
        throw usage(source);
    }

    private IncorrectUsageException usage(CommandSource source) {
        return new IncorrectUsageException(getUsageTranslationKey(source));
    }

    private static String knownType(String typeId) {
        if (CATALOG.byId(typeId) == null) {
            throw new CommandException("No such aircraft type: " + typeId);
        }
        return typeId;
    }

    private static String[] typeIds() {
        List<String> ids = new ArrayList<String>();
        for (AircraftType type : CATALOG.types()) {
            ids.add(type.id);
        }
        return ids.toArray(new String[0]);
    }

    private static void say(CommandSource source, String text) {
        LiteralText line = new LiteralText(text);
        line.getStyle().setFormatting(Formatting.AQUA);
        source.sendMessage(line);
    }
}
