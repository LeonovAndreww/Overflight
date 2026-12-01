package dev.overflight.forge16;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import org.lwjgl.input.Keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.ChatMessageComponent;
import net.minecraft.util.EnumChatFormatting;

/**
 * The vanilla chat screen with one difference: a line starting with /overflight runs here instead of going to the
 * server. Forge 1.6.3 has no client command registry (ClientCommandHandler came with Forge 9.11.1 for 1.6.4), so a
 * vanilla chat screen that opens is swapped for this one on the next client tick, text and all. Screens of other
 * classes (other mods' chat, the bed screen) are left alone.
 */
public class OverflightChat extends GuiChat {

    private static final OverflightCommand COMMAND = new OverflightCommand();
    private static Field inputFieldOfVanilla;
    private static boolean lookedUp;

    public OverflightChat(String text) {
        super(text);
    }

    /** Called at the end of every client tick. */
    static void replaceVanilla(Minecraft mc) {
        GuiScreen screen = mc.currentScreen;
        if (screen == null || screen.getClass() != GuiChat.class) {
            return;
        }
        String text = textOf((GuiChat) screen);
        if (text != null) {
            mc.displayGuiScreen(new OverflightChat(text));
        }
    }

    @Override
    protected void keyTyped(char character, int key) {
        String line = inputField.getText().trim();
        if (isOurs(line)) {
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
                submit(line);
                // A command may have opened a screen of its own (/overflight config).
                if (mc.currentScreen == this) {
                    mc.displayGuiScreen(null);
                }
                return;
            }
            if (key == Keyboard.KEY_TAB) {
                complete();
                return;
            }
        }
        super.keyTyped(character, key);
    }

    /** Runs the line if it is an /overflight command; returns whether it was. */
    public boolean submit(String raw) {
        String line = raw.trim();
        if (!isOurs(line)) {
            return false;
        }
        mc.ingameGUI.getChatGUI().addToSentMessages(line);
        run(mc, line);
        return true;
    }

    String text() {
        return inputField.getText();
    }

    static boolean isOurs(String line) {
        return line.equals("/overflight") || line.startsWith("/overflight ");
    }

    static void run(Minecraft mc, String line) {
        if (mc.thePlayer == null) {
            return;
        }
        String[] args = arguments(line);
        try {
            COMMAND.processCommand(mc.thePlayer, args);
        } catch (WrongUsageException e) {
            mc.thePlayer.sendChatToPlayer(ChatMessageComponent.createFromTranslationWithSubstitutions(
                "commands.generic.usage",
                ChatMessageComponent.createFromTranslationWithSubstitutions(e.getMessage(), e.getErrorOjbects()))
                .setColor(EnumChatFormatting.RED));
        } catch (CommandException e) {
            mc.thePlayer.sendChatToPlayer(ChatMessageComponent.createFromTranslationWithSubstitutions(
                e.getMessage(), e.getErrorOjbects()).setColor(EnumChatFormatting.RED));
        } catch (RuntimeException e) {
            mc.thePlayer.sendChatToPlayer(ChatMessageComponent.createFromTranslationKey("commands.generic.exception")
                .setColor(EnumChatFormatting.RED));
            Overflight16.LOG.warning("/overflight failed: " + e);
        }
    }

    /** Fills in the last word when only one option fits (no trailing space, like 1.6.4), otherwise lists the options. */
    private void complete() {
        if (inputField.getText().trim().equals("/overflight")) {
            // Complete the first argument, not the command name.
            inputField.setText(inputField.getText().trim() + " ");
        }
        String[] args = arguments(inputField.getText());
        @SuppressWarnings("unchecked")
        List<String> options = COMMAND.addTabCompletionOptions(mc.thePlayer, args);
        if (options == null || options.isEmpty()) {
            return;
        }
        if (options.size() == 1) {
            String text = inputField.getText();
            int cut = text.lastIndexOf(' ') + 1;
            inputField.setText(text.substring(0, cut) + options.get(0));
            return;
        }
        StringBuilder all = new StringBuilder();
        for (String option : options) {
            all.append(all.length() == 0 ? "" : ", ").append(option);
        }
        mc.thePlayer.sendChatToPlayer(
            ChatMessageComponent.createFromText(all.toString()).setColor(EnumChatFormatting.GRAY));
    }

    /** "/overflight spawn  a" -> [spawn, a]; a trailing space leaves an empty last word to complete. */
    private static String[] arguments(String text) {
        String[] words = text.trim().isEmpty() ? new String[0] : text.substring(text.indexOf('/')).split(" ", -1);
        List<String> args = new ArrayList<String>();
        for (int i = 1; i < words.length; i++) {
            if (!words[i].isEmpty() || i == words.length - 1) {
                args.add(words[i]);
            }
        }
        return args.toArray(new String[0]);
    }

    /** The vanilla screen keeps its text field private-ish; it is the only GuiTextField on it, so find it by type. */
    private static String textOf(GuiChat screen) {
        if (!lookedUp) {
            lookedUp = true;
            for (Field field : GuiChat.class.getDeclaredFields()) {
                if (field.getType() == GuiTextField.class) {
                    field.setAccessible(true);
                    inputFieldOfVanilla = field;
                    break;
                }
            }
            if (inputFieldOfVanilla == null) {
                Overflight16.LOG.warning("No text field on the chat screen; /overflight will go to the server");
            }
        }
        if (inputFieldOfVanilla == null) {
            return null;
        }
        try {
            GuiTextField field = (GuiTextField) inputFieldOfVanilla.get(screen);
            return field == null ? null : field.getText();
        } catch (IllegalAccessException e) {
            return null;
        }
    }
}
