package dev.overflight.fabric;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.GameRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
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
    private static final Logger LOGGER = LoggerFactory.getLogger("overflight-autoshot");
    private static int ticks = -1;
    private static final int FLIGHT_TICKS = 4800;
    private static boolean flown;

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
        if (client.player == null || client.level == null || renderer == null) {
            return;
        }
        ticks++;
        if (!flown && wantsFlight(client)) {
            flyForLodBuilders(client);
            return;
        }
        if (ticks == 1) {
            renderer.config().preset = "fancy";
            renderer.config().traffic.preset = "busy";
            renderer.config().applyPreset();
            renderer.applyConfig(renderer.config());
            runOnServer(client, "time set " + startTime(client));
            runOnServer(client, "weather clear");
            if (wantsHighCamera(client)) {
                String who = client.player.getGameProfile().name();
                runOnServer(client, "gamemode spectator " + who);
                runOnServer(client, "tp " + who + " " + client.player.getX() + " 160 " + client.player.getZ());
            }
        }
        if (ticks >= 2 && ticks < 365) {
            client.player.setYRot(ticks < 335 ? 0.0f : 90.0f);
            client.player.setXRot(ticks < 335 ? -70.0f : -15.0f);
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
     * With "voxy" in the flag file the camera first flies along a line for a few minutes, so chunks load and Voxy has
     * something to build its level-of-detail terrain from. Afterwards the normal shot sequence runs from the start.
     */
    private static void flyForLodBuilders(Minecraft client) {
        String who = client.player.getGameProfile().name();
        if (ticks == 1) {
            runOnServer(client, "gamemode spectator " + who);
            runOnServer(client, "time set 12000");
            runOnServer(client, "weather clear");
        }
        if (ticks % 40 == 1) {
            runOnServer(client, "tp " + who + " " + (client.player.getX() + 80) + " 120 " + client.player.getZ());
        }
        if (ticks >= FLIGHT_TICKS) {
            LOGGER.info("Voxy flight done at x={}", client.player.getX());
            flown = true;
            ticks = 0;
        }
    }

    private static boolean wantsFlight(Minecraft client) {
        try {
            return Files.readString(client.gameDirectory.toPath().resolve("overflight-autoshot")).contains("voxy");
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** Runs a command on the integrated server with full permission, so it works in worlds made without cheats. */
    private static void runOnServer(Minecraft client, String command) {
        net.minecraft.server.MinecraftServer server = client.getSingleplayerServer();
        if (server == null) {
            return;
        }
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    /** The flag file may say "high": then the camera floats well above the ground, in the open. */
    private static boolean wantsHighCamera(Minecraft client) {
        try {
            return Files.readString(client.gameDirectory.toPath().resolve("overflight-autoshot")).contains("high");
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** Game time to shoot at: the flag file may hold a tick number, default 1000. */
    private static String startTime(Minecraft client) {
        try {
            String text = Files.readString(client.gameDirectory.toPath().resolve("overflight-autoshot")).trim().split("\\s+")[0];
            if (text.matches("\\d{1,6}")) {
                return text;
            }
        } catch (java.io.IOException ignored) {
            // fall through to the default
        }
        return "1000";
    }

    private static void shoot(Minecraft client, String name) {
        LOGGER.info("Autoshot {}", name);
        try {
            Screenshot.grab(client.gameDirectory, mainTarget(client), message -> { });
        } catch (ReflectiveOperationException e) {
            LOGGER.error("Autoshot could not take a screenshot", e);
        }
    }

    /**
     * The game's own render target, which 26.2 moved from the client to the game renderer. Found by its type,
     * not by name: in a real installation of 1.21.11 the names are intermediary ones.
     */
    private static RenderTarget mainTarget(Minecraft client) throws ReflectiveOperationException {
        for (Method method : Minecraft.class.getMethods()) {
            if (method.getReturnType() == RenderTarget.class && method.getParameterCount() == 0) {
                return (RenderTarget) method.invoke(client);
            }
        }
        for (Method method : GameRenderer.class.getMethods()) {
            if (method.getReturnType() == RenderTarget.class && method.getParameterCount() == 0) {
                return (RenderTarget) method.invoke(client.gameRenderer);
            }
        }
        throw new NoSuchMethodException("no main render target");
    }
}
