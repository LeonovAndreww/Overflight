package dev.overflight.fabric;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A development aid: looks at the sky and takes screenshots on its own, so
 * rendering can be checked in a real game without anyone at the keyboard.
 *
 * Does nothing unless a file named {@code overflight-autoshot} sits in the
 * game directory, which only a development run directory ever has. With it,
 * once a world is joined, it sets a busy fancy sky, looks up at it and takes a
 * screenshot with trails drawn the old way and one with them drawn with the
 * sky, looks towards the horizon for the same two, and quits. Before and after the
 * first two it takes the same view without trails, for tools/check_fabric_remote.py
 * to tell the trails from everything else in the sky.
 */
final class DevAutoShot {
    private static final Logger LOGGER = LogManager.getLogger("overflight-autoshot");
    private static int ticks = -1;
    private static boolean opened;

    private DevAutoShot() {}

    static void installIfAsked() {
        Path flag = Minecraft.getInstance().gameDirectory.toPath().resolve("overflight-autoshot");
        if (!Files.exists(flag)) {
            return;
        }
        LOGGER.info("Autoshot armed");
        ClientTickEvents.END_CLIENT_TICK.register(DevAutoShot::tick);
    }

    private static void tick(Minecraft client) {
        SkyRenderer renderer = OverflightClient.renderer();
        // This version has no --quickPlaySingleplayer, so open the dev world from the title screen; or, with "join" in
        // the flag file, the server on this machine: told to join one by --server, the game does not wait for its own
        // resources and may crash on the first chunk.
        if (!opened && client.level == null && client.getOverlay() == null
                && client.screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
            opened = true;
            if (flagText(client).contains("join")) {
                client.setScreen(new net.minecraft.client.gui.screens.ConnectScreen(
                        client.screen, client, "127.0.0.1", 25565));
            } else {
                client.loadLevel("New World");
            }
            return;
        }
        if (client.player == null || client.level == null || renderer == null) {
            return;
        }
        ticks++;
        if (ticks == 1) {
            renderer.config().preset = "fancy";
            renderer.config().traffic.preset = "busy";
            renderer.config().applyPreset();
            renderer.applyConfig(renderer.config());
            runOnServer(client, "time set " + startTime(client));
            runOnServer(client, "weather clear");
        }
        if (ticks == 5) {
            // Hand-placed flights that start a few km west of the camera and pass over it
            // within ~15 s, so the shots always have fresh trails in view.
            double x = client.player.getX() + 9000.0;
            double z = client.player.getZ();
            dev.overflight.api.Overflight.spawn("airliner_narrowbody", x, z, 350, 90.0, null);
            dev.overflight.api.Overflight.spawn("airliner_widebody", x, z + 700.0, 380, 90.0, null);
            dev.overflight.api.Overflight.spawn("airliner_narrowbody", x, z - 700.0, 320, 90.0, null);
        }
        if (ticks >= 2 && ticks < 365) {
            client.player.yRot = ticks < 335 ? 0.0f : 90.0f;
            client.player.xRot = ticks < 335 ? -70.0f : -15.0f;
        }
        if (ticks == 150) {
            renderer.config().enabled = false;
        }
        if (ticks == 185) {
            shoot(client, "0-control-before");
            renderer.config().enabled = true;
            renderer.config().graphics.drawInSky = false;
        }
        if (ticks == 220) {
            shoot(client, "1-with-world");
            renderer.config().graphics.drawInSky = true;
        }
        if (ticks == 290) {
            LOGGER.info("Sky hook seen: {}", renderer.skyHookSeen());
            LOGGER.info("Shader pack in use: {}", ShaderPacks.inUse());
            LOGGER.info("Sky quads: {}", renderer.lastQuadCount());
            shoot(client, "2-with-sky");
            renderer.config().enabled = false;
        }
        if (ticks == 325) {
            shoot(client, "2-control-after");
            renderer.config().enabled = true;
        }
        if (ticks == 395) {
            LOGGER.info("Sky quads: {}", renderer.lastQuadCount());
            shoot(client, "3-horizon-with-sky");
            renderer.config().graphics.drawInSky = false;
        }
        if (ticks == 430) {
            shoot(client, "3-horizon-with-world");
        }
        if (ticks == 470) {
            client.stop();
        }
    }

    /**
     * Runs a command on the integrated server with full permission, so it works in
     * worlds made without cheats (the dev worlds are created with allowCommands=0).
     */
    private static void runOnServer(Minecraft client, String command) {
        net.minecraft.server.MinecraftServer server = client.getSingleplayerServer();
        if (server == null) {
            return;
        }
        server.execute(() -> server.getCommands().performCommand(server.createCommandSourceStack(), command));
    }

    /** Game time to shoot at: the flag file may start with a tick number, default 1000. */
    private static String startTime(Minecraft client) {
        String first = flagText(client).split("\\s+")[0];
        return first.matches("\\d{1,6}") ? first : "1000";
    }

    private static String flagText(Minecraft client) {
        try {
            return new String(Files.readAllBytes(client.gameDirectory.toPath().resolve("overflight-autoshot")),
                    java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (java.io.IOException e) {
            return "";
        }
    }

    /**
     * Direct call: a reflective lookup by name fails where the game runs with intermediary names
     * (a jar in a real install, as on the fabric-remote CI job).
     */
    private static void shoot(Minecraft client, String name) {
        LOGGER.info("Autoshot {}", name);
        Screenshot.grab(client.gameDirectory, client.getWindow().getWidth(), client.getWindow().getHeight(),
                client.getMainRenderTarget(), message -> { });
    }
}
