package dev.overflight.fabric.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.overflight.fabric.SkyShade;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Lets our pipeline that darkens the sky keep its blending under Iris 1.12 and
 * later; see {@link SkyShade}. In a configuration of its own that is not
 * required, because this is Iris's own class and may change with any release.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.backend.PipelineState", remap = false)
abstract class IrisPipelineStateMixin {

	@Shadow
	public abstract RenderPipeline vanillaPipeline();

	@Inject(method = "blendModes", at = @At("RETURN"), cancellable = true)
	private void overflight$shade(CallbackInfoReturnable<List<?>> info) {
		info.setReturnValue(SkyShade.blending(vanillaPipeline(), info.getReturnValue()));
	}
}
