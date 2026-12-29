package dev.overflight.fabric;

import dev.overflight.core.render.MeshBuffer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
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
		WorldRenderEvents.START.register(context -> renderer.extract(context.world(),
				context.camera(), context.tickCounter().getGameTimeDeltaPartialTick(false)));
		WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> draw(renderer));
	}

	private static void draw(SkyRenderer renderer) {
		if (renderer.drawsInSky()) {
			return;
		}
		// The vertices are camera-relative, and the game has the camera's rotation on
		// the model-view stack from the entities to the weather.
		drawMesh(renderer.readyAircraft(), SkyRenderer.AIRCRAFT_TEXTURE);
		drawMesh(renderer.readyTrails(), SkyRenderer.TRAIL_TEXTURE);
		drawMesh(renderer.readyPuffs(), SkyRenderer.PUFF_TEXTURE);
	}

	private static void drawMesh(MeshBuffer mesh, ResourceLocation texture) {
		SkyDraw.draw(mesh, texture, true);
	}
}
