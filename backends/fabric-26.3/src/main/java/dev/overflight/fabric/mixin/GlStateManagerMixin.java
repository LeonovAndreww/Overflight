package dev.overflight.fabric.mixin;

import com.mojang.renderpearl.backend.opengl.GlStateManager;
import dev.overflight.fabric.SkyShade;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds the blending still while the sky is darkened; see {@link SkyShade}. */
@Mixin(value = GlStateManager.class, remap = false)
abstract class GlStateManagerMixin {

	@Inject(method = "_blendFuncSeparate", at = @At("HEAD"), cancellable = true)
	private static void overflight$holdBlending(int sourceColour, int destinationColour, int sourceAlpha,
			int destinationAlpha, CallbackInfo info) {
		if (SkyShade.holds(sourceColour, destinationColour, sourceAlpha, destinationAlpha)) {
			info.cancel();
		}
	}
}
