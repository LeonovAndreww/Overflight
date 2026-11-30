package dev.overflight.forge15;

import cpw.mods.fml.common.network.IPacketHandler;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.Player;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.network.INetworkManager;
import net.minecraft.network.packet.Packet250CustomPayload;

/**
 * The channel the airspace request travels on. Neither side requires the mod on the other (see {@link Overflight15}):
 * a client without it ignores the payload, and a server without it never sends one.
 */
public final class AirspaceNet {

    /** Custom payload channels are at most 16 characters in this version. */
    public static final String CHANNEL = "overflight";

    private AirspaceNet() {}

    /** Only called on the client: the server sends on the channel but never listens. */
    static void registerClient() {
        NetworkRegistry.instance().registerChannel(new ClientHandler(), CHANNEL, Side.CLIENT);
    }

    /** Runs on the network thread; the message is applied on the client thread. */
    static final class ClientHandler implements IPacketHandler {

        @Override
        public void onPacketData(INetworkManager manager, Packet250CustomPayload packet, Player player) {
            if (!CHANNEL.equals(packet.channel)) {
                return;
            }
            AirspaceMessage message = AirspaceMessage.read(packet.data);
            if (message != null) {
                AirspaceClient.enqueue(message);
            }
        }
    }
}
