package dev.overflight.forge16;

import java.util.EnumSet;

import cpw.mods.fml.common.ITickHandler;
import cpw.mods.fml.common.TickType;
import cpw.mods.fml.common.registry.TickRegistry;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/** The 1.6.4 client proxy without ClientCommandHandler (Forge 1.6.3 has none): /overflight goes through {@link OverflightChat}. */
public class ClientProxy extends CommonProxy {

    @Override
    public void init() {
        Overflight16.LOG.info("Overflight client initialised");
        SkyRenderer.get();
        AirspaceNet.registerClient();
        TickRegistry.registerTickHandler(new ClientTicks(), Side.CLIENT);
        installDevAutoShot();
    }

    private static GuiScreen pending;

    /** Shows the screen on the next client tick, after whatever screen is open now has closed. */
    static void openNextTick(GuiScreen screen) {
        pending = screen;
    }

    /** The autoshot is a development aid that the release jar leaves out, so it is looked up by name. */
    private static void installDevAutoShot() {
        try {
            Class.forName("dev.overflight.forge16.DevAutoShot").getMethod("installIfAsked").invoke(null);
        } catch (ClassNotFoundException e) {
            // release jar: nothing to arm
        } catch (ReflectiveOperationException e) {
            Overflight16.LOG.warning("Could not arm the autoshot: " + e);
        }
    }

    /**
     * Each new client world gets a fresh provider, so the sky hook is (re)attached from the client tick; the same tick
     * swaps in the chat screen that knows /overflight, opens a screen asked for by it and applies airspace requests
     * from the server.
     */
    private static final class ClientTicks implements ITickHandler {

        private boolean inWorld;

        @Override
        public void tickStart(EnumSet<TickType> type, Object... data) {}

        @Override
        public void tickEnd(EnumSet<TickType> type, Object... data) {
            Minecraft mc = Minecraft.getMinecraft();
            SkyHook.attach(mc.theWorld);
            OverflightChat.replaceVanilla(mc);
            if (pending != null) {
                GuiScreen screen = pending;
                pending = null;
                mc.displayGuiScreen(screen);
            }
            // Hand-placed flights belong to the world they were made in. The clear goes through the queue so that a
            // request still waiting from the old server is cleared with it, not shown in the next world.
            if (inWorld && mc.theWorld == null) {
                AirspaceClient.enqueue(AirspaceMessage.clearAll());
            }
            inWorld = mc.theWorld != null;
            AirspaceClient.drain();
        }

        @Override
        public EnumSet<TickType> ticks() {
            return EnumSet.of(TickType.CLIENT);
        }

        @Override
        public String getLabel() {
            return "Overflight client";
        }
    }
}
