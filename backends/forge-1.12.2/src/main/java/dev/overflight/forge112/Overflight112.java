package dev.overflight.forge112;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;

/** Forge 1.12.2 entry point (needs MixinBooter). The simulation and the mesh builders come from overflight-core. */
@Mod(modid = Overflight112.MODID, version = Tags.VERSION, name = "Overflight", acceptedMinecraftVersions = "[1.12.2]",
    clientSideOnly = true, acceptableRemoteVersions = "*", guiFactory = "dev.overflight.forge112.GuiFactory")
public class Overflight112 {

    public static final String MODID = "overflight";
    public static final Logger LOG = LogManager.getLogger(MODID);

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        LOG.info("Overflight client initialised");
        ClientInit.run();
    }
}
