package dev.overflight.neoforge;

import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import dev.overflight.core.render.MeshBuffer;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.resources.ResourceLocation;

/**
 * Where the trails join the game's renderer, for 1.21.1.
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
		NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> renderer.manualTraffic().clear());
		NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
			if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
				draw(renderer);
			}
		});
	}

	private static void draw(SkyRenderer renderer) {
		if (renderer.drawsInSky()) {
			return;
		}
		// The vertices are camera-relative, and the game has the camera's rotation on
		// the model-view stack from the entities to the weather.
		drawMesh(renderer.readyAircraft(), SkyRenderer.AIRCRAFT_TEXTURE, SkyRenderer.Contrast.SOLID);
		drawMesh(renderer.readySmoke(), SkyRenderer.TRAIL_TEXTURE, SkyRenderer.Contrast.DARKER);
		drawMesh(renderer.readySmokePuffs(), SkyRenderer.PUFF_TEXTURE, SkyRenderer.Contrast.DARKER);
		drawMesh(renderer.readyTrails(), SkyRenderer.TRAIL_TEXTURE, SkyRenderer.Contrast.LIGHTER);
		drawMesh(renderer.readyPuffs(), SkyRenderer.PUFF_TEXTURE, SkyRenderer.Contrast.LIGHTER);
	}

	private static void drawMesh(MeshBuffer mesh, ResourceLocation texture, SkyRenderer.Contrast contrast) {
		SkyDraw.draw(mesh, texture, contrast, true);
	}
}
