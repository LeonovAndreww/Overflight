package dev.overflight.forge112;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.relauncher.Side;

/** Forge 1.12.2 entry point (needs MixinBooter on the client). The simulation and the mesh builders come from overflight-core. */
@Mod(modid = Overflight112.MODID, version = Tags.VERSION, name = "Overflight", acceptedMinecraftVersions = "[1.12.2]",
    acceptableRemoteVersions = "*", guiFactory = "dev.overflight.forge112.GuiFactory")
public class Overflight112 {

    public static final String MODID = "overflight";
    public static final Logger LOG = LogManager.getLogger(MODID);

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        AirspaceNet.register();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new AirspaceReplay());
        if (FMLCommonHandler.instance().getSide() == Side.CLIENT) {
            LOG.info("Overflight client initialised");
            ClientInit.run();
        }
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        // A singleplayer world reopened in the same game must not inherit another world's aircraft.
        AirspaceReplay.clear();
        event.registerServerCommand(new AirspaceCommand());
    }
}
