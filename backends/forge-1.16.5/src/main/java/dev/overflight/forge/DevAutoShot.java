package dev.overflight.forge;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ScreenShotHelper;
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
 * sky, looks towards the horizon for a third, and quits.
 */
final class DevAutoShot {
    private static final Logger LOGGER = LogManager.getLogger("overflight-autoshot");
    private static int ticks = -1;
    private static boolean opened;
    private static boolean freshWorld;
    private static boolean remote;

    private DevAutoShot() {}

    static void installIfAsked() {
        Path flag = Minecraft.getInstance().gameDirectory.toPath().resolve("overflight-autoshot");
        if (!Files.exists(flag)) {
            return;
        }
        LOGGER.info("Autoshot armed");
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                tick(Minecraft.getInstance());
            }
        });
    }

    private static void tick(Minecraft client) {
        SkyRenderer renderer = OverflightClient.renderer();
        // 1.19.4 has no --quickPlaySingleplayer, so open the dev world from the title screen.
        if (!opened && client.level == null && client.screen instanceof net.minecraft.client.gui.screen.MainMenuScreen) {
            opened = true;
            if (flagText(client).startsWith("remote")) {
                // A dedicated server on this machine (CI): join it instead of making a world.
                remote = true;
                client.setScreen(new net.minecraft.client.gui.screen.ConnectingScreen(
                        client.screen, client, "127.0.0.1", 25565));
            } else if (Files.exists(client.gameDirectory.toPath().resolve("overflight-autoshot-newworld"))) {
                // A clean checkout (CI) has no world: make a creative one.
                freshWorld = true;
                net.minecraft.util.registry.DynamicRegistries.Impl holder = net.minecraft.util.registry.DynamicRegistries.builtin();
                net.minecraft.world.WorldSettings settings = new net.minecraft.world.WorldSettings(
                        "Autoshot", net.minecraft.world.GameType.CREATIVE, false,
                        net.minecraft.world.Difficulty.PEACEFUL, true, new net.minecraft.world.GameRules(),
                        net.minecraft.util.datafix.codec.DatapackCodec.DEFAULT);
                client.createLevel("Autoshot", settings, holder,
                        net.minecraft.world.gen.settings.DimensionGeneratorSettings.makeDefault(
                                holder.registryOrThrow(net.minecraft.util.registry.Registry.DIMENSION_TYPE_REGISTRY),
                                holder.registryOrThrow(net.minecraft.util.registry.Registry.BIOME_REGISTRY),
                                holder.registryOrThrow(net.minecraft.util.registry.Registry.NOISE_GENERATOR_SETTINGS_REGISTRY)));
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
            LOGGER.info("Remote join: {}", remote && client.getSingleplayerServer() == null);
            renderer.config().preset = "fancy";
            renderer.config().traffic.preset = "busy";
            renderer.config().applyPreset();
            renderer.applyConfig(renderer.config());
            runOnServer(client, "time set " + startTime(client));
            runOnServer(client, "weather clear");
            if (freshWorld) {
                // Above the trees: the spawn point of a fresh world is often in a forest.
                // Spectator, so the camera hangs there instead of dropping into the crowns.
                runOnServer(client, "gamemode spectator " + client.player.getGameProfile().getName());
                runOnServer(client, "execute as " + client.player.getGameProfile().getName() + " at @s run tp @s ~ 200 ~");
            }
        }
        if (ticks == 5) {
            // Hand-placed flights that start a few km west of the camera and pass over it
            // within ~15 s, so the shots always have fresh trails in view.
            double x = client.player.getX() + 9000.0;
            double z = client.player.getZ();
            dev.overflight.api.Overflight.spawn("airliner_narrowbody", x, z, 350, 90.0, null);
            dev.overflight.api.Overflight.spawn("airliner_widebody", x, z + 700.0, 380, 90.0,
                    dev.overflight.core.traffic.Flight.Condition.SMOKING);
            dev.overflight.api.Overflight.spawn("airliner_narrowbody", x, z - 700.0, 320, 90.0, null);
        }
        if (ticks == 10) {
            // The client command goes through the chat screen, as a typed one would.
            new net.minecraft.client.gui.screen.ChatScreen("").sendMessage("/overflight preset chemtrail", false);
        }
        if (ticks == 12) {
            LOGGER.info("Command preset handled: {}", renderer.config().preset);
            new net.minecraft.client.gui.screen.ChatScreen("").sendMessage("/overflight preset fancy", false);
        }
        if (ticks == 14) {
            // The server command, answered by the integrated server over the mod's channel.
            runOnServer(client, "airspace spawn airliner_narrowbody 350");
        }
        if (ticks == 20) {
            LOGGER.info("Command preset restored: {}, manual flights: {}", renderer.config().preset,
                    renderer.manualTraffic().size());
        }
        if (ticks >= 2 && ticks < 330) {
            client.player.yRot = ticks < 300 ? 0.0f : 90.0f;
            client.player.xRot = ticks < 300 ? -84.0f : -15.0f;
        } else if (ticks >= 340 && ticks < 520) {
            // Mid-elevation views aimed at the trail of the nearest hand-placed flight,
            // where trails and the shader pack's clouds overlap (the shots above look
            // straight up or at the horizon).
            aimAtNearestTrail(client, renderer);
        }
        if (ticks == 150) {
            renderer.config().graphics.drawInSky = false;
        }
        if (ticks == 220) {
            shoot(client, "1-with-world");
            renderer.config().graphics.drawInSky = true;
        }
        if (ticks == 250) {
            shoot(client, "1b-zenith-250");
        }
        if (ticks == 290) {
            LOGGER.info("Sky hook seen: {}", renderer.skyHookSeen());
            LOGGER.info("Shader pack in use: {}", ShaderPacks.inUse());
            LOGGER.info("Shader pack check: {}", ShaderPacks.diagnose());
            LOGGER.info("Sky quads: {}", renderer.lastQuadCount());
            shoot(client, "2-with-sky");
        }
        if (ticks == 360) {
            LOGGER.info("Sky quads: {}", renderer.lastQuadCount());
            shoot(client, "3-horizon-with-sky");
        }
        if (ticks == 370 || ticks == 420 || ticks == 470 || ticks == 510) {
            LOGGER.info("Sky quads: {}", renderer.lastQuadCount());
            shoot(client, "4-mid-" + ticks);
        }
        if (ticks == 530) {
            LOGGER.info("Autoshot: done");
            client.stop();
        }
    }

    /**
     * Turns the camera to a point 1.5 km behind the nearest airborne hand-placed
     * flight, at the height of its trail, so the shot catches trail against sky.
     */
    private static void aimAtNearestTrail(Minecraft client, SkyRenderer renderer) {
        double timeS = client.level.getGameTime() / 20.0;
        double px = client.player.getX();
        double pz = client.player.getZ();
        dev.overflight.core.traffic.Flight best = null;
        double bestD = Double.MAX_VALUE;
        for (dev.overflight.core.traffic.Flight f : renderer.manualTraffic().collect(timeS, 60.0)) {
            if (!f.airborneAt(timeS)) {
                continue;
            }
            double d = f.horizontalDistanceFrom(timeS, px, pz);
            if (d < bestD) {
                bestD = d;
                best = f;
            }
        }
        if (best == null) {
            return;
        }
        double back = 1500.0 / Math.max(1.0, best.groundSpeedMs);
        double tx = best.xAt(timeS - back) - px;
        double tz = best.zAt(timeS - back) - pz;
        double ty = best.altitudeM - client.player.getEyeY();
        double horiz = Math.sqrt(tx * tx + tz * tz);
        client.player.yRot = (float) (Math.toDegrees(Math.atan2(-tx, tz)));
        client.player.xRot = (float) (-Math.toDegrees(Math.atan2(ty, Math.max(1.0, horiz))));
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

    private static String flagText(Minecraft client) {
        try {
            return new String(Files.readAllBytes(client.gameDirectory.toPath().resolve("overflight-autoshot")),
                    java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (java.io.IOException e) {
            return "";
        }
    }

    /** Game time to shoot at: the flag file may hold a tick number, default 1000. */
    private static String startTime(Minecraft client) {
        String text = flagText(client).replace("remote", "").trim();
        return text.matches("\\d{1,6}") ? text : "1000";
    }

    /** By reflection, since every version names its screenshot method differently. */
    private static void shoot(Minecraft client, String name) {
        LOGGER.info("Autoshot {}", name);
        try {
            try {
                ScreenShotHelper.class.getMethod("grab", Minecraft.class, boolean.class)
                        .invoke(null, client, false);
            } catch (NoSuchMethodException older) {
                Object target = Minecraft.class.getMethod("getMainRenderTarget").invoke(client);
                java.util.function.Consumer<Object> ignore = message -> { };
                for (java.lang.reflect.Method method : ScreenShotHelper.class.getMethods()) {
                    if (method.getName().equals("grab") && method.getParameterCount() == 3) {
                        method.invoke(null, client.gameDirectory, target, ignore);
                        return;
                    }
                    if (method.getName().equals("grab") && method.getParameterCount() == 5) {
                        // 1.16.5: (gameDirectory, width, height, target, feedback)
                        method.invoke(null, client.gameDirectory, client.getWindow().getWidth(),
                                client.getWindow().getHeight(), target, ignore);
                        return;
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            LOGGER.error("Autoshot could not take a screenshot", e);
        }
    }
}
