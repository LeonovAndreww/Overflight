package dev.overflight.forge112;

import net.minecraftforge.client.ClientCommandHandler;

/** Client-only start-up, kept apart from the mod class so that it is only loaded where Minecraft's client exists. */
final class ClientInit {

    private ClientInit() {}

    static void run() {
        ClientCommandHandler.instance.registerCommand(new OverflightCommand());
        dev.overflight.api.Overflight.install(SkyRenderer.get());
        try {
            // Not in the shipped jar: only the dev client that CI runs has it.
            Class.forName("dev.overflight.forge112.DevAutoShot").getMethod("installIfAsked").invoke(null);
        } catch (ClassNotFoundException e) {
            // normal in a release jar
        } catch (ReflectiveOperationException e) {
            Overflight112.LOG.error("Could not start the test hook", e);
        }
    }
}
