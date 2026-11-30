package dev.overflight.forge15;

import java.util.EnumSet;

import cpw.mods.fml.common.ITickHandler;
import cpw.mods.fml.common.TickType;
import cpw.mods.fml.common.registry.TickRegistry;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.client.Minecraft;

public class ClientProxy extends CommonProxy {

    @Override
    public void init() {
        Overflight15.LOG.info("Overflight client initialised");
        SkyRenderer.get();
        TickRegistry.registerTickHandler(new ClientTicks(), Side.CLIENT);
        installDevAutoShot();
    }

    /** The autoshot is a development aid that the release jar leaves out, so it is looked up by name. */
    private static void installDevAutoShot() {
        try {
            Class.forName("dev.overflight.forge15.DevAutoShot").getMethod("installIfAsked").invoke(null);
        } catch (ClassNotFoundException e) {
            // release jar: nothing to arm
        } catch (ReflectiveOperationException e) {
            Overflight15.LOG.warning("Could not arm the autoshot: " + e);
        }
    }

    /** Each new client world gets a fresh provider, so the sky hook is (re)attached from the client tick. */
    private static final class ClientTicks implements ITickHandler {

        @Override
        public void tickStart(EnumSet<TickType> type, Object... data) {}

        @Override
        public void tickEnd(EnumSet<TickType> type, Object... data) {
            SkyHook.attach(Minecraft.getMinecraft().theWorld);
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
