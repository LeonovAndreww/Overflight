package dev.overflight.forge;

import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.overflight.core.render.MeshBuffer;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraft.util.ResourceLocation;

/**
 * Where the trails join the game's renderer, for Forge 1.16.5.
 *
 * Extraction and drawing both happen on the render thread here, so there is no
 * split to speak of: the world is read at the start of the frame's world
 * render and the mesh is written during the translucent pass, unless the sky
 * hook has already drawn it.
 */
final class SkyRenderHooks {

	private SkyRenderHooks() {}

	static void register(SkyRenderer renderer) {
		// Extraction happens at the head of the level renderer (see the mixin);
		// only the fallback draw is an event.
		// Hand-placed flights belong to the world they were made in.
		MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggedOutEvent event) -> renderer.manualTraffic().clear());
		MinecraftForge.EVENT_BUS.addListener((RenderWorldLastEvent event) -> draw(renderer, event));
	}

	private static void draw(SkyRenderer renderer, RenderWorldLastEvent event) {
		if (renderer.drawsInSky()) {
			return;
		}
		// The vertices are camera-relative, so the camera's rotation goes on the
		// model-view stack for the length of the draw, as in the sky hook.
		RenderSystem.pushMatrix();
		RenderSystem.multMatrix(event.getMatrixStack().last().pose());
		try {
			drawMesh(renderer.readyAircraft(), SkyRenderer.AIRCRAFT_TEXTURE, SkyRenderer.Contrast.SOLID);
			drawMesh(renderer.readySmoke(), SkyRenderer.TRAIL_TEXTURE, SkyRenderer.Contrast.DARKER);
			drawMesh(renderer.readySmokePuffs(), SkyRenderer.PUFF_TEXTURE, SkyRenderer.Contrast.DARKER);
			drawMesh(renderer.readyTrails(), SkyRenderer.TRAIL_TEXTURE, SkyRenderer.Contrast.LIGHTER);
			drawMesh(renderer.readyPuffs(), SkyRenderer.PUFF_TEXTURE, SkyRenderer.Contrast.LIGHTER);
		} finally {
			RenderSystem.popMatrix();
		}
	}

	private static void drawMesh(MeshBuffer mesh, ResourceLocation texture, SkyRenderer.Contrast contrast) {
		SkyDraw.draw(mesh, texture, contrast, true);
	}
}
