package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.render.WorldRenderer;

import dev.overflight.fabric175.SkyHook;

/** Draws the trails at the end of the sky pass, so that the clouds drawn after it cover them. */
@Mixin(WorldRenderer.class)
public class WorldRendererMixin {

    @Inject(method = "renderSky", at = @At("TAIL"))
    private void overflight$drawSky(float partialTicks, CallbackInfo ci) {
        SkyHook.onSkyEnd(partialTicks);
    }
}
