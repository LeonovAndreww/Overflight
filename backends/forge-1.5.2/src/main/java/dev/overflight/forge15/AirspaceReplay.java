package dev.overflight.forge15;

import java.util.EnumSet;
import java.util.List;

import cpw.mods.fml.common.IPlayerTracker;
import cpw.mods.fml.common.ITickHandler;
import cpw.mods.fml.common.TickType;
import cpw.mods.fml.common.network.PacketDispatcher;
import cpw.mods.fml.common.network.Player;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.AirspaceLog;
import dev.overflight.core.traffic.FlightRequests;
import dev.overflight.core.traffic.OverheadQueue;

/**
 * Server side of {@link AirspaceNet}: remembers what an operator put in the sky and replays the requests still in
 * the air to a player who logs in later, so they see the same aircraft as everyone already there.
 */
public final class AirspaceReplay implements IPlayerTracker, ITickHandler {

    private static final AirspaceLog LOG = new AirspaceLog();
    /** Commands given with "run", each until its aircraft passes over the point it was called to. */
    private static final OverheadQueue<OverheadCommand> OVERHEAD = new OverheadQueue<OverheadCommand>();

    /** Stamps the request with the server tick, remembers it and sends it to everyone. */
    static void issue(AirspaceMessage message) {
        message.issuedTick = gameTick();
        LOG.record(message.toRequest());
        PacketDispatcher.sendPacketToAllPlayers(message.toPacket());
    }

    /** Runs the command when the aircraft of a request just issued is over the point it was called to. */
    static void whenOverhead(AircraftType type, AirspaceMessage message, OverheadCommand command) {
        OVERHEAD.add(message.issuedTick + FlightRequests.ticksToOverhead(type, message.flightLevel), command);
    }

    /** The sky was cleared, or a new server run began: nothing to replay. Returns how many commands were waiting. */
    static int clear() {
        LOG.clear();
        return OVERHEAD.clear();
    }

    @Override
    public void onPlayerLogin(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP)) {
            return;
        }
        List<AirspaceLog.Request> active = LOG.active(gameTick());
        for (AirspaceLog.Request request : active) {
            PacketDispatcher.sendPacketToPlayer(AirspaceMessage.spawn(request).toPacket(), (Player) player);
        }
        if (!active.isEmpty()) {
            Overflight15.LOG.info("Replayed " + active.size() + " airspace request(s) to " + player.getCommandSenderName());
        }
    }

    @Override
    public void onPlayerLogout(EntityPlayer player) {}

    @Override
    public void onPlayerChangedDimension(EntityPlayer player) {}

    @Override
    public void onPlayerRespawn(EntityPlayer player) {}

    @Override
    public void tickStart(EnumSet<TickType> type, Object... data) {}

    @Override
    public void tickEnd(EnumSet<TickType> type, Object... data) {
        for (OverheadCommand command : OVERHEAD.takeDue(gameTick())) {
            command.run();
        }
    }

    @Override
    public EnumSet<TickType> ticks() {
        return EnumSet.of(TickType.SERVER);
    }

    @Override
    public String getLabel() {
        return "overflight airspace";
    }

    private static long gameTick() {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.worldServers == null || server.worldServers.length == 0
            || server.worldServers[0] == null) {
            return AirspaceMessage.NO_TICK;
        }
        return server.worldServers[0].getTotalWorldTime();
    }
}
