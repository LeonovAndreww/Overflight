package dev.overflight.fabric;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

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
 * Iris holds its blending from the moment the program is chosen, so this one is
 * set past the game, right before the vertices go out.
 */
final class SkyShade {
	private static final int[] FACTORS = {GL14.GL_BLEND_SRC_RGB, GL14.GL_BLEND_DST_RGB,
			GL14.GL_BLEND_SRC_ALPHA, GL14.GL_BLEND_DST_ALPHA};
	private static final int[] before = new int[FACTORS.length];

	private SkyShade() {}

	/** Whether that is how to draw what is not brighter than the sky. */
	static boolean needed() {
		return ShaderPacks.inUse();
	}

	static void begin() {
		for (int i = 0; i < FACTORS.length; i++) {
			before[i] = GL11.glGetInteger(FACTORS[i]);
		}
		GL14.glBlendFuncSeparate(GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
	}

	/** Puts back what the game and Iris believe is set. */
	static void end() {
		GL14.glBlendFuncSeparate(before[0], before[1], before[2], before[3]);
	}
}
