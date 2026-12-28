package dev.overflight.forge112;

import java.util.List;

import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.AirspaceLog;
import dev.overflight.core.traffic.FlightRequests;
import dev.overflight.core.traffic.OverheadQueue;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

/**
 * Server side of {@link AirspaceNet}: remembers what an operator put in the sky and replays the requests still in
 * the air to a player who logs in later, so they see the same aircraft as everyone already there.
 */
public final class AirspaceReplay {

    private static final AirspaceLog LOG = new AirspaceLog();
    /** Commands given with "run", each until its aircraft passes over the point it was called to. */
    private static final OverheadQueue<OverheadCommand> OVERHEAD = new OverheadQueue<OverheadCommand>();

    /** Stamps the request with the server tick, remembers it and sends it to everyone. */
    static void issue(AirspaceMessage message) {
        message.issuedTick = gameTick();
        LOG.record(message.toRequest());
        AirspaceNet.CHANNEL.sendToAll(message);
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

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (OverheadCommand command : OVERHEAD.takeDue(gameTick())) {
            command.run();
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        List<AirspaceLog.Request> active = LOG.active(gameTick());
        for (AirspaceLog.Request request : active) {
            AirspaceNet.CHANNEL.sendTo(AirspaceMessage.spawn(request), player);
        }
        if (!active.isEmpty()) {
            Overflight112.LOG.info("Replayed " + active.size() + " airspace request(s) to " + player.getName());
        }
    }

    private static long gameTick() {
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null || server.getWorld(0) == null) {
            return AirspaceMessage.NO_TICK;
        }
        return server.getWorld(0).getTotalWorldTime();
    }
}
