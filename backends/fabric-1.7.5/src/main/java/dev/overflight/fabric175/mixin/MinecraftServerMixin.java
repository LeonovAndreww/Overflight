package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.MinecraftServer;

import dev.overflight.fabric175.AirspaceServer;

/** The end of a tick of the worlds; a paused singleplayer game does not get here. */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void overflight$afterTick(CallbackInfo ci) {
        AirspaceServer.onServerTick();
    }
}
