package dev.overflight.fabric;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The pipeline the trails are drawn through after the world.
 *
 * No vanilla entity type can draw a contrail. They all run core/entity, which
 * applies fog unconditionally, discards fragments fainter than ALPHA_CUTOUT, and
 * shades by normal unless the pipeline carries NO_CARDINAL_LIGHTING. A trail
 * wants none of the three: fog paints it the colour of the sky it is meant to
 * stand against, the cutout eats the soft edge it is mostly made of, and the
 * shading floors it at 0.4 grey.
 *
 * So this runs a copy of core/entity with exactly those three removed, built on
 * the entity snippet so that everything else about it -- vertex format, the
 * texture and lightmap bind group -- matches the types that are known to draw.
 *
 * What made this take several attempts is the culling, below. Every vanilla type
 * that drew our geometry turns it off; the eyes type and two earlier versions of
 * this pipeline left it on, and those three are the only things that have drawn
 * nothing at all.
 */
final class SkyPipeline {

	/** How a variant treats the depth buffer. */
	enum Depth {
		/** No depth state at all: nothing can hide a trail. */
		OFF,
		/** Test but do not write, so terrain hides a trail and trails blend freely. */
		TEST,
		/** Test and write, as every vanilla entity type does. */
		WRITE,
	}

	private static final Map<Depth, RenderPipeline> PIPELINES = new HashMap<>();
	/** Takes away the share of the sky a mesh covers; see {@link SkyShade}. */
	private static final BlendFunction SHADE = new BlendFunction(BlendFactor.ZERO, BlendFactor.ONE_MINUS_SRC_ALPHA,
			BlendFactor.ZERO, BlendFactor.ONE);

	private static final Map<String, RenderType> TYPES = new HashMap<>();
	private static final Map<Depth, RenderPipeline> SHADES = new HashMap<>();

	static {
		for (Depth depth : Depth.values()) {
			PIPELINES.put(depth, build(depth, "contrail", BlendFunction.TRANSLUCENT));
		}
	}

	private SkyPipeline() {}

	/**
	 * Registers the pipelines, which happens when this class loads. Called at
	 * startup so that the game compiles their shaders with its own, before the
	 * first resource load: a broken shader then shows in the log straight away,
	 * and the first frame with a trail in it does not stall compiling one.
	 * Safe here because they are registered as optional; see build().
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
						.withColorTargetState(new ColorTargetState(blend))
						.withPrimitiveTopology(PrimitiveTopology.QUADS)
						// Draw both sides. Every vanilla translucent entity type
						// turns culling off, and the ones that leave it on are
						// exactly the ones that drew nothing here: our quads face
						// the camera but are wound the other way round, so with
						// culling on every one of them is discarded. A contrail is
						// seen from both sides in any case.
						.withCull(false);

		switch (depth) {
			case OFF:
				builder.withDepthStencilState(Optional.empty());
				break;
			case TEST:
				// Reverse depth, so "greater or equal" means "nearer or equal".
				builder.withDepthStencilState(
						new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false));
				break;
			case WRITE:
			default:
				builder.withDepthStencilState(DepthStencilState.DEFAULT);
				break;
		}
		// Optional, so that a shader failing to compile on some driver costs the
		// trails rather than stopping the game from loading.
		RenderPipeline pipeline = RenderPipelines.registerOptional(builder.build());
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
		return packDraws;
	}

	private static final RenderPipeline[] SKIES =
			new RenderPipeline[ShaderPacks.SkyProgram.values().length];
	private static RenderPipeline skyShade;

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
		RenderPipeline sky = RenderPipelines.registerOptional(RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
				.withBindGroupLayout(BindGroupLayouts.PROJECTION)
				.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
				.withLocation(Identifier.fromNamespaceAndPath(OverflightClient.MOD_ID, "pipeline/contrail_sky_" + name))
				.withVertexShader("core/position_tex_color")
				.withFragmentShader("core/position_tex_color")
				.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
				.withColorTargetState(new ColorTargetState(blend))
				.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
				.withPrimitiveTopology(PrimitiveTopology.QUADS)
				.withCull(false)
				.withDepthStencilState(Optional.empty())
				.build());
		ShaderPacks.assignSkyProgram(sky, program);
		return sky;
	}

	/**
	 * The render type for one texture.
	 *
	 * Cached, because the renderer groups geometry by render type and a fresh
	 * object every frame is a fresh group every frame. Vanilla memoises its own
	 * accessors for the same reason.
	 */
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
						: PIPELINES.get(depth))
						.withTexture("Sampler0", texture)
						.useLightmap()
						// Back to front, since one trail can lie behind another.
						.sortOnUpload()
						.createRenderSetup());
		TYPES.put(key, type);
		return type;
	}
}
