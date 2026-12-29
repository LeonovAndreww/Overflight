package dev.overflight.fabric.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.overflight.fabric.OverflightClient;
import dev.overflight.fabric.SkyDraw;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the trails with the sky, at the very end of the game's sky rendering,
 * so that whatever is drawn over the sun is drawn over them too.
 *
 * The 1.16.5 form: fixed-function pipeline, the camera's rotation is in the pose
 * stack passed in, and goes on the GL matrix stack for the length of the draw.
 */
@Mixin(LevelRenderer.class)
abstract class SkyRendererMixin {

	@Inject(method = "renderSky", at = @At("TAIL"))
	private void overflight$drawTrails(com.mojang.blaze3d.vertex.PoseStack poseStack, float partialTick,
			CallbackInfo info) {
		dev.overflight.fabric.SkyRenderer renderer = OverflightClient.renderer();
		if (renderer == null) {
			return;
		}
		RenderSystem.pushMatrix();
		RenderSystem.multMatrix(poseStack.last().pose());
		try {
			renderer.drawSky((mesh, texture, contrast) -> SkyDraw.draw(mesh, texture, contrast, false));
		} finally {
			RenderSystem.popMatrix();
		}
	}
}
