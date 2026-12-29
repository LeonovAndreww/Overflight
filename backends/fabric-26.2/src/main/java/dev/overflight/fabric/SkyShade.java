package dev.overflight.fabric;

/**
 * Takes light out of the sky under a shader pack, for what is darker than the
 * sky: smoke, and an aircraft against the light.
 *
 * The pack's program for glowing eyes only adds light, whatever blending the
 * caller asks for, because Iris sets that up itself. So an aircraft is drawn twice:
 * first with the blending below, where the same program takes away as much of the
 * sky as the mesh covers, then as usual. The two together are ordinary blending.
 * Smoke is left at the first: even soot shines against a sky as dark as the packs
 * paint one in rain, since they brighten the whole picture afterwards.
 * {@link dev.overflight.fabric.mixin.GlStateManagerMixin} keeps Iris's own blending out of the first.
 */
public final class SkyShade {
	private static final int ZERO = 0;
	private static final int ONE = 1;
	private static final int SRC_ALPHA = 0x0302;
	private static final int ONE_MINUS_SRC_ALPHA = 0x0303;

	/** Whether the mixin is there; without it the first drawing would add light too. */
	private static boolean hooked;
	/** Whether the last blending asked for was the one that takes light away. */
	private static boolean shading;

	private SkyShade() {}

	/** Whether that is how to draw what is not brighter than the sky. */
	static boolean needed() {
		return hooked && ShaderPacks.inUse()
				&& ShaderPacks.skyProgram() == ShaderPacks.SkyProgram.EYES;
	}

	/**
	 * Told of every blending asked for. While ours is set, the next to ask for the
	 * one that adds light is Iris, starting the pack's program for it.
	 *
	 * @return whether to leave the blending as it is
	 */
	public static boolean holds(int sourceColour, int destinationColour, int sourceAlpha, int destinationAlpha) {
		hooked = true;
		if (shading && sourceColour == SRC_ALPHA && destinationColour == ONE
				&& sourceAlpha == ZERO && destinationAlpha == ONE) {
			return true;
		}
		shading = sourceColour == ZERO && destinationColour == ONE_MINUS_SRC_ALPHA
				&& sourceAlpha == ZERO && destinationAlpha == ONE;
		return false;
	}
}
