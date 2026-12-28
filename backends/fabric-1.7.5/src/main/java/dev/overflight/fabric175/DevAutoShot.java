package dev.overflight.fabric175;

import java.io.File;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.ConnectScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.util.ScreenshotUtils;
import net.minecraft.command.AbstractCommand;
import net.minecraft.command.Command;
import net.minecraft.command.CommandSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandRegistry;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.GameMode;
import net.minecraft.world.level.LevelGeneratorType;
import net.minecraft.world.level.LevelInfo;

/**
 * Development aid, armed only by a file named overflight-autoshot in the game directory (CI creates it): opens a
 * creative world from the title screen, or joins the server on this machine if the file says "remote", presses Tab in
 * chat, runs the commands, looks up at the sky, takes screenshots, leaves the world and quits.
 * The flag file may carry a time of day to shoot at.
 */
public final class DevAutoShot implements Overflight175.Ticker {

    private boolean opened;
    private int ticks = -1;
    private int shots;
    /** Client ticks spent out of a world since the last join attempt, and the attempts made. */
    private int joinWait;
    private int joins;
    /** Ticks spent waiting on the server for something, with the script held still. */
    private int waited;
    private int tabLine;
    private boolean tabPressed;
    private boolean sentToNether;
    private boolean leaving;

    private static final int JOIN_WAIT_TICKS = 2400;
    private static final int JOIN_ATTEMPTS = 3;
    private static final int WAIT_TICKS = 1200;
    /** Typed into chat, then Tab: the mod's own command, its name among the server's, the server's command, and one
     * the server would run later. */
    private static final String[] TAB_LINES = {"/overflight sp", "/overflight spawn airliner_w",
        "/overflight set detailedT", "/overfl", "/airspace con", "/airspace convoy 3 airliner_n",
        "/airspace spawn cargo run weat", "/airspace spawn cargo run /weather thun"};

    @Override
    public void tick(MinecraftClient mc) {
        if (leaving) {
            if (mc.world == null) {
                leaving = false;
                Overflight175.LOG.info("After leaving: local flights " + SkyRenderer.get().manualTraffic().size()
                    + ", server flights " + SkyRenderer.get().serverTraffic().size());
                Overflight175.LOG.info("Autoshot: done");
                mc.scheduleStop();
            }
            return;
        }
        if (!opened && mc.world == null && mc.currentScreen instanceof TitleScreen) {
            opened = true;
            if (remote(mc)) {
                join(mc);
                return;
            }
            mc.startIntegratedServer("Autoshot", "Autoshot",
                new LevelInfo(1L, GameMode.CREATIVE, true, false, LevelGeneratorType.FLAT).enableCommands());
            return;
        }
        if (joins > 0 && mc.world == null) {
            // A join can stall on "Connecting to ..." with the server never seeing it: after two minutes try again,
            // and after the last try quit so the job fails instead of hanging.
            if (++joinWait >= JOIN_WAIT_TICKS) {
                joinWait = 0;
                cancelConnecting(mc);
                if (joins >= JOIN_ATTEMPTS) {
                    Overflight175.LOG.error("Autoshot: not in the world after " + joins + " joins, giving up");
                    mc.scheduleStop();
                    return;
                }
                join(mc);
            }
            return;
        }
        if (mc.field_3805 == null || mc.world == null) {
            return;
        }
        if (ticks == 10 && tabLine < TAB_LINES.length) {
            pressTab(mc);
            return;
        }
        if (ticks == 138 && SkyRenderer.get().serverTraffic().size() < (remote(mc) ? 4 : 1) && waited++ < WAIT_TICKS) {
            // The server's flights take their time: one here; on a remote server three replayed and one live.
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
        if (ticks == 32 && mc.getServer() != null) {
            // The server command, over the integrated server and the mod's channel back to this client.
            mc.field_3805.method_1262("/airspace spawn airliner_widebody 380 90 smoking");
            mc.field_3805.method_1262("/airspace spawn nonsense");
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
            Overflight175.LOG.info("Remote join: " + (mc.getServer() == null));
            Overflight175.LOG.info("Local flights: " + SkyRenderer.get().manualTraffic().size() + ", server flights: "
                + SkyRenderer.get().serverTraffic().size() + ", manual or server flights listed: " + listed(mc));
            Overflight175.LOG.info("Sky quads: " + SkyRenderer.get().lastQuadCount() + ", sprites: "
                + SkyRenderer.get().lastSpriteCount());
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
        if (ticks == 220 && mc.getServer() != null && waited < 2 * WAIT_TICKS) {
            // Another dimension of the same server: its aircraft have to outlive the change of client world.
            if (!sentToNether) {
                sentToNether = true;
                sendToNether(mc);
            }
            if (mc.world.dimension.dimensionType != -1) {
                waited++;
                ticks--;
                return;
            }
            Overflight175.LOG.info("In the Nether: server flights " + SkyRenderer.get().serverTraffic().size());
        }
        if (ticks == 221) {
            leaving = true;
            mc.world.disconnect();
            mc.connect((net.minecraft.client.world.ClientWorld) null);
            mc.setScreen(new TitleScreen());
        }
    }

    /** Flights asked for by hand or by the server that /overflight list shows, out of all it shows. */
    private static int listed(MinecraftClient mc) {
        double timeS = mc.world.getLastUpdateTime() / 20.0;
        java.util.List<dev.overflight.core.traffic.Flight> all = SkyRenderer.get().collectFlights(mc, timeS);
        all.retainAll(SkyRenderer.get().airborneManual(timeS));
        return all.size();
    }

    /** One line of TAB_LINES: open chat with it, press Tab, wait for the text to change, log what it became. */
    private void pressTab(MinecraftClient mc) {
        String line = TAB_LINES[tabLine];
        if (!tabPressed) {
            tabPressed = true;
            waited = 0;
            ChatScreen chat = new ChatScreen(line);
            mc.setScreen(chat);
            try {
                // keyTyped is protected and has another name in a release jar: ChatScreen's only (char, int) method.
                for (java.lang.reflect.Method m : ChatScreen.class.getDeclaredMethods()) {
                    if (java.util.Arrays.equals(m.getParameterTypes(), new Class<?>[] {char.class, int.class})) {
                        m.setAccessible(true);
                        m.invoke(chat, '\t', org.lwjgl.input.Keyboard.KEY_TAB);
                    }
                }
            } catch (ReflectiveOperationException e) {
                Overflight175.LOG.error("Autoshot: could not press Tab", e);
            }
            return;
        }
        String text = chatText(mc);
        if (line.equals(text) && waited++ < 200) {
            return;
        }
        Overflight175.LOG.info("Tab: '" + line + "' -> '" + text + "'");
        mc.setScreen(null);
        tabPressed = false;
        waited = 0;
        tabLine++;
    }

    private static String chatText(MinecraftClient mc) {
        try {
            for (java.lang.reflect.Field f : ChatScreen.class.getDeclaredFields()) {
                if (f.getType() == TextFieldWidget.class && mc.currentScreen instanceof ChatScreen) {
                    f.setAccessible(true);
                    return ((TextFieldWidget) f.get(mc.currentScreen)).getText();
                }
            }
        } catch (ReflectiveOperationException e) {
            Overflight175.LOG.error("Autoshot: could not read the chat line", e);
        }
        return null;
    }

    /** Moves the player on the server's own thread, by way of a command only this test knows. */
    private static void sendToNether(MinecraftClient mc) {
        ((CommandRegistry) mc.getServer().getCommandManager()).registerCommand(new AbstractCommand() {
            @Override
            public String getCommandName() {
                return "autoshotnether";
            }

            @Override
            public String getUsageTranslationKey(CommandSource source) {
                return "/autoshotnether";
            }

            @Override
            public void execute(CommandSource source, String[] args) {
                MinecraftServer.getServer().getPlayerManager().teleportToDimension(getAsPlayer(source), -1);
            }

            @Override
            public int compareTo(Object other) {
                return compareTo((Command) other);
            }
        });
        mc.field_3805.method_1262("/autoshotnether");
    }

    private void join(MinecraftClient mc) {
        joins++;
        Overflight175.LOG.info("Autoshot: joining 127.0.0.1:25565 (attempt " + joins + ")");
        mc.setScreen(new ConnectScreen(new TitleScreen(), mc, new ServerInfo("ci", "127.0.0.1:25565")));
    }

    /** Presses Cancel on a stalled connecting screen, so its connection thread gives up before the next join. */
    private static void cancelConnecting(MinecraftClient mc) {
        if (!(mc.currentScreen instanceof ConnectScreen)) {
            return;
        }
        try {
            // Protected, and renamed in a release jar: Screen's only void (ButtonWidget) method.
            for (java.lang.reflect.Method m : Screen.class.getDeclaredMethods()) {
                if (java.util.Arrays.equals(m.getParameterTypes(), new Class<?>[] {ButtonWidget.class})) {
                    m.setAccessible(true);
                    m.invoke(mc.currentScreen, new ButtonWidget(0, 0, 0, ""));
                    return;
                }
            }
        } catch (ReflectiveOperationException e) {
            Overflight175.LOG.warn("Autoshot: could not cancel the stalled connection: " + e);
        }
    }

    private static boolean remote(MinecraftClient mc) {
        return flag(mc).contains("remote");
    }

    private static String flag(MinecraftClient mc) {
        try {
            return new String(java.nio.file.Files.readAllBytes(new File(mc.runDirectory, "overflight-autoshot").toPath()),
                java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (java.io.IOException e) {
            return "";
        }
    }

    private static void shoot(MinecraftClient mc) {
        ScreenshotUtils.saveScreenshot(mc.runDirectory, mc.width, mc.height, mc.getFramebuffer());
    }

    private static long startTime(MinecraftClient mc) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{1,6}").matcher(flag(mc));
        return m.find() ? Long.parseLong(m.group()) : 1000L;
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
