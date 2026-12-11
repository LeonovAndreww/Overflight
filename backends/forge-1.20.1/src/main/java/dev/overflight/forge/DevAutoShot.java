package dev.overflight.forge;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
    private static final Logger LOGGER = LoggerFactory.getLogger("overflight-autoshot");
    private static int ticks = -1;
    private static boolean opened;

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
        // No world yet (a clean CI checkout): make a creative one with cheats from the title screen.
        if (!opened && client.level == null && client.screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
            opened = true;
            net.minecraft.world.level.LevelSettings settings = new net.minecraft.world.level.LevelSettings(
                    "Autoshot", net.minecraft.world.level.GameType.CREATIVE, false,
                    net.minecraft.world.Difficulty.PEACEFUL, true, new net.minecraft.world.level.GameRules(),
                    net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
            client.createWorldOpenFlows().createFreshLevel("Autoshot", settings,
                    net.minecraft.world.level.levelgen.WorldOptions.defaultWithRandomSeed(),
                    net.minecraft.world.level.levelgen.presets.WorldPresets::createNormalWorldDimensions);
            return;
        }
        if (client.player == null || client.level == null || renderer == null) {
            return;
        }
        ticks++;
        // Creative flight keeps the camera at the teleported height instead of dropping into a tree.
        if (client.player.getAbilities().mayfly) {
            client.player.getAbilities().flying = true;
        }
        if (ticks == 1) {
            renderer.config().preset = "fancy";
            renderer.config().traffic.preset = "busy";
            renderer.config().applyPreset();
            renderer.applyConfig(renderer.config());
            runOnServer(client, "time set " + startTime(client));
            runOnServer(client, "weather clear");
            // Above the trees and the clouds' shadows: the spawn point of a fresh world is often in a forest.
            runOnServer(client, "tp @s ~ " + cameraHeight(client) + " ~");
        }
        // Network and command check: /airspace on the server must reach this client over the mod channel.
        if (ticks == 5) {
            LOGGER.info("Net check: server flights before: {}, local flights: {}",
                    renderer.serverTraffic().size(), renderer.manualTraffic().size());
            runOnServer(client, "airspace spawn airliner_narrowbody 350 90");
        }
        if (ticks == 40) {
            LOGGER.info("Net check: server flights after /airspace spawn: {}, local flights: {}",
                    renderer.serverTraffic().size(), renderer.manualTraffic().size());
            runOnServer(client, "airspace clear");
        }
        if (ticks == 60) {
            LOGGER.info("Net check: server flights after /airspace clear: {}, local flights: {}",
                    renderer.serverTraffic().size(), renderer.manualTraffic().size());
            // Client commands (/overflight) go through Forge's client command handler, not the server.
            clientCommand("overflight clear");
        }
        if (ticks == 64) {
            LOGGER.info("Client command check: manual flights after /overflight clear: {}",
                    renderer.manualTraffic().size());
            clientCommand("overflight spawn airliner_narrowbody 350");
        }
        if (ticks == 68) {
            LOGGER.info("Client command check: manual flights after /overflight spawn: {}",
                    renderer.manualTraffic().size());
            clientCommand("overflight preset chemtrail");
        }
        if (ticks == 72) {
            LOGGER.info("Client command check: preset after /overflight preset chemtrail: {}",
                    renderer.config().preset);
            clientCommand("overflight preset fancy");
            clientCommand("overflight clear");
        }
        if (ticks == 76) {
            LOGGER.info("Client command check: preset after /overflight preset fancy: {}",
                    renderer.config().preset);
            spawnFlights(client, renderer);
        }
        if (ticks == 365) {
            try {
                client.setScreen(OverflightConfigScreen.create(null));
                LOGGER.info("Config screen opened: {}", client.screen == null ? "null"
                        : client.screen.getClass().getName());
            } catch (NoClassDefFoundError e) {
                // Cloth Config is an optional dependency and is not in the dev client.
                LOGGER.info("Config screen not offered: Cloth Config is absent ({})", e.getMessage());
            } catch (Throwable t) {
                LOGGER.error("Config screen failed", t);
            }
        }
        if (ticks == 380) {
            shoot(client, "4-config-screen");
        }
        if (ticks >= 2 && ticks < 330) {
            client.player.setYRot(ticks < 300 ? 0.0f : 90.0f);
            client.player.setXRot(ticks < 300 ? -70.0f : -15.0f);
        }
        if (ticks == 150) {
            renderer.config().graphics.drawInSky = false;
        }
        if (ticks == 220) {
            shoot(client, "1-with-world");
            renderer.config().graphics.drawInSky = true;
        }
        if (ticks == 220 || ticks == 290) {
            LOGGER.info("Manual flights: {}", renderer.manualTraffic().size());
        }
        if (ticks == 290) {
            LOGGER.info("Sky hook seen: {}", renderer.skyHookSeen());
            LOGGER.info("Shader pack in use: {}", ShaderPacks.inUse());
            shoot(client, "2-with-sky");
        }
        if (ticks == 360) {
            shoot(client, "3-horizon-with-sky");
        }
        if (ticks == 395) {
            client.setScreen(null);
        }
        if (ticks == 400) {
            client.stop();
        }
    }

    private static void clientCommand(String command) {
        boolean handled = net.minecraftforge.client.ClientCommandHandler.runCommand(command);
        LOGGER.info("Client command '{}' handled: {}", command, handled);
    }

    /** Two airliners crossing close overhead, already trailing, so the shots have something to show. */
    private static void spawnFlights(Minecraft client, SkyRenderer renderer) {
        dev.overflight.core.traffic.AircraftCatalog catalog = dev.overflight.core.traffic.AircraftCatalog.defaults();
        double timeS = client.level.getGameTime() / 20.0;
        String[] ids = {"airliner_narrowbody", "airliner_widebody"};
        double[] headings = {90.0, 100.0};
        for (int i = 0; i < ids.length; i++) {
            dev.overflight.core.traffic.AircraftType type = catalog.byId(ids[i]);
            double altitude = dev.overflight.core.atmo.Isa.flightLevelToMetres(
                    (type.minFlightLevel + type.maxFlightLevel) / 2);
            double speed = type.trueAirspeed(dev.overflight.core.atmo.Isa.temperature(altitude));
            renderer.manualTraffic().add(dev.overflight.core.traffic.ManualTraffic.overhead(
                    System.nanoTime(), type, client.player.getX(), client.player.getZ() + 2000.0 * i, altitude,
                    speed, Math.toRadians(headings[i]), timeS, 3000.0, 420.0, 3600.0,
                    i == 0 ? dev.overflight.core.traffic.Flight.Condition.NORMAL
                            : dev.overflight.core.traffic.Flight.Condition.SMOKING));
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
        server.execute(() -> {
            try {
                int result = server.getCommands().getDispatcher().execute(command, source(server));
                LOGGER.info("Command '{}' returned {}", command, result);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                LOGGER.error("Command '{}' failed: {}", command, e.getMessage());
            }
        });
    }

    /** Full permission, and as the player when there is one, so that @s means something. */
    private static net.minecraft.commands.CommandSourceStack source(net.minecraft.server.MinecraftServer server) {
        java.util.List<net.minecraft.server.level.ServerPlayer> players = server.getPlayerList().getPlayers();
        return players.isEmpty() ? server.createCommandSourceStack()
                : players.get(0).createCommandSourceStack().withPermission(4);
    }

    /** Game time to shoot at: the flag file may hold a tick number, default 1000. */
    private static String startTime(Minecraft client) {
        String[] words = flagWords(client);
        return words.length > 0 && words[0].matches("\\d{1,6}") ? words[0] : "1000";
    }

    /** Height of the camera: the second word of the flag file, default 200 (a shader pack's clouds may sit there). */
    private static String cameraHeight(Minecraft client) {
        String[] words = flagWords(client);
        return words.length > 1 && words[1].matches("\\d{1,3}") ? words[1] : "200";
    }

    private static String[] flagWords(Minecraft client) {
        try {
            String text = Files.readString(client.gameDirectory.toPath().resolve("overflight-autoshot")).trim();
            return text.isEmpty() ? new String[0] : text.split("\\s+");
        } catch (java.io.IOException ignored) {
            return new String[0];
        }
    }

    /** By reflection, since every version names its screenshot method differently. */
    private static void shoot(Minecraft client, String name) {
        LOGGER.info("Autoshot {}", name);
        try {
            try {
                Screenshot.class.getMethod("grab", Minecraft.class, boolean.class)
                        .invoke(null, client, false);
            } catch (NoSuchMethodException older) {
                Object target = Minecraft.class.getMethod("getMainRenderTarget").invoke(client);
                java.util.function.Consumer<Object> ignore = message -> { };
                for (java.lang.reflect.Method method : Screenshot.class.getMethods()) {
                    if (method.getName().equals("grab") && method.getParameterCount() == 3) {
                        method.invoke(null, client.gameDirectory, target, ignore);
                        return;
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            LOGGER.error("Autoshot could not take a screenshot", e);
        }
    }
}
