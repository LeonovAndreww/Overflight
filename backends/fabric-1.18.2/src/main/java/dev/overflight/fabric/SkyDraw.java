package dev.overflight.fabric;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.overflight.core.render.MeshBuffer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws finished sky geometry during the game's sky rendering: ordinary
 * blending, no depth. The caller has already put the camera's rotation on the
 * model-view stack, since the vertices are camera-relative.
 *
 * The game's own position-texture-colour shader throws away everything under a
 * tenth opaque, which is most of an old trail, all of one at night, and enough
 * of a thin one to break it into dashes. The shader for glowing eyes is the
 * same without that, apart from its fog. A shader pack replaces both, and has no
 * such limit in the sky, so under one the usual shader stays.
 */
public final class SkyDraw {

	private SkyDraw() {}

	public static void draw(MeshBuffer mesh, ResourceLocation texture) {
		draw(mesh, texture, false);
	}

	/** @param depthTest whether terrain in front hides the mesh (the non-sky path) */
	public static void draw(MeshBuffer mesh, ResourceLocation texture, boolean depthTest) {
		if (mesh == null || mesh.quadCount() == 0) {
			return;
		}
		boolean pack = ShaderPacks.inUse();
		if (!pack && GameRenderer.getRendertypeEyesShader() == null) {
			// A client told to join a server at once can be in the world before the shaders are loaded.
			return;
		}
		float fogStart = RenderSystem.getShaderFogStart();
		if (pack) {
			RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		} else {
			RenderSystem.setShader(GameRenderer::getRendertypeEyesShader);
			RenderSystem.setShaderFogStart(Float.MAX_VALUE);
		}
		// The game leaves the sky with the colour of the ground below the horizon set, which would all but black out
		// the trails; from 1.19 on it leaves white.
		float[] tint = RenderSystem.getShaderColor().clone();
		RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
		RenderSystem.setShaderTexture(0, texture);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		if (depthTest) {
			RenderSystem.enableDepthTest();
		} else {
			RenderSystem.disableDepthTest();
		}
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferBuilder builder = Tesselator.getInstance().getBuilder();
		if (pack) {
			builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
			SkyRenderer.emitSky(mesh, builder);
		} else {
			builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
			emitColourFirst(mesh, builder);
		}
		builder.end();
		BufferUploader.end(builder);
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
