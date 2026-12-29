package dev.overflight.fabric;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Takes light out of the sky under a shader pack, for what is darker than the
 * sky: smoke, and an aircraft against the light. See the 26.2 copy for how.
 *
 * What differs is that there are two kinds of Iris for 26.3. The one before 1.12
 * sets its own blending as in 26.2, and {@link dev.overflight.fabric.mixin.GlStateManagerMixin}
 * keeps it out. From 1.12 on it gives the blending to the pipeline it makes of
 * ours, and {@link dev.overflight.fabric.mixin.IrisPipelineStateMixin} puts the
 * right one there.
 */
public final class SkyShade {
	private static final int ZERO = 0;
	private static final int ONE = 1;
	private static final int SRC_ALPHA = 0x0302;
	private static final int ONE_MINUS_SRC_ALPHA = 0x0303;

	private static final boolean IRIS_MAKES_PIPELINES = exists("net.irisshaders.iris.backend.PipelineState");

	/** Whether the mixin for this Iris is there; without it the first drawing would add light too. */
	private static volatile boolean hooked;
	/** Set if this Iris turns out to have some other kind of blending mode. */
	private static volatile boolean failed;
	/** Whether the last blending asked for was the one that takes light away. */
	private static boolean shading;

	private SkyShade() {}

	/** Whether that is how to draw what is not brighter than the sky. */
	static boolean needed() {
		return hooked && !failed && ShaderPacks.inUse()
				&& ShaderPacks.skyProgram() == ShaderPacks.SkyProgram.EYES;
	}

	/**
	 * Told of every blending asked for. While ours is set, the next to ask for the
	 * one that adds light is Iris, starting the pack's program for it.
	 *
	 * @return whether to leave the blending as it is
	 */
	public static boolean holds(int sourceColour, int destinationColour, int sourceAlpha, int destinationAlpha) {
		if (IRIS_MAKES_PIPELINES) {
			return false;
		}
		hooked = true;
		if (shading && sourceColour == SRC_ALPHA && destinationColour == ONE
				&& sourceAlpha == ZERO && destinationAlpha == ONE) {
			return true;
		}
		shading = sourceColour == ZERO && destinationColour == ONE_MINUS_SRC_ALPHA
				&& sourceAlpha == ZERO && destinationAlpha == ONE;
		return false;
	}

	/**
	 * The blending for each target of a pipeline that Iris makes of one of the game's.
	 *
	 * @param pipeline the game's, or null if it has none
	 * @param modes    Iris's own blending modes, null for a target without blending
	 */
	public static List<?> blending(RenderPipeline pipeline, List<?> modes) {
		if (pipeline == null || !pipeline.getLocation().getNamespace().equals(OverflightClient.MOD_ID)
				|| !pipeline.getLocation().getPath().contains("shade")) {
			hooked = true;
			return modes;
		}
		try {
			List<Object> shade = new ArrayList<>(modes.size());
			for (Object mode : modes) {
				if (mode == null) {
					shade.add(null);
					continue;
				}
				Constructor<?> constructor = mode.getClass()
						.getDeclaredConstructor(int.class, int.class, int.class, int.class);
				shade.add(constructor.newInstance(ZERO, ONE_MINUS_SRC_ALPHA, ZERO, ONE));
			}
			return Collections.unmodifiableList(shade);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// The pipeline will add light, so it is not drawn with again.
			failed = true;
			return modes;
		}
	}

	private static boolean exists(String name) {
		try {
			Class.forName(name, false, SkyShade.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException | LinkageError e) {
			return false;
		}
	}
}
