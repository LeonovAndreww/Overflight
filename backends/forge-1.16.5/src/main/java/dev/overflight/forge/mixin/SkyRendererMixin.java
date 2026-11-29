package dev.overflight.forge.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Matrix4f;
import dev.overflight.forge.OverflightClient;
import dev.overflight.forge.SkyDraw;
import net.minecraft.client.Camera;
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

	/** The start of the frame's world render: read the sky once, here. */
	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void overflight$extract(com.mojang.blaze3d.vertex.PoseStack poseStack, float partialTick,
			long finishNanoTime, boolean renderBlockOutline, Camera camera,
			net.minecraft.client.renderer.GameRenderer gameRenderer,
			net.minecraft.client.renderer.LightTexture lightTexture, Matrix4f projectionMatrix,
			CallbackInfo info) {
		dev.overflight.forge.SkyRenderer renderer = OverflightClient.renderer();
		net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		if (renderer != null && level != null) {
			renderer.extract(level, camera, partialTick);
		}
	}

	@Inject(method = "renderSky", at = @At("TAIL"))
	private void overflight$drawTrails(com.mojang.blaze3d.vertex.PoseStack poseStack, float partialTick,
			CallbackInfo info) {
		dev.overflight.forge.SkyRenderer renderer = OverflightClient.renderer();
		if (renderer == null) {
			return;
		}
		RenderSystem.pushMatrix();
		RenderSystem.multMatrix(poseStack.last().pose());
		try {
			renderer.drawSky((mesh, texture) -> SkyDraw.draw(mesh, texture));
		} finally {
			RenderSystem.popMatrix();
		}
	}
}
