package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.PlayerManager;

import dev.overflight.fabric175.AirspaceServer;

/** A player has logged in, and has been sent the world and its time: they get the aircraft already in the sky. */
@Mixin(PlayerManager.class)
public class PlayerManagerMixin {

    @Inject(method = "onPlayerConnect", at = @At("TAIL"))
    private void overflight$replay(ClientConnection connection, ServerPlayerEntity player, CallbackInfo ci) {
        AirspaceServer.onPlayerJoined(player);
    }
}
