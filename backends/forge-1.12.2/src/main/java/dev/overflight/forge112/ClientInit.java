package dev.overflight.forge112;

import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Client-only start-up, kept apart from the mod class so that it is only loaded where Minecraft's client exists. */
public final class ClientInit {

    private ClientInit() {}

    /** Applies the airspace requests that arrived on the network thread, on the client thread. */
    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            AirspaceClient.drain();
        }
    }

    /** Hand-placed flights belong to the world they were made in; the clear goes through the queue, off the network thread. */
    @SubscribeEvent
    public void onDisconnect(net.minecraftforge.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        AirspaceClient.enqueue(AirspaceMessage.clearAll());
    }

    static void run() {
        MinecraftForge.EVENT_BUS.register(new ClientInit());
        ClientCommandHandler.instance.registerCommand(new OverflightCommand());
        dev.overflight.api.Overflight.install(SkyRenderer.get());
        try {
            // Not in the shipped jar: only the dev client that CI runs has it.
            Class.forName("dev.overflight.forge112.DevAutoShot").getMethod("installIfAsked").invoke(null);
        } catch (ClassNotFoundException e) {
            // normal in a release jar
        } catch (ReflectiveOperationException e) {
            Overflight112.LOG.error("Could not start the test hook", e);
        }
    }
}
