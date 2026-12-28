package dev.overflight.forge17;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.client.ClientCommandHandler;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        Overflight17.LOG.info("Overflight client initialised");
        FMLCommonHandler.instance().bus().register(this);
        ClientCommandHandler.instance.registerCommand(new OverflightCommand());
        dev.overflight.api.Overflight.install(SkyRenderer.get());
        try {
            // Not in the shipped jar: only the dev client that CI runs has it.
            Class.forName("dev.overflight.forge17.DevAutoShot").getMethod("installIfAsked").invoke(null);
        } catch (ClassNotFoundException e) {
            // normal in a release jar
        } catch (ReflectiveOperationException e) {
            Overflight17.LOG.error("Could not start the test hook", e);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            AirspaceClient.drain();
        }
    }

    /** Hand-placed flights belong to the world they were made in; the clear goes through the queue, off the network thread. */
    @SubscribeEvent
    public void onDisconnect(cpw.mods.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        AirspaceClient.enqueue(AirspaceMessage.clearAll());
    }
}
