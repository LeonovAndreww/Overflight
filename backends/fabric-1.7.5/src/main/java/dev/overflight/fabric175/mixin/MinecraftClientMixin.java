package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.MinecraftClient;

import dev.overflight.fabric175.Overflight175;

/** The client tick; 1.7.5 has no Fabric API to hand out tick events. */
@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void overflight$tick(CallbackInfo ci) {
        Overflight175.onClientTick((MinecraftClient) (Object) this);
    }
}
