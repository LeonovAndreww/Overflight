package dev.overflight.forge112;

import java.io.File;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Development aid, armed only by a file named overflight-autoshot in the game directory (CI creates it):
 * opens a creative world from the title screen, looks up at the sky, takes screenshots and quits.
 */
public final class DevAutoShot {

    private boolean opened;
    private int ticks = -1;
    private int shots;
    private int waited;
    /** Client ticks spent out of a world since the last join attempt, and the attempts made. */
    private int joinWait;
    private int joins;

    private static final int JOIN_WAIT_TICKS = 2400;
    private static final int JOIN_ATTEMPTS = 3;

    public static void installIfAsked() {
        File flag = new File(Minecraft.getMinecraft().gameDir, "overflight-autoshot");
        if (flag.exists()) {
            Overflight112.LOG.info("Autoshot armed");
            MinecraftForge.EVENT_BUS.register(new DevAutoShot());
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (!opened && mc.world == null && mc.currentScreen instanceof GuiMainMenu) {
            opened = true;
            if (remote(mc)) {
                // The flag asks for a dedicated server on this machine (CI starts one) instead of a local world.
                join(mc);
                return;
            }
            mc.launchIntegratedServer("Autoshot", "Autoshot", new WorldSettings(1L, GameType.CREATIVE, true, false, WorldType.FLAT));
            return;
        }
        if (joins > 0 && mc.world == null) {
            // A join can stall on "Connecting to 127.0.0.1" with the server never seeing it (seen once on CI):
            // after two minutes try again, and after the last try quit so the job fails instead of hanging.
            if (++joinWait >= JOIN_WAIT_TICKS) {
                joinWait = 0;
                cancelConnecting(mc);
                if (joins >= JOIN_ATTEMPTS) {
                    Overflight112.LOG.error("Autoshot: not in the world after " + joins + " joins, giving up");
                    mc.shutdown();
                    return;
                }
                Overflight112.LOG.warn("Autoshot: no world " + JOIN_WAIT_TICKS / 20 + " s after joining (screen "
                    + (mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName()) + "), joining again");
                join(mc);
            }
            return;
        }
        if (mc.player == null || mc.world == null) {
            return;
        }
        ticks++;
        if (ticks == 139 && remote(mc) && SkyRenderer.get().serverTraffic().size() < 4 && waited < 1200) {
            // Wait up to a minute for the three replayed flights and the live spawn.
            waited++;
            ticks--;
            return;
        }
        // The window never has focus under Xvfb, which would pop up the pause menu.
        mc.gameSettings.pauseOnLostFocus = false;
        if (ticks >= 60 && mc.currentScreen != null) {
            mc.displayGuiScreen(null);
        }
        mc.gameSettings.hideGUI = true;
        if (ticks == 2 && remote(mc)) {
            Overflight112.LOG.info("Remote join: " + (mc.getIntegratedServer() == null && mc.world.isRemote));
        }
        if (ticks == 2) {
            // The flag file may carry a time of day to shoot at.
            net.minecraft.server.MinecraftServer server = mc.getIntegratedServer();
            if (server != null) {
                server.worlds[0].setWorldTime(startTime(mc));
            }
        }
        if (ticks == 20) {
            spawnFlights(mc);
        }
        if (ticks == 30) {
            // Exercise the client command the way a player would.
            int handled = net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.player, "/overflight status");
            Overflight112.LOG.info("Command status handled: " + handled);
            handled = net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.player, "/overflight spawn airliner_narrowbody 350");
            Overflight112.LOG.info("Command spawn handled: " + handled);
            handled = net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.player, "/overflight list");
            Overflight112.LOG.info("Command list handled: " + handled);
            handled = net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.player, "/overflight probe 350");
            Overflight112.LOG.info("Command probe handled: " + handled);
            handled = net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.player, "/overflight set opacity 0.7");
            Overflight112.LOG.info("Command set handled: " + handled + ", opacity " + SkyRenderer.get().config().trails.opacity);
            handled = net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.player, "/overflight preset fancy");
            Overflight112.LOG.info("Command preset handled: " + handled + ", look " + SkyRenderer.get().config().preset);
            handled = net.minecraftforge.client.ClientCommandHandler.instance.executeCommand(mc.player, "/overflight get");
            Overflight112.LOG.info("Command get handled: " + handled);
        }
        if (ticks == 38) {
            // The server command, over the integrated server and the mod's own channel back to this client.
            net.minecraft.server.MinecraftServer server = mc.getIntegratedServer();
            if (server != null) {
                int ran = server.getCommandManager().executeCommand(server, "airspace spawn airliner_widebody 380 90 smoking");
                Overflight112.LOG.info("Server command handled: " + ran);
            }
        }
        if (ticks == 45) {
            mc.displayGuiScreen(new ConfigScreen(null));
        }
        if (ticks == 50 && mc.currentScreen instanceof ConfigScreen) {
            Overflight112.LOG.info("Autoshot: config screenshot");
            ScreenShotHelper.saveScreenshot(mc.gameDir, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }
        if (ticks == 54 && mc.currentScreen instanceof ConfigScreen) {
            // Type a value and press Done the way a player would.
            Overflight112.LOG.info("Config screen result: " + ((ConfigScreen) mc.currentScreen).selfTest("maxAircraft", "37"));
        }
        if (ticks == 140) {
            Overflight112.LOG.info("Local flights: " + SkyRenderer.get().manualTraffic().size()
                + ", server flights: " + SkyRenderer.get().serverTraffic().size());
            Overflight112.LOG.info("Sky quads: " + SkyRenderer.get().lastQuadCount());
        }
        // Wait for chunks, then look straight up and at a slant; two shots, then quit.
        if (ticks == 100) {
            mc.player.rotationPitch = -80f;
            mc.player.rotationYaw = 0f;
        }
        if (ticks == 140 || ticks == 180) {
            Overflight112.LOG.info("Autoshot: screenshot " + (++shots));
            ScreenShotHelper.saveScreenshot(mc.gameDir, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            mc.player.rotationPitch = -30f;
        }
        if (ticks == 220) {
            Overflight112.LOG.info("Autoshot: done");
            mc.shutdown();
        }
    }

    /** Presses Cancel on a stalled connecting screen, so its connection thread gives up before the next join. */
    private static void cancelConnecting(Minecraft mc) {
        net.minecraft.client.gui.GuiScreen screen = mc.currentScreen;
        if (!(screen instanceof net.minecraft.client.multiplayer.GuiConnecting)) {
            return;
        }
        try {
            // actionPerformed is protected and obfuscated in a release jar: it is GuiScreen's only void (GuiButton) method.
            for (java.lang.reflect.Method m : net.minecraft.client.gui.GuiScreen.class.getDeclaredMethods()) {
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 1 && params[0] == net.minecraft.client.gui.GuiButton.class && m.getReturnType() == void.class) {
                    m.setAccessible(true);
                    m.invoke(screen, new net.minecraft.client.gui.GuiButton(0, 0, 0, ""));
                    return;
                }
            }
        } catch (Exception e) {
            Overflight112.LOG.warn("Autoshot: could not cancel the stalled connection: " + e);
        }
    }

    private void join(Minecraft mc) {
        joins++;
        Overflight112.LOG.info("Autoshot: joining 127.0.0.1:25565 (attempt " + joins + ")");
        net.minecraftforge.fml.client.FMLClientHandler.instance().connectToServer(
            new net.minecraft.client.gui.GuiMultiplayer(new net.minecraft.client.gui.GuiMainMenu()),
            new net.minecraft.client.multiplayer.ServerData("ci", "127.0.0.1:25565", false));
    }

    private static boolean remote(Minecraft mc) {
        try {
            return new String(java.nio.file.Files.readAllBytes(new File(mc.gameDir, "overflight-autoshot").toPath()),
                java.nio.charset.StandardCharsets.UTF_8).contains("remote");
        } catch (java.io.IOException e) {
            return false;
        }
    }

    private static long startTime(Minecraft mc) {
        try {
            String text = new String(java.nio.file.Files.readAllBytes(new File(mc.gameDir, "overflight-autoshot").toPath()),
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
    private static void spawnFlights(Minecraft mc) {
        dev.overflight.core.traffic.AircraftCatalog catalog = dev.overflight.core.traffic.AircraftCatalog.defaults();
        SkyRenderer renderer = SkyRenderer.get();
        double timeS = mc.world.getTotalWorldTime() / 20.0;
        String[] ids = {"airliner_narrowbody", "airliner_widebody"};
        double[] headings = {90.0, 100.0};
        for (int i = 0; i < ids.length; i++) {
            dev.overflight.core.traffic.AircraftType type = catalog.byId(ids[i]);
            double altitude = dev.overflight.core.atmo.Isa.flightLevelToMetres((type.minFlightLevel + type.maxFlightLevel) / 2);
            double speed = type.trueAirspeed(dev.overflight.core.atmo.Isa.temperature(altitude));
            renderer.manualTraffic().add(
                dev.overflight.core.traffic.ManualTraffic.overhead(
                    System.nanoTime(), type, mc.player.posX, mc.player.posZ + 2000.0 * i, altitude, speed,
                    Math.toRadians(headings[i]), timeS, 3000.0, 420.0, 3600.0,
                    i == 0 ? dev.overflight.core.traffic.Flight.Condition.NORMAL
                        : dev.overflight.core.traffic.Flight.Condition.SMOKING));
        }
    }
}
