package dev.overflight.forge;

import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;

/**
 * The mod's entry point, on a server as well as a client.
 *
 * Overflight is a client mod and stays useful as one: the ambient sky needs no
 * server at all. Installing it on a server adds one thing, the ability for an
 * operator to put an aircraft over everybody at once.
 */
@Mod(OverflightCommon.MOD_ID)
public final class OverflightCommon {
	/** Here rather than on the client class, which a dedicated server never loads. */
	public static final String MOD_ID = "overflight";

	public OverflightCommon() {
		AirspaceNet.register();
		AirspaceCommands.register();
		// Client-only glue goes through DistExecutor so a dedicated server never loads it.
		DistExecutor.safeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT, () -> OverflightClient::init);
	}
}
