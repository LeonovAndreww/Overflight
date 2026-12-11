package dev.overflight.fabric175;

import java.io.File;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.MinecraftClient;

/** Legacy Fabric 1.7.5 entry point. The simulation and the mesh builders come from overflight-core. */
public final class Overflight175 implements ClientModInitializer {

    public static final String MODID = "overflight";
    public static final Logger LOG = LogManager.getLogger(MODID);

    /** Something run at the end of every client tick: the dev screenshot hook, when it is armed. */
    public interface Ticker {
        void tick(MinecraftClient client);
    }

    private static Ticker autoShot;

    @Override
    public void onInitializeClient() {
        LOG.info("Overflight client initialised");
        dev.overflight.api.Overflight.install(SkyRenderer.get());
        if (new File(FabricLoader.getInstance().getGameDir().toFile(), "overflight-autoshot").exists()) {
            // Loaded by name: the class is left out of release jars.
            try {
                autoShot = (Ticker) Class.forName("dev.overflight.fabric175.DevAutoShot").newInstance();
                LOG.info("Autoshot armed");
            } catch (ReflectiveOperationException | LinkageError e) {
                LOG.info("Autoshot flag present but this build has no DevAutoShot");
            }
        }
    }

    private static net.minecraft.client.gui.screen.Screen pendingScreen;

    /** Opens a screen on the next client tick, once whatever is open now has closed. */
    static void openLater(net.minecraft.client.gui.screen.Screen screen) {
        pendingScreen = screen;
    }

    /** Called from the end of the client tick. */
    public static void onClientTick(MinecraftClient client) {
        SkyRenderer.onWorldTick(client.world);
        if (pendingScreen != null) {
            client.setScreen(pendingScreen);
            pendingScreen = null;
        }
        if (autoShot != null) {
            autoShot.tick(client);
        }
    }
}
