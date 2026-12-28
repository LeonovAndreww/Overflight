package dev.overflight.forge15;

import java.util.logging.Logger;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.common.registry.TickRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.common.network.NetworkMod;

/** Forge 1.5.2 entry point. The simulation and the mesh builders come from overflight-core. */
@Mod(modid = Overflight15.MODID, name = "Overflight", version = "0.2.0", acceptedMinecraftVersions = "[1.5.2]")
@NetworkMod(clientSideRequired = false, serverSideRequired = false)
public class Overflight15 {

    public static final String MODID = "overflight";
    public static final Logger LOG = Logger.getLogger(MODID);

    static {
        LOG.setParent(FMLLog.getLogger());
    }

    @SidedProxy(clientSide = "dev.overflight.forge15.ClientProxy", serverSide = "dev.overflight.forge15.CommonProxy")
    public static CommonProxy proxy;

    @Mod.Init
    public void init(FMLInitializationEvent event) {
        AirspaceReplay replay = new AirspaceReplay();
        GameRegistry.registerPlayerTracker(replay);
        TickRegistry.registerTickHandler(replay, Side.SERVER);
        proxy.init();
    }

    @Mod.ServerStarting
    public void serverStarting(FMLServerStartingEvent event) {
        // A singleplayer world reopened in the same game must not inherit another world's aircraft.
        AirspaceReplay.clear();
        event.registerServerCommand(new AirspaceCommand());
    }
}
