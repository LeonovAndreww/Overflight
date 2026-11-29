package dev.overflight.forge112;

import net.minecraftforge.client.ClientCommandHandler;

/** Client-only start-up, kept apart from the mod class so that it is only loaded where Minecraft's client exists. */
final class ClientInit {

    private ClientInit() {}

    static void run() {
        ClientCommandHandler.instance.registerCommand(new OverflightCommand());
        SkyRenderer.get();
        DevAutoShot.installIfAsked();
    }
}
