package dev.overflight.fabric175;

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.server.MinecraftServer;

import dev.overflight.core.traffic.AirspaceLog;

/**
 * Server side of the shared sky: sends what an operator asked for to everyone, remembers it, and replays what is
 * still in the air to a player who logs in later. Mentions no client class, so a dedicated server can load it.
 */
public final class AirspaceServer {

    private static final Logger LOGGER = LogManager.getLogger("overflight");
    private static final AirspaceLog LOG = new AirspaceLog();

    private AirspaceServer() {}

    /** A new server run begins; a singleplayer world must not inherit the aircraft of the one before it. */
    public static void onServerCreated() {
        LOG.clear();
    }

    /** The end of the login, when the player already has the world and its time. */
    public static void onPlayerJoined(ServerPlayerEntity player) {
        List<AirspaceLog.Request> active = LOG.active(gameTick());
        for (AirspaceLog.Request request : active) {
            player.networkHandler.sendPacket(packet(AirspaceMessage.spawn(request)));
        }
        if (!active.isEmpty()) {
            LOGGER.info("Replayed " + active.size() + " airspace request(s) to " + player.getTranslationKey());
        }
    }

    static void issue(AirspaceLog.Request request) {
        LOG.record(request);
        MinecraftServer.getServer().getPlayerManager().sendToAll(packet(AirspaceMessage.spawn(request)));
    }

    static void clear() {
        LOG.clear();
        MinecraftServer.getServer().getPlayerManager().sendToAll(packet(AirspaceMessage.clearAll()));
    }

    /** Total world time, which /time set does not move; the overworld's, as every dimension shares it. */
    static long gameTick() {
        return MinecraftServer.getServer().worlds[0].getLastUpdateTime();
    }

    private static CustomPayloadS2CPacket packet(AirspaceMessage message) {
        return new CustomPayloadS2CPacket(AirspaceMessage.CHANNEL, message.toBytes());
    }
}
