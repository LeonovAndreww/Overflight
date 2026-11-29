package dev.overflight.forge112;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;

import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;

/**
 * Server command: the sky as everyone sees it. A different root from the client's own /overflight, which answers for
 * the player who typed it and works on any server. /airspace spawn type [fl] [heading] [smoking|burning]
 * | convoy count type [formation] | clear.
 */
public final class AirspaceCommand extends CommandBase {

    private static final AircraftCatalog CATALOG = AircraftCatalog.defaults();

    @Override
    public String getName() {
        return "airspace";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/airspace spawn <type> [flightLevel] [heading] [smoking|burning] | convoy <count> <type> [line|vee|echelon] | clear";
    }

    /** The bar of /time and /weather. */
    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args,
        @Nullable BlockPos targetPos) {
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
            return getListOfStringsMatchingLastWord(args, Arrays.asList("line", "vee", "echelon"));
        }
        if (args.length == 5 && "spawn".equals(args[0])) {
            return getListOfStringsMatchingLastWord(args, Arrays.asList("smoking", "burning"));
        }
        return Collections.emptyList();
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 0) {
            throw new WrongUsageException(getUsage(sender));
        }
        if ("clear".equals(args[0])) {
            AirspaceReplay.clear();
            AirspaceNet.CHANNEL.sendToAll(AirspaceMessage.clearAll());
            say(sender, "Cleared hand-placed aircraft for everyone.");
        } else if ("spawn".equals(args[0]) && args.length >= 2) {
            AirspaceMessage message = request(sender, args[1]);
            if (args.length > 2) {
                message.flightLevel = parseInt(args[2], 50, 700);
            }
            if (args.length > 3) {
                message.headingDeg = parseDouble(args[3], 0.0, 360.0);
            }
            if (args.length > 4) {
                if ("smoking".equals(args[4])) {
                    message.condition = Flight.Condition.SMOKING.ordinal();
                } else if ("burning".equals(args[4])) {
                    message.condition = Flight.Condition.BURNING.ordinal();
                } else {
                    throw new WrongUsageException(getUsage(sender));
                }
            }
            AirspaceReplay.issue(message);
            say(sender, "Put a " + message.typeId + " over the sky for everyone.");
        } else if ("convoy".equals(args[0]) && args.length >= 3) {
            AirspaceMessage message = request(sender, args[2]);
            message.count = parseInt(args[1], 1, 24);
            message.formation = dev.overflight.core.traffic.FlightRequests.normaliseFormation(args.length > 3 ? args[3] : "vee");
            AirspaceReplay.issue(message);
            say(sender, "Put a " + dev.overflight.core.traffic.FlightRequests.normaliseFormation(message.formation) + " of " + message.count + " " + message.typeId
                + " over the sky for everyone.");
        } else {
            throw new WrongUsageException(getUsage(sender));
        }
    }

    private static AirspaceMessage request(ICommandSender sender, String typeId) throws CommandException {
        if (CATALOG.byId(typeId) == null) {
            throw new WrongUsageException("No such aircraft type: " + typeId);
        }
        AirspaceMessage message = new AirspaceMessage();
        message.action = AirspaceMessage.ACTION_SPAWN;
        message.typeId = typeId;
        BlockPos at = sender.getPosition();
        message.overX = at.getX() + 0.5;
        message.overZ = at.getZ() + 0.5;
        message.headingDeg = 90.0;
        message.formation = "line";
        return message;
    }

    private static List<String> typeIds() {
        List<String> ids = new ArrayList<String>();
        for (AircraftType type : CATALOG.types()) {
            ids.add(type.id);
        }
        return ids;
    }

    private static void say(ICommandSender sender, String text) {
        TextComponentString line = new TextComponentString(text);
        line.getStyle().setColor(TextFormatting.AQUA);
        sender.sendMessage(line);
    }
}
