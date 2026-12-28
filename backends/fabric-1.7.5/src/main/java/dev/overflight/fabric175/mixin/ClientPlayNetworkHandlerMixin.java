package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;

import dev.overflight.fabric175.AirspaceClient;
import dev.overflight.fabric175.AirspaceMessage;

/** Picks the mod's channel out of the server's custom payloads. */
@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {

    @Inject(method = "onCustomPayload", at = @At("HEAD"), cancellable = true)
    private void overflight$payload(CustomPayloadS2CPacket packet, CallbackInfo ci) {
        if (AirspaceMessage.CHANNEL.equals(packet.getChannel())) {
            AirspaceClient.receive(packet.getPayload());
            ci.cancel();
        }
    }
}
