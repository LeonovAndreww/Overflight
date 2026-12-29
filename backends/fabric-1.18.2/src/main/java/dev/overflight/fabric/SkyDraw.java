package dev.overflight.fabric;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Matrix4f;
import dev.overflight.core.render.MeshBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;

import java.nio.FloatBuffer;

/**
 * Draws finished sky geometry during the game's sky rendering: ordinary
 * blending, no depth. The caller has already put the camera's rotation on the
 * model-view stack, since the vertices are camera-relative.
 *
 * The game's own position-texture-colour shader throws away everything under a
 * tenth opaque, which is most of an old trail, all of one at night, and enough
 * of a thin one to break it into dashes. The shader for glowing eyes is the
 * same without that, apart from its fog. Under a shader pack it is the pack's own
 * program for eyes, the one that takes colour and opacity as they come: the sky's
 * is written for the sun and the moon, and turned the trails to fire or to soot.
 */
public final class SkyDraw {

	private SkyDraw() {}

	/**
	 * @param contrast how it stands against the sky
	 * @param depthTest whether terrain in front hides the mesh (the non-sky path)
	 */
	public static void draw(MeshBuffer mesh, ResourceLocation texture, SkyRenderer.Contrast contrast, boolean depthTest) {
		if (mesh == null || mesh.quadCount() == 0) {
			return;
		}
		if (ShaderPacks.photon() && drawToSkyBuffer(mesh, texture)) {
			return;
		}
		boolean shade = contrast != SkyRenderer.Contrast.LIGHTER && SkyShade.needed();
		if (shade) {
			drawOnce(mesh, texture, depthTest, true);
		}
		if (!shade || contrast != SkyRenderer.Contrast.DARKER) {
			drawOnce(mesh, texture, depthTest, false);
		}
	}

	/** Photon's way; see {@link SkyBuffer}. */
	private static boolean drawToSkyBuffer(MeshBuffer mesh, ResourceLocation texture) {
		int image = Minecraft.getInstance().getTextureManager().getTexture(texture).getId();
		return SkyBuffer.draw(mesh, image, columns(RenderSystem.getModelViewMatrix()),
				columns(RenderSystem.getProjectionMatrix()));
	}

	private static float[] columns(Matrix4f matrix) {
		FloatBuffer buffer = FloatBuffer.allocate(16);
		matrix.store(buffer);
		return buffer.array();
	}

	/** @param shade whether to take light out of the sky rather than draw the mesh; see {@link SkyShade} */
	private static void drawOnce(MeshBuffer mesh, ResourceLocation texture, boolean depthTest, boolean shade) {
		boolean pack = ShaderPacks.inUse();
		if (GameRenderer.getRendertypeEyesShader() == null) {
			// A client told to join a server at once can be in the world before the shaders are loaded.
			return;
		}
		float fogStart = RenderSystem.getShaderFogStart();
		RenderSystem.setShader(GameRenderer::getRendertypeEyesShader);
		RenderSystem.setShaderFogStart(Float.MAX_VALUE);
		// The game leaves the sky with the colour of the ground below the horizon set, which would all but black out
		// the trails; from 1.19 on it leaves white.
		float[] tint = RenderSystem.getShaderColor().clone();
		RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
		RenderSystem.setShaderTexture(0, texture);
		RenderSystem.enableBlend();
		if (shade) {
			RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
					GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
		} else if (pack) {
			// Packs add this program's light to the picture, and most versions of Iris see to it. Not all do.
			RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
					GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
		} else {
			RenderSystem.defaultBlendFunc();
		}
		if (depthTest) {
			RenderSystem.enableDepthTest();
		} else {
			RenderSystem.disableDepthTest();
		}
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferBuilder builder = Tesselator.getInstance().getBuilder();
		if (pack) {
			builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
			SkyRenderer.emit(mesh, new PoseStack().last(), builder, false);
		} else {
			builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
			emitColourFirst(mesh, builder);
		}
		builder.end();
		BufferUploader.end(builder);
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShaderFogStart(fogStart);
		RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
	}

	private static void emitColourFirst(MeshBuffer mesh, BufferBuilder builder) {
		float[] positions = mesh.positions();
		float[] uvs = mesh.uvs();
		float[] colours = mesh.colours();
		for (int v = 0; v < mesh.vertexCount(); v++) {
			int p = v * 3;
			int t = v * 2;
			int c = v * 4;
			builder.vertex(positions[p], positions[p + 1], positions[p + 2])
					.color(colours[c], colours[c + 1], colours[c + 2], colours[c + 3])
					.uv(uvs[t], uvs[t + 1])
					.endVertex();
		}
	}
}
