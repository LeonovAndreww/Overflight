package dev.overflight.forge17;

import java.util.List;

import dev.overflight.core.traffic.AirspaceLog;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

/**
 * Server side of {@link AirspaceNet}: remembers what an operator put in the sky and replays the requests still in
 * the air to a player who logs in later, so they see the same aircraft as everyone already there.
 */
public final class AirspaceReplay {

    private static final AirspaceLog LOG = new AirspaceLog();

    /** Stamps the request with the server tick, remembers it and sends it to everyone. */
    static void issue(AirspaceMessage message) {
        message.issuedTick = gameTick();
        LOG.record(message.toRequest());
        AirspaceNet.CHANNEL.sendToAll(message);
    }

    /** The sky was cleared, or a new server run began: nothing to replay. */
    static void clear() {
        LOG.clear();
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
            Overflight17.LOG.info("Replayed " + active.size() + " airspace request(s) to " + player.getCommandSenderName());
        }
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
