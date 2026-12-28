package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.CommandRegistry;

import dev.overflight.fabric175.AirspaceCommand;
import dev.overflight.fabric175.AirspaceServer;

/** Every server, dedicated or integrated, builds one of these as it is created: where /airspace joins the others. */
@Mixin(CommandManager.class)
public abstract class CommandManagerMixin extends CommandRegistry {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void overflight$register(CallbackInfo ci) {
        AirspaceServer.onServerCreated();
        registerCommand(new AirspaceCommand());
    }
}
