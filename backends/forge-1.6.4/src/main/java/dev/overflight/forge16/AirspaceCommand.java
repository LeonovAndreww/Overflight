package dev.overflight.forge16;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandNotFoundException;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.ChatMessageComponent;
import net.minecraft.util.EnumChatFormatting;

import java.util.ArrayList;
import java.util.List;

import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.FlightRequests;
import dev.overflight.core.traffic.RunClause;

/**
 * Server command: the sky as everyone sees it. A different root from the client's own /overflight, which answers for
 * the player who typed it and works on any server. /airspace spawn type [fl] [heading] [smoking|burning]
 * | convoy count type [formation] | clear; the first two may end in "run command".
 */
public final class AirspaceCommand extends CommandBase {

    private static final AircraftCatalog CATALOG = AircraftCatalog.defaults();

    @Override
    public String getCommandName() {
        return "airspace";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/airspace spawn <type> [flightLevel] [heading] [smoking|burning] [run <command>]"
            + " | convoy <count> <type> [line|vee|echelon] [run <command>] | clear";
    }

    /** The deobfuscated CommandBase has the bridge only as a synthetic method, which javac does not count. */
    @Override
    public int compareTo(Object other) {
        return compareTo((ICommand) other);
    }

    /** The bar of /time and /weather. */
    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        String command = RunClause.command(args);
        if (command != null) {
            return MinecraftServer.getServer().getCommandManager().getPossibleCommands(sender, command);
        }
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "spawn", "convoy", "clear");
        }
        if (args.length == 2 && "spawn".equals(args[0])) {
            return getListOfStringsMatchingLastWord(args, typeIds());
        }
        if (args.length == 3 && "convoy".equals(args[0])) {
            return getListOfStringsMatchingLastWord(args, typeIds());
        }
        if (args.length == 4 && "convoy".equals(args[0])) {
            return getListOfStringsMatchingLastWord(args, "line", "vee", "echelon");
        }
        if (args.length == 5 && "spawn".equals(args[0])) {
            return getListOfStringsMatchingLastWord(args, "smoking", "burning");
        }
        return null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] words) {
        String[] args = RunClause.order(words);
        String command = RunClause.command(words);
        if (args.length == 0) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        if ("clear".equals(args[0]) && command == null) {
            int waiting = AirspaceReplay.clear();
            cpw.mods.fml.common.network.PacketDispatcher.sendPacketToAllPlayers(AirspaceMessage.clearAll().toPacket());
            say(sender, "Cleared hand-placed aircraft for everyone"
                + (waiting == 0 ? "" : ", and " + waiting + " command" + (waiting == 1 ? "" : "s") + " waiting for them")
                + ".");
        } else if ("spawn".equals(args[0]) && args.length >= 2) {
            AirspaceMessage message = request(sender, args[1]);
            if (args.length > 2) {
                message.flightLevel = parseIntBounded(sender, args[2], 50, 700);
            }
            if (args.length > 3) {
                message.headingDeg = parseDoubleBounded(sender, args[3], 0.0, 360.0);
            }
            if (args.length > 4) {
                if ("smoking".equals(args[4])) {
                    message.condition = Flight.Condition.SMOKING.ordinal();
                } else if ("burning".equals(args[4])) {
                    message.condition = Flight.Condition.BURNING.ordinal();
                } else {
                    throw new WrongUsageException(getCommandUsage(sender));
                }
            }
            issue(sender, message, command, "Put a " + message.typeId + " over the sky for everyone.");
        } else if ("convoy".equals(args[0]) && args.length >= 3) {
            AirspaceMessage message = request(sender, args[2]);
            message.count = parseIntBounded(sender, args[1], 1, 24);
            message.formation = FlightRequests.normaliseFormation(args.length > 3 ? args[3] : "vee");
            issue(sender, message, command, "Put a " + message.formation + " of " + message.count + " " + message.typeId
                + " over the sky for everyone.");
        } else {
            throw new WrongUsageException(getCommandUsage(sender));
        }
    }

    private void issue(ICommandSender sender, AirspaceMessage message, String command, String done) {
        if (command != null) {
            checkCommand(sender, command);
        }
        AirspaceReplay.issue(message);
        say(sender, done);
        if (command != null) {
            AircraftType type = CATALOG.byId(message.typeId);
            AirspaceReplay.whenOverhead(type, message, new OverheadCommand(sender, command));
            say(sender, "Overhead in " + FlightRequests.secondsToOverhead(type, message.flightLevel)
                + " s, and then this runs: " + command);
        }
    }

    /** Refuses what the game would refuse at once: only the command itself can tell whether its arguments make sense. */
    private void checkCommand(ICommandSender sender, String command) {
        if (command.trim().isEmpty()) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        ICommand known = (ICommand) MinecraftServer.getServer().getCommandManager().getCommands()
            .get(RunClause.name(command));
        if (known == null) {
            throw new CommandNotFoundException();
        }
        if (!known.canCommandSenderUseCommand(sender)) {
            throw new net.minecraft.command.CommandException("commands.generic.permission");
        }
    }

    private static AirspaceMessage request(ICommandSender sender, String typeId) {
        if (CATALOG.byId(typeId) == null) {
            throw new net.minecraft.command.CommandException("No such aircraft type: %s", typeId);
        }
        AirspaceMessage message = new AirspaceMessage();
        message.action = AirspaceMessage.ACTION_SPAWN;
        message.typeId = typeId;
        ChunkCoordinates at = sender.getPlayerCoordinates();
        message.overX = at.posX + 0.5;
        message.overZ = at.posZ + 0.5;
        message.headingDeg = 90.0;
        message.formation = "line";
        return message;
    }

    /** CommandBase only gains this in later versions. */
    private static double parseDoubleBounded(ICommandSender sender, String text, double min, double max) {
        double value = parseDouble(sender, text);
        if (value < min) {
            throw new net.minecraft.command.NumberInvalidException("commands.generic.double.tooSmall", value, min);
        }
        if (value > max) {
            throw new net.minecraft.command.NumberInvalidException("commands.generic.double.tooBig", value, max);
        }
        return value;
    }

    private static String[] typeIds() {
        List<String> ids = new ArrayList<String>();
        for (AircraftType type : CATALOG.types()) {
            ids.add(type.id);
        }
        return ids.toArray(new String[0]);
    }

    private static void say(ICommandSender sender, String text) {
        sender.sendChatToPlayer(ChatMessageComponent.createFromText(text).setColor(EnumChatFormatting.AQUA));
    }
}
