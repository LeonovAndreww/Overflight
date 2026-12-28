package dev.overflight.fabric175;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Formatting;

import dev.overflight.core.atmo.Isa;
import dev.overflight.core.atmo.SchmidtAppleman;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.ManualTraffic;

/**
 * Client-side command, caught in chat before it reaches the server (see ChatMixin), so it works on any server.
 * /overflight status | list | probe | spawn | clear | types | get | set | preset | config
 */
public final class OverflightCommand {

    private OverflightCommand() {}

    private static final AircraftCatalog CATALOG = AircraftCatalog.defaults();

    private static final String ROOT = "/overflight";
    private static final String USAGE =
        "/overflight status | list | probe [flightLevel] | spawn [type] [flightLevel] [smoking|burning] | clear | types | get | set <option> <value> | preset <name> | config";

    /** A command that cannot run as typed; the message goes to chat in red. */
    static final class UsageException extends RuntimeException {
        UsageException(String message) {
            super(message);
        }
    }

    private static int handled;

    /** How many chat lines this has taken for itself so far. */
    static int handled() {
        return handled;
    }

    /** Runs a chat line if it is an /overflight command; says whether it was one. */
    public static boolean run(String message) {
        String line = message.trim();
        if (!line.equals(ROOT) && !line.startsWith(ROOT + " ")) {
            return false;
        }
        handled++;
        String rest = line.substring(ROOT.length()).trim();
        String[] args = rest.isEmpty() ? new String[0] : rest.split("\\s+");
        try {
            execute(args);
        } catch (UsageException e) {
            say(e.getMessage(), Formatting.RED);
        } catch (RuntimeException e) {
            Overflight175.LOG.error("/overflight " + rest + " failed", e);
            say("The command failed: " + e, Formatting.RED);
        }
        return true;
    }

    /**
     * What Tab offers for a chat line up to the cursor: the words that can stand where its last one is, or null if
     * the line is not an /overflight command with a space after it, and so the server's to complete.
     */
    public static String[] complete(String line) {
        if (!line.startsWith(ROOT + " ")) {
            return null;
        }
        // The last word may still be empty, hence the -1.
        String[] args = line.substring(ROOT.length()).replaceFirst("^\\s+", "").split("\\s+", -1);
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> matching = new ArrayList<String>();
        for (String option : options(args)) {
            if (option.toLowerCase(Locale.ROOT).startsWith(typed)) {
                matching.add(option);
            }
        }
        return matching.toArray(new String[0]);
    }

    /** Hands a chat screen its completions at the end of the tick: it asks from the middle of handling the Tab key. */
    public static void answerTab(final ChatScreen screen, final String[] suggestions) {
        Overflight175.runLater(new Runnable() {
            @Override
            public void run() {
                if (MinecraftClient.getInstance().currentScreen == screen) {
                    screen.setSuggestions(suggestions);
                }
            }
        });
    }

    private static String[] options(String[] args) {
        if (args.length == 1) {
            return new String[] {"status", "list", "probe", "spawn", "clear", "types", "get", "set", "preset", "config"};
        }
        if (args.length == 2 && "set".equals(args[0])) {
            return ConfigOptions.TYPES.keySet().toArray(new String[0]);
        }
        if (args.length == 3 && "set".equals(args[0]) && ConfigOptions.TYPES.get(args[1]) == Boolean.class) {
            return new String[] {"true", "false"};
        }
        if (args.length == 2 && "preset".equals(args[0])) {
            return new String[] {"realistic", "fancy", "chemtrail", "custom"};
        }
        if (args.length == 2 && "spawn".equals(args[0])) {
            return typeIds();
        }
        if (args.length == 4 && "spawn".equals(args[0])) {
            return new String[] {"smoking", "burning"};
        }
        return new String[0];
    }

    /** Adds /overflight to the commands a server offered for the start of a line, if it fits there. */
    public static String[] addRoot(String line, String[] offered) {
        if (!line.startsWith("/") || !ROOT.startsWith(line)) {
            return offered;
        }
        List<String> all = new ArrayList<String>(java.util.Arrays.asList(offered));
        if (!all.contains(ROOT)) {
            all.add(ROOT);
        }
        return all.toArray(new String[0]);
    }

    static void execute(String[] args) {
        if (args.length == 0) {
            throw new UsageException(USAGE);
        }
        SkyRenderer renderer = SkyRenderer.get();
        switch (args[0]) {
            case "status":
                status(renderer);
                break;
            case "list":
                list(renderer);
                break;
            case "probe":
                probe(renderer, args);
                break;
            case "types":
                say("Aircraft types: " + String.join(", ", typeIds()), Formatting.GRAY);
                break;
            case "clear":
                say("Removed " + renderer.manualTraffic().clear() + " manual flight(s).", Formatting.YELLOW);
                break;
            case "spawn":
                spawn(renderer, args);
                break;
            case "get":
                get(renderer);
                break;
            case "set":
                set(renderer, args);
                break;
            case "preset":
                preset(renderer, args);
                break;
            case "config":
                // The chat screen closes right after sending the line, so the settings open on the next tick.
                Overflight175.runLater(new Runnable() {
                    @Override
                    public void run() {
                        MinecraftClient.getInstance().setScreen(new ConfigScreen(null));
                    }
                });
                break;
            default:
                throw new UsageException(USAGE);
        }
    }

    private static void get(SkyRenderer renderer) {
        dev.overflight.core.config.OverflightConfig c = renderer.config();
        say("Overflight settings (look preset: " + c.preset + ", traffic preset: " + c.traffic.preset + ")",
            Formatting.AQUA);
        for (String key : ConfigOptions.TYPES.keySet()) {
            say("  " + key + " = " + ConfigOptions.read(c, key), Formatting.WHITE);
        }
    }

    private static void set(SkyRenderer renderer, String[] args) {
        if (args.length != 3 || !ConfigOptions.TYPES.containsKey(args[1])) {
            throw new UsageException("/overflight set <" + String.join("|", ConfigOptions.TYPES.keySet()) + "> <value>");
        }
        Class<?> type = ConfigOptions.TYPES.get(args[1]);
        Object value;
        if (type == Boolean.class) {
            if (!"true".equals(args[2]) && !"false".equals(args[2])) {
                throw new UsageException("Expected true or false, got " + args[2]);
            }
            value = Boolean.valueOf(args[2]);
        } else if (type == Integer.class) {
            value = Integer.valueOf(parseInt(args[2]));
        } else {
            value = Double.valueOf(parseDouble(args[2]));
        }
        dev.overflight.core.config.OverflightConfig c = renderer.config();
        ConfigOptions.write(c, args[1], value);
        c.sanitise();
        renderer.applyConfig(c);
        ConfigIo.save(c);
        say(args[1] + " = " + ConfigOptions.read(c, args[1]), Formatting.GREEN);
    }

    private static void preset(SkyRenderer renderer, String[] args) {
        if (args.length != 2) {
            throw new UsageException("/overflight preset <realistic|fancy|chemtrail|custom>");
        }
        String name = args[1].toLowerCase(Locale.ROOT);
        if (!java.util.Arrays.asList("realistic", "fancy", "chemtrail", "custom").contains(name)) {
            throw new UsageException("Unknown preset " + args[1] + ". Try realistic, fancy, chemtrail or custom.");
        }
        dev.overflight.core.config.OverflightConfig c = renderer.config();
        c.preset = name;
        c.applyPreset().sanitise();
        renderer.applyConfig(c);
        ConfigIo.save(c);
        say("Preset " + name + " applied.", Formatting.GREEN);
    }

    private static void status(SkyRenderer renderer) {
        say("Overflight status", Formatting.AQUA);
        say(String.format(Locale.ROOT, "  density: %.1f flights/hour per 1000x1000 km", renderer.config().traffic.densityPerHour),
            Formatting.WHITE);
        say("  manual flights: " + renderer.manualTraffic().size(), Formatting.WHITE);
        say("  aircraft in last frame: " + renderer.lastFlightCount() + ", quads: " + renderer.lastQuadCount(),
            Formatting.WHITE);
    }

    private static void list(SkyRenderer renderer) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.field_3805 == null) {
            say("Not in a world.", Formatting.RED);
            return;
        }
        double timeS = mc.world.getLastUpdateTime() / 20.0;
        double eyeX = mc.field_3805.x;
        double eyeY = mc.field_3805.y;
        double eyeZ = mc.field_3805.z;
        List<Flight> flights = renderer.collectFlights(mc, timeS);
        say("Aircraft in range: " + flights.size(), Formatting.AQUA);
        if (flights.isEmpty()) {
            say("  Nothing airborne within " + (int) (renderer.config().graphics.visibleRangeM / 1000.0) + " km.",
                Formatting.GRAY);
            return;
        }
        for (int i = 0; i < flights.size(); i++) {
            Flight flight = flights.get(i);
            double x = flight.xAt(timeS);
            double z = flight.zAt(timeS);
            double ground = Math.hypot(x - eyeX, z - eyeZ);
            double bearing = (Math.toDegrees(Math.atan2(x - eyeX, -(z - eyeZ))) + 360.0) % 360.0;
            double elevation = Math.toDegrees(Math.atan2(flight.altitudeM - eyeY, ground));
            double temperature = Isa.temperature(flight.altitudeM);
            double pressure = Isa.pressure(flight.altitudeM);
            double rh = renderer.relativeHumidity(mc, x, z, flight.altitudeM, timeS);
            boolean forms = SchmidtAppleman.formsContrail(temperature, pressure, rh, flight.type.engine);
            boolean persists = SchmidtAppleman.persistenceRatio(temperature, rh) > 1.0;
            String verdict = !forms ? "no trail" : (persists ? "persistent" : "short");
            Formatting colour = !forms ? Formatting.DARK_GRAY
                : (persists ? Formatting.AQUA : Formatting.GRAY);
            say(String.format(Locale.ROOT, "  %s FL%03d  %.0f km  %03.0f deg  %.1f deg up  RH %.0f%%  %s",
                flight.type.id, (int) Math.round(flight.altitudeM / 30.48), ground / 1000.0, bearing, elevation, rh * 100.0,
                verdict), colour);
        }
    }

    private static void probe(SkyRenderer renderer, String[] args) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.field_3805 == null) {
            say("Not in a world.", Formatting.RED);
            return;
        }
        int level = args.length > 1 ? parseIntBounded(args[1], 50, 700) : 350;
        double timeS = mc.world.getLastUpdateTime() / 20.0;
        double altitude = Isa.flightLevelToMetres(level);
        double temperature = Isa.temperature(altitude);
        double pressure = Isa.pressure(altitude);
        double rh = renderer.relativeHumidity(mc, mc.field_3805.x, mc.field_3805.z, altitude, timeS);
        double overIce = SchmidtAppleman.persistenceRatio(temperature, rh);
        say("Air overhead at FL" + level, Formatting.AQUA);
        say(String.format(Locale.ROOT, "  altitude: %.0f m", altitude), Formatting.WHITE);
        say(String.format(Locale.ROOT, "  temperature: %.1f C", temperature - 273.15), Formatting.WHITE);
        say(String.format(Locale.ROOT, "  pressure: %.0f hPa", pressure / 100.0), Formatting.WHITE);
        say(String.format(Locale.ROOT, "  humidity over water: %.0f%%", rh * 100.0), Formatting.WHITE);
        say(String.format(Locale.ROOT, "  humidity over ice: %.0f%%", overIce * 100.0), Formatting.WHITE);
        AircraftType airliner = CATALOG.byId("airliner_narrowbody");
        boolean forms = SchmidtAppleman.formsContrail(temperature, pressure, rh, airliner.engine);
        say("  an airliner here: " + (!forms ? "leaves nothing" : (overIce > 1.0 ? "leaves a persistent trail" : "leaves a short trail")),
            Formatting.WHITE);
    }

    private static void spawn(SkyRenderer renderer, String[] args) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.field_3805 == null) {
            say("Not in a world.", Formatting.RED);
            return;
        }
        String typeId = args.length > 1 ? args[1] : "airliner_narrowbody";
        AircraftType type = CATALOG.byId(typeId);
        if (type == null) {
            say("No such aircraft type: " + typeId + ". Try /overflight types", Formatting.RED);
            return;
        }
        int level = (type.minFlightLevel + type.maxFlightLevel) / 2;
        if (args.length > 2) {
            level = parseIntBounded(args[2], 50, 700);
        }
        Flight.Condition condition = Flight.Condition.NORMAL;
        if (args.length > 3) {
            if ("smoking".equals(args[3])) {
                condition = Flight.Condition.SMOKING;
            } else if ("burning".equals(args[3])) {
                condition = Flight.Condition.BURNING;
            } else {
                throw new UsageException(USAGE);
            }
        }
        double altitude = Isa.flightLevelToMetres(level);
        double speed = type.trueAirspeed(Isa.temperature(altitude));
        double timeS = mc.world.getLastUpdateTime() / 20.0;
        // Comes in from the west so it crosses the sky rather than receding.
        renderer.manualTraffic().add(ManualTraffic.overhead(System.nanoTime(), type, mc.field_3805.x, mc.field_3805.z,
            altitude, speed, Math.toRadians(90.0), timeS, 12000.0, 420.0, 3600.0, condition));
        say(String.format(Locale.ROOT, "Spawned %s at FL%d (%.0f m/s), overhead in %d s. Look west and up.", type.id, level,
            speed, Math.round(12000.0 / speed)), Formatting.AQUA);
    }

    private static String[] typeIds() {
        List<String> ids = new ArrayList<String>();
        for (AircraftType type : CATALOG.types()) {
            ids.add(type.id);
        }
        return ids.toArray(new String[0]);
    }

    private static void say(String text, Formatting colour) {
        LiteralText line = new LiteralText(text);
        line.getStyle().setFormatting(colour);
        MinecraftClient.getInstance().inGameHud.getChatHud().addMessage(line);
    }

    private static int parseInt(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new UsageException("'" + text + "' is not a whole number");
        }
    }

    private static int parseIntBounded(String text, int min, int max) {
        int value = parseInt(text);
        if (value < min || value > max) {
            throw new UsageException(value + " is out of range, expected " + min + " to " + max);
        }
        return value;
    }

    private static double parseDouble(String text) {
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException e) {
            throw new UsageException("'" + text + "' is not a number");
        }
        // As CommandBase does on the Forge builds: NaN and infinities are not numbers a setting can take.
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new UsageException("'" + text + "' is not a number");
        }
        return value;
    }
}
