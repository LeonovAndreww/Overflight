package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.entity.player.ControllablePlayerEntity;

import dev.overflight.fabric175.OverflightCommand;

/**
 * 1.7.5 has no client commands: /overflight typed into chat is caught here, on its way to the server, and run on the
 * client instead. Everything else goes on as before.
 */
@Mixin(ControllablePlayerEntity.class)
public class ChatMixin {

    @Inject(method = "method_1262", at = @At("HEAD"), cancellable = true)
    private void overflight$command(String message, CallbackInfo ci) {
        if (OverflightCommand.run(message)) {
            ci.cancel();
        }
    }
}
