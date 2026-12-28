package dev.overflight.forge16;

import java.io.File;
import java.util.EnumSet;

import cpw.mods.fml.common.ITickHandler;
import cpw.mods.fml.common.TickType;
import cpw.mods.fml.common.registry.TickRegistry;
import cpw.mods.fml.relauncher.Side;
import org.lwjgl.input.Keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.EnumGameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

import dev.overflight.core.atmo.Isa;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.ManualTraffic;

/**
 * Development aid, armed only by a file named overflight-autoshot in the game directory (CI creates it):
 * opens a creative world from the title screen, puts two airliners overhead, one more through /overflight in chat and
 * a convoy of three through /airspace, takes screenshots and quits.
 * The flag file may carry a time of day to shoot at. Left out of the release jar.
 */
public final class DevAutoShot implements ITickHandler {

    private boolean opened;
    private int ticks = -1;
    private int shots;
    /** Client ticks spent out of a world since the last join attempt, and the attempts made. */
    private int joinWait;
    private int joins;

    private static final int JOIN_WAIT_TICKS = 2400;
    private static final int JOIN_ATTEMPTS = 3;
    private int typedAt = -1;

    private static final String SPAWN_LINE = "/overflight spawn airliner_wide";

    public static void installIfAsked() {
        File flag = new File(Minecraft.getMinecraft().mcDataDir, "overflight-autoshot");
        if (flag.exists()) {
            Overflight16.LOG.info("Autoshot armed");
            TickRegistry.registerTickHandler(new DevAutoShot(), Side.CLIENT);
        }
    }

    @Override
    public void tickStart(EnumSet<TickType> type, Object... data) {}

    @Override
    public void tickEnd(EnumSet<TickType> type, Object... data) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!opened && mc.theWorld == null && mc.currentScreen instanceof GuiMainMenu) {
            opened = true;
            String server = joinTarget(mc);
            if (server != null) {
                join(mc, server);
                return;
            }
            mc.launchIntegratedServer("Autoshot", "Autoshot",
                new WorldSettings(1L, EnumGameType.CREATIVE, true, false, WorldType.FLAT).enableCommands());
            return;
        }
        if (joins > 0 && mc.theWorld == null) {
            // A join can stall on "Connecting to ..." with the server never seeing it (seen once on CI with 1.7.10):
            // after two minutes try again, and after the last try quit so the test fails instead of hanging.
            if (++joinWait >= JOIN_WAIT_TICKS) {
                joinWait = 0;
                cancelConnecting(mc);
                if (joins >= JOIN_ATTEMPTS) {
                    Overflight16.LOG.severe("Autoshot: not in the world after " + joins + " joins, giving up");
                    mc.shutdown();
                    return;
                }
                Overflight16.LOG.warning("Autoshot: no world " + JOIN_WAIT_TICKS / 20 + " s after joining (screen "
                    + (mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName()) + "), joining again");
                join(mc, joinTarget(mc));
            }
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        ticks++;
        // The window never has focus under Xvfb, which would pop up the pause menu.
        mc.gameSettings.pauseOnLostFocus = false;
        // A creative player stays where the test put it (the install test lifts it above the trees) instead of falling.
        if (mc.thePlayer.capabilities.allowFlying) {
            mc.thePlayer.capabilities.isFlying = true;
        }
        if (ticks >= 100 && mc.currentScreen != null) {
            mc.displayGuiScreen(null);
        }
        mc.gameSettings.hideGUI = true;
        if (ticks == 2 && mc.getIntegratedServer() != null) {
            mc.getIntegratedServer().worldServers[0].setWorldTime(startTime(mc));
        }
        if (ticks == 20) {
            spawnFlights(mc);
        }
        // The two ways in for commands: /overflight through the vanilla chat screen (Forge's client command handler),
        // /airspace through the server. Tab completion asks the server too, so the answer comes a few ticks later.
        if (ticks == 30) {
            mc.displayGuiScreen(new DevChat(SPAWN_LINE));
        }
        if (ticks == 31 && mc.currentScreen instanceof DevChat) {
            ((DevChat) mc.currentScreen).type('\t', Keyboard.KEY_TAB);
        }
        // Typed once the completion has come back (the line changed), or after 50 ticks without one.
        if (typedAt < 0 && ticks > 31 && mc.currentScreen instanceof DevChat
            && (!((DevChat) mc.currentScreen).text().equals(SPAWN_LINE) || ticks >= 80)) {
            typedAt = ticks;
            DevChat chat = (DevChat) mc.currentScreen;
            chat.type(' ', Keyboard.KEY_SPACE);
            chat.type('3', Keyboard.KEY_3);
            chat.type('6', Keyboard.KEY_6);
            chat.type('0', Keyboard.KEY_0);
            Overflight16.LOG.info("Chat line before Enter: " + chat.text());
            chat.type('\r', Keyboard.KEY_RETURN);
            Overflight16.LOG.info("Chat closed by Enter: " + (mc.currentScreen == null));
            Overflight16.LOG.info("Manual flights after /overflight spawn: " + SkyRenderer.get().manualTraffic().size());
        }
        if (typedAt > 0 && ticks == typedAt + 2) {
            // Its command is due long after this client has left; the install test looks for it in the server's log.
            mc.thePlayer.sendChatMessage("/airspace convoy 3 airliner_narrowbody vee run say the convoy is overhead");
        }
        // The settings screen: opened from chat, typed into, saved with Done.
        if (ticks == 84) {
            mc.displayGuiScreen(new DevChat("/overflight config"));
        }
        if (ticks == 86 && mc.currentScreen instanceof DevChat) {
            ((DevChat) mc.currentScreen).type('\r', Keyboard.KEY_RETURN);
        }
        if (ticks == 88) {
            Overflight16.LOG.info("Config screen open: " + (mc.currentScreen instanceof ConfigScreen));
        }
        if (ticks == 97 && mc.currentScreen instanceof ConfigScreen) {
            Overflight16.LOG.info("Autoshot: config screenshot");
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, mc.displayWidth, mc.displayHeight);
        }
        if (ticks == 99 && mc.currentScreen instanceof ConfigScreen) {
            Overflight16.LOG.info("Config screen result: " + ((ConfigScreen) mc.currentScreen).selfTest("maxAircraft", "37"));
        }
        if (ticks == 104) {
            mc.thePlayer.rotationPitch = -80f;
            mc.thePlayer.rotationYaw = 0f;
        }
        if (ticks == 140) {
            Overflight16.LOG.info("Local flights: " + SkyRenderer.get().manualTraffic().size()
                + ", server flights: " + SkyRenderer.get().serverTraffic().size());
            Overflight16.LOG.info("Sky quads: " + SkyRenderer.get().lastQuadCount() + ", sprites: "
                + SkyRenderer.get().lastSpriteCount());
            Overflight16.LOG.info("Sky hook seen: " + SkyHook.seen());
            logTextures(mc);
        }
        if (ticks == 140 || ticks == 180) {
            Overflight16.LOG.info("Autoshot: screenshot " + (++shots));
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, mc.displayWidth, mc.displayHeight);
            mc.thePlayer.rotationPitch = -30f;
        }
        if (ticks == 220) {
            Overflight16.LOG.info("Autoshot: done");
            mc.shutdown();
        }
    }

    @Override
    public EnumSet<TickType> ticks() {
        return EnumSet.of(TickType.CLIENT);
    }

    @Override
    public String getLabel() {
        return "Overflight autoshot";
    }

    /** Whether the game's texture lookup finds the mod's textures, and what the first trail vertex looks like. */
    private static void logTextures(Minecraft mc) {
        ResourceLocation[] paths = {SkyRenderer.TRAIL_TEXTURE, SkyRenderer.PUFF_TEXTURE, SkyRenderer.AIRCRAFT_TEXTURE};
        for (ResourceLocation path : paths) {
            boolean found;
            try {
                mc.getResourceManager().getResource(path).getInputStream().close();
                found = true;
            } catch (java.io.IOException e) {
                found = false;
            }
            Overflight16.LOG.info("Texture " + path + " found: " + found);
        }
        dev.overflight.core.render.MeshBuffer trails = SkyRenderer.get().trails();
        if (trails != null) {
            float[] c = trails.colours();
            float max = 0f;
            for (int i = 3; i < trails.vertexCount() * 4; i += 4) {
                max = Math.max(max, c[i]);
            }
            Overflight16.LOG.info("Trail quads " + trails.quadCount() + ", first colour " + c[0] + " " + c[1] + " " + c[2]
                + " " + c[3] + ", max alpha " + max);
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
            Overflight16.LOG.warning("Autoshot: could not cancel the stalled connection: " + e);
        }
    }

    private void join(Minecraft mc, String server) {
        joins++;
        int colon = server.lastIndexOf(':');
        Overflight16.LOG.info("Autoshot: joining " + server + " (attempt " + joins + ")");
        mc.displayGuiScreen(new GuiConnecting(new GuiMainMenu(), mc, server.substring(0, colon),
            Integer.parseInt(server.substring(colon + 1))));
    }

    /** "join host:port" in the flag file joins that server instead of opening a singleplayer world. */
    private static String joinTarget(Minecraft mc) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("join (\\S+:\\d+)").matcher(flagText(mc));
        return m.find() ? m.group(1) : null;
    }

    private static String flagText(Minecraft mc) {
        try {
            return new String(java.nio.file.Files.readAllBytes(new File(mc.mcDataDir, "overflight-autoshot").toPath()),
                java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (java.io.IOException e) {
            return "";
        }
    }

    private static long startTime(Minecraft mc) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\d{1,6}").matcher(flagText(mc));
        return m.find() ? Long.parseLong(m.group()) : 1000L;
    }

    /** Two airliners crossing close overhead, already trailing, so the shots have something to show. */
    private static void spawnFlights(Minecraft mc) {
        AircraftCatalog catalog = AircraftCatalog.defaults();
        SkyRenderer renderer = SkyRenderer.get();
        double timeS = mc.theWorld.getTotalWorldTime() / 20.0;
        String[] ids = {"airliner_narrowbody", "airliner_widebody"};
        double[] headings = {90.0, 100.0};
        for (int i = 0; i < ids.length; i++) {
            AircraftType type = catalog.byId(ids[i]);
            double altitude = Isa.flightLevelToMetres((type.minFlightLevel + type.maxFlightLevel) / 2);
            double speed = type.trueAirspeed(Isa.temperature(altitude));
            renderer.manualTraffic().add(ManualTraffic.overhead(
                System.nanoTime(), type, mc.thePlayer.posX, mc.thePlayer.posZ + 2000.0 * i, altitude, speed,
                Math.toRadians(headings[i]), timeS, 3000.0, 420.0, 3600.0,
                i == 0 ? Flight.Condition.NORMAL : Flight.Condition.SMOKING));
        }
    }

    /** The vanilla chat screen with its key handling reachable, so the autoshot can type into it. */
    private static final class DevChat extends GuiChat {

        DevChat(String text) {
            super(text);
        }

        void type(char c, int key) {
            keyTyped(c, key);
        }

        String text() {
            return inputField.getText();
        }
    }
}
