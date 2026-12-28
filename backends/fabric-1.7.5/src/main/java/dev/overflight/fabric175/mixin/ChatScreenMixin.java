package dev.overflight.fabric175.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;

import dev.overflight.fabric175.OverflightCommand;

/**
 * Tab in chat. The server is asked for completions and answers a moment later; it knows nothing of /overflight, so
 * the arguments of that are answered here, and its name is added to the server's own list of commands.
 */
@Mixin(ChatScreen.class)
public class ChatScreenMixin {

    @Shadow
    private boolean waiting;

    @Shadow
    protected TextFieldWidget chatField;

    @Inject(method = "requestAutocomplete", at = @At("HEAD"), cancellable = true)
    private void overflight$complete(String line, String word, CallbackInfo ci) {
        String[] suggestions = OverflightCommand.complete(line);
        if (suggestions == null) {
            return;
        }
        // As if the server had answered: the screen drops an answer that comes after another key was pressed.
        waiting = true;
        OverflightCommand.answerTab((ChatScreen) (Object) this, suggestions);
        ci.cancel();
    }

    @ModifyVariable(method = "setSuggestions", at = @At("HEAD"), argsOnly = true)
    private String[] overflight$addRoot(String[] suggestions) {
        return OverflightCommand.addRoot(chatField.getText().substring(0, chatField.getCursor()), suggestions);
    }
}
