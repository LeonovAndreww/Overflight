package dev.overflight.fabric175;

import java.io.File;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotUtils;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.GameMode;
import net.minecraft.world.level.LevelGeneratorType;
import net.minecraft.world.level.LevelInfo;

/**
 * Development aid, armed only by a file named overflight-autoshot in the game directory (CI creates it): opens a
 * creative world from the title screen, runs the chat commands, looks up at the sky, takes screenshots and quits.
 * The flag file may carry a time of day to shoot at.
 */
public final class DevAutoShot implements Overflight175.Ticker {

    private boolean opened;
    private int ticks = -1;
    private int shots;

    @Override
    public void tick(MinecraftClient mc) {
        if (!opened && mc.world == null && mc.currentScreen instanceof TitleScreen) {
            opened = true;
            mc.startIntegratedServer("Autoshot", "Autoshot",
                new LevelInfo(1L, GameMode.CREATIVE, true, false, LevelGeneratorType.FLAT));
            return;
        }
        if (mc.field_3805 == null || mc.world == null) {
            return;
        }
        ticks++;
        // The window never has focus under Xvfb, which would pop up the pause menu.
        mc.options.pauseOnLostFocus = false;
        if (ticks >= 60 && mc.currentScreen != null) {
            mc.setScreen(null);
        }
        mc.options.hudHidden = ticks < 30 || ticks > 60;
        if (ticks == 2) {
            IntegratedServer server = mc.getServer();
            if (server != null) {
                server.worlds[0].setTimeOfDay(startTime(mc));
            }
        }
        if (ticks == 20) {
            spawnFlights(mc);
        }
        if (ticks == 30) {
            // The command the way a player sends it: through the chat line, so the mixin has to catch it.
            String[] commands = {"/overflight status", "/overflight spawn airliner_narrowbody 350", "/overflight list",
                "/overflight probe 350", "/overflight set opacity 0.7", "/overflight preset fancy", "/overflight get",
                "/overflight spawn nonsense", "/overflight set maxAircraft many", "/overflight set opacity NaN"};
            for (String command : commands) {
                int before = OverflightCommand.handled();
                mc.field_3805.method_1262(command);
                Overflight175.LOG.info("Command '" + command + "' handled on the client: " + (OverflightCommand.handled() > before));
            }
            Overflight175.LOG.info("After commands: manual flights " + SkyRenderer.get().manualTraffic().size()
                + ", opacity " + SkyRenderer.get().config().trails.opacity + ", look " + SkyRenderer.get().config().preset);
        }
        if (ticks == 40) {
            Overflight175.LOG.info("Autoshot: chat screenshot");
            shoot(mc);
            mc.field_3805.method_1262("/overflight config");
        }
        if (ticks == 44) {
            Overflight175.LOG.info("Config screen open: " + (mc.currentScreen instanceof ConfigScreen));
        }
        if (ticks == 50 && mc.currentScreen instanceof ConfigScreen) {
            Overflight175.LOG.info("Autoshot: config screenshot");
            shoot(mc);
        }
        if (ticks == 54 && mc.currentScreen instanceof ConfigScreen) {
            // Type a value and press Done the way a player would.
            Overflight175.LOG.info("Config screen result: " + ((ConfigScreen) mc.currentScreen).selfTest("maxAircraft", "37"));
        }
        if (ticks == 140) {
            Overflight175.LOG.info("Sky hook seen: " + SkyHook.seen());
            Overflight175.LOG.info("Manual flights: " + SkyRenderer.get().manualTraffic().size());
            Overflight175.LOG.info("Sky quads: " + SkyRenderer.get().lastQuadCount());
        }
        // Wait for chunks, then look straight up and at a slant; two shots, then quit.
        if (ticks == 100) {
            mc.field_3805.pitch = -80f;
            mc.field_3805.yaw = 0f;
        }
        if (ticks == 140 || ticks == 180) {
            Overflight175.LOG.info("Autoshot: screenshot " + (++shots));
            shoot(mc);
            mc.field_3805.pitch = -30f;
        }
        if (ticks == 220) {
            Overflight175.LOG.info("Autoshot: done");
            mc.scheduleStop();
        }
    }

    private static void shoot(MinecraftClient mc) {
        ScreenshotUtils.saveScreenshot(mc.runDirectory, mc.width, mc.height, mc.getFramebuffer());
    }

    private static long startTime(MinecraftClient mc) {
        try {
            String text = new String(java.nio.file.Files.readAllBytes(new File(mc.runDirectory, "overflight-autoshot").toPath()),
                java.nio.charset.StandardCharsets.UTF_8).trim();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{1,6}").matcher(text);
            if (m.find()) {
                return Long.parseLong(m.group());
            }
        } catch (java.io.IOException ignored) {
            // fall through to the default
        }
        return 1000L;
    }

    /** Two airliners crossing close overhead, already trailing, so the shots have something to show. */
    private static void spawnFlights(MinecraftClient mc) {
        dev.overflight.core.traffic.AircraftCatalog catalog = dev.overflight.core.traffic.AircraftCatalog.defaults();
        SkyRenderer renderer = SkyRenderer.get();
        double timeS = mc.world.getLastUpdateTime() / 20.0;
        String[] ids = {"airliner_narrowbody", "airliner_widebody"};
        double[] headings = {90.0, 100.0};
        for (int i = 0; i < ids.length; i++) {
            dev.overflight.core.traffic.AircraftType type = catalog.byId(ids[i]);
            double altitude = dev.overflight.core.atmo.Isa.flightLevelToMetres((type.minFlightLevel + type.maxFlightLevel) / 2);
            double speed = type.trueAirspeed(dev.overflight.core.atmo.Isa.temperature(altitude));
            renderer.manualTraffic().add(
                dev.overflight.core.traffic.ManualTraffic.overhead(
                    System.nanoTime(), type, mc.field_3805.x, mc.field_3805.z + 2000.0 * i, altitude, speed,
                    Math.toRadians(headings[i]), timeS, 3000.0, 420.0, 3600.0,
                    i == 0 ? dev.overflight.core.traffic.Flight.Condition.NORMAL
                        : dev.overflight.core.traffic.Flight.Condition.SMOKING));
        }
    }
}
