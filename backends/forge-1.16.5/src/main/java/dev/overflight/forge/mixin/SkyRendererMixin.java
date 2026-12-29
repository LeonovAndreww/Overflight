package dev.overflight.forge.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.util.math.vector.Matrix4f;
import dev.overflight.forge.OverflightClient;
import dev.overflight.forge.SkyDraw;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.WorldRenderer;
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
@Mixin(WorldRenderer.class)
abstract class SkyRendererMixin {

	/** The start of the frame's world render: read the sky once, here. */
	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void overflight$extract(com.mojang.blaze3d.matrix.MatrixStack poseStack, float partialTick,
			long finishNanoTime, boolean renderBlockOutline, ActiveRenderInfo camera,
			net.minecraft.client.renderer.GameRenderer gameRenderer,
			net.minecraft.client.renderer.LightTexture lightTexture, Matrix4f projectionMatrix,
			CallbackInfo info) {
		dev.overflight.forge.SkyRenderer renderer = OverflightClient.renderer();
		net.minecraft.client.world.ClientWorld level = net.minecraft.client.Minecraft.getInstance().level;
		if (renderer != null && level != null) {
			renderer.extract(level, camera, partialTick);
		}
	}

	@Inject(method = "renderSky", at = @At("TAIL"))
	private void overflight$drawTrails(com.mojang.blaze3d.matrix.MatrixStack poseStack, float partialTick,
			CallbackInfo info) {
		dev.overflight.forge.SkyRenderer renderer = OverflightClient.renderer();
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
