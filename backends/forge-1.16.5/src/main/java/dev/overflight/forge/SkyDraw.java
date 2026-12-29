package dev.overflight.forge;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;
import dev.overflight.core.render.MeshBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;

/**
 * Draws finished sky geometry during the game's sky rendering, the way 1.19.4
 * draws its own sun: the position-texture-colour shader, ordinary blending, no
 * depth. The caller has already put the camera's rotation on the model-view
 * stack, since the vertices are camera-relative.
 *
 * A shader pack picks its program by what the game says it is drawing. In the
 * sky that is the one for the sun and the moon, which does not draw trails at all
 * in some packs, so the trails are announced as eyes that glow in the dark: that
 * program takes colour and opacity as they come.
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
		float[] modelView = new float[16];
		float[] projection = new float[16];
		GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, modelView);
		GL11.glGetFloatv(GL11.GL_PROJECTION_MATRIX, projection);
		TextureManager textures = Minecraft.getInstance().getTextureManager();
		textures.bind(texture);
		return SkyBuffer.draw(mesh, textures.getTexture(texture).getId(), modelView, projection);
	}

	/** @param shade whether to take light out of the sky rather than draw the mesh; see {@link SkyShade} */
	private static void drawOnce(MeshBuffer mesh, ResourceLocation texture, boolean depthTest, boolean shade) {
		RenderType eyes = ShaderPacks.inUse() ? RenderType.eyes(texture) : null;
		if (eyes != null) {
			eyes.setupRenderState();
		}
		RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		Minecraft.getInstance().getTextureManager().bind(texture);
		RenderSystem.enableTexture();
		// The fixed-function state the sky pass leaves behind is not ours to rely on.
		RenderSystem.disableAlphaTest();
		RenderSystem.disableFog();
		RenderSystem.disableLighting();
		RenderSystem.color4f(1.0f, 1.0f, 1.0f, 1.0f);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		if (depthTest) {
			RenderSystem.enableDepthTest();
		} else {
			RenderSystem.disableDepthTest();
		}
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferBuilder builder = Tessellator.getInstance().getBuilder();
		builder.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
		SkyRenderer.emitSky(mesh, builder);
		builder.end();
		if (shade) {
			SkyShade.begin();
		}
		WorldVertexBufferUploader.end(builder);
		if (shade) {
			SkyShade.end();
		}
		if (eyes != null) {
			eyes.clearRenderState();
		}
		RenderSystem.enableCull();
		RenderSystem.enableAlphaTest();
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
	}
}
