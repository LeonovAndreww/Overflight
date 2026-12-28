package dev.overflight.neoforge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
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

	/** The start of the format the eyes shader reads, which is all of it that it uses. */
	private static final VertexFormat POSITION_COLOR_TEX = VertexFormat.builder()
			.add("Position", VertexFormatElement.POSITION)
			.add("Color", VertexFormatElement.COLOR)
			.add("UV0", VertexFormatElement.UV0)
			.build();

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
		BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
				pack ? DefaultVertexFormat.POSITION_TEX_COLOR : POSITION_COLOR_TEX);
		SkyRenderer.emitSky(mesh, builder);
		MeshData data = builder.build();
		if (data != null) {
			BufferUploader.drawWithShader(data);
		}
		RenderSystem.setShaderFogStart(fogStart);
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
	}
}
