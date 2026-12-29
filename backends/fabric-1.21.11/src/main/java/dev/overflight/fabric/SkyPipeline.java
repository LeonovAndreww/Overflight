package dev.overflight.fabric;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * The 1.21.11 form of the 26.2 pipeline: see that copy for why no vanilla
 * entity type can draw a contrail, and why culling is off.
 *
 * Two things differ. The pipeline builder is the older one, which sets depth
 * and blending through separate calls rather than state objects. And depth is
 * not reversed yet, so "nearer or equal" is LEQUAL rather than GREATER.
 * Samplers, vertex format and topology all come from the entity snippet.
 */
final class SkyPipeline {

	/** How a variant treats the depth buffer. */
	enum Depth {
		/** No depth test at all: nothing can hide a trail. */
		OFF,
		/** Test but do not write, so terrain hides a trail and trails blend freely. */
		TEST,
		/** Test and write, as every vanilla entity type does. */
		WRITE,
	}

	/** Takes away the share of the sky a mesh covers; see {@link SkyShade}. */
	private static final BlendFunction SHADE = new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_ALPHA,
			SourceFactor.ZERO, DestFactor.ONE);

	private static final Map<String, RenderType> TYPES = new HashMap<>();
	private static final Map<Depth, RenderPipeline> SHADES = new HashMap<>();

	/** Built on first use; see {@link #register()}. */
	private static final class Built {
		static final Map<Depth, RenderPipeline> PIPELINES = new HashMap<>();

		static {
			for (Depth depth : Depth.values()) {
				PIPELINES.put(depth, build(depth, "contrail", BlendFunction.TRANSLUCENT));
			}
		}
	}

	private static final RenderPipeline[] SKIES =
			new RenderPipeline[ShaderPacks.SkyProgram.values().length];
	private static RenderPipeline skyShade;
	private static final Map<String, RenderType> SKY_TYPES = new HashMap<>();

	/**
	 * The pipeline the sky phase draws through: the sun's own, the game's
	 * position-texture-colour shader, with ordinary blending and no depth at
	 * all, since nothing has been drawn yet that a trail could be behind.
	 * One for each program a shader pack may draw it with; see
	 * {@link ShaderPacks.SkyProgram}.
	 */
	static RenderPipeline sky() {
		ShaderPacks.SkyProgram program = ShaderPacks.skyProgram();
		RenderPipeline sky = SKIES[program.ordinal()];
		if (sky == null) {
			sky = buildSky(program.id, BlendFunction.TRANSLUCENT, program);
			SKIES[program.ordinal()] = sky;
		}
		return sky;
	}

	/** The one that takes light out of the sky under a shader pack; see {@link SkyShade}. */
	static RenderPipeline skyShade() {
		if (skyShade == null) {
			skyShade = buildSky("shade", SHADE, ShaderPacks.SkyProgram.EYES);
		}
		return skyShade;
	}

	private static RenderPipeline buildSky(String name, BlendFunction blend, ShaderPacks.SkyProgram program) {
		RenderPipeline sky = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath(OverflightClient.MOD_ID, "pipeline/contrail_sky_" + name))
				.withVertexShader("core/position_tex_color")
				.withFragmentShader("core/position_tex_color")
				.withSampler("Sampler0")
				.withBlend(blend)
				.withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
				.withCull(false)
				.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
				.withDepthWrite(false)
				.build());
		ShaderPacks.assignSkyProgram(sky, program);
		return sky;
	}

	/** The sky-phase render type for one texture. */
	static RenderType skyType(Identifier texture, boolean shade) {
		String key = (shade ? "shade" : ShaderPacks.skyProgram().id) + ' ' + texture;
		RenderType cached = SKY_TYPES.get(key);
		if (cached == null) {
			cached = RenderType.create("overflight_sky " + key,
					RenderSetup.builder(shade ? skyShade() : sky()).withTexture("Sampler0", texture).createRenderSetup());
			SKY_TYPES.put(key, cached);
		}
		return cached;
	}

	private SkyPipeline() {}

	/**
	 * Does nothing in this version, on purpose. In 26.3 a pipeline registered at
	 * startup is one the game requires, and a shader failing there stops the
	 * whole game loading; 26.3 can mark them optional, and does. This version
	 * has no such mark, so its pipelines stay registered on first use, which is
	 * how they have always been run.
	 */
	static void register() {}

	private static RenderPipeline build(Depth depth, String name, BlendFunction blend) {
		Identifier shader = Identifier.fromNamespaceAndPath(
				OverflightClient.MOD_ID, "core/contrail");

		RenderPipeline.Builder builder =
				RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
						.withLocation(Identifier.fromNamespaceAndPath(OverflightClient.MOD_ID,
								"pipeline/" + name + "_" + depth.name().toLowerCase()))
						.withVertexShader(shader)
						.withFragmentShader(shader)
						.withBlend(blend)
						// Both sides, for the reason given in the 26.2 copy.
						.withCull(false);

		switch (depth) {
			case OFF:
				builder.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
						.withDepthWrite(false);
				break;
			case TEST:
				builder.withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
						.withDepthWrite(false);
				break;
			case WRITE:
			default:
				builder.withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
						.withDepthWrite(true);
				break;
		}
		RenderPipeline pipeline = RenderPipelines.register(builder.build());
		packDraws = ShaderPacks.assignSkyProgram(pipeline, ShaderPacks.SkyProgram.EYES);
		return pipeline;
	}

	/** Whether Iris took the pipelines and draws them with a program of the pack. */
	private static volatile boolean packDraws;

	/**
	 * Whether these pipelines can draw the trails under a shader pack. The pack
	 * paints over one that Iris was not given a program for.
	 */
	static boolean drawsUnderPack() {
		return !Built.PIPELINES.isEmpty() && packDraws;
	}

	/** The render type for one texture, cached as in the 26.2 copy. */
	static RenderType of(Identifier texture, Depth depth) {
		return of(texture, depth, false);
	}

	/** The same, but taking light out of the sky under a shader pack; see {@link SkyShade}. */
	static RenderType shade(Identifier texture, Depth depth) {
		return of(texture, depth, true);
	}

	private static RenderType of(Identifier texture, Depth depth, boolean shade) {
		String key = (shade ? "shade " : "") + depth.name() + ' ' + texture;
		RenderType cached = TYPES.get(key);
		if (cached != null) {
			return cached;
		}
		RenderType type = RenderType.create("overflight_contrail_" + key,
				RenderSetup.builder(shade
						? SHADES.computeIfAbsent(depth, d -> build(d, "contrail_shade", SHADE))
						: Built.PIPELINES.get(depth))
						.withTexture("Sampler0", texture)
						.useLightmap()
						// Back to front, since one trail can lie behind another.
						.sortOnUpload()
						.createRenderSetup());
		TYPES.put(key, type);
		return type;
	}
}
