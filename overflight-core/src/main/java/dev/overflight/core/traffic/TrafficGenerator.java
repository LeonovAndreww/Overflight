package dev.overflight.core.traffic;

import dev.overflight.core.atmo.Isa;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.PriorityQueue;
import java.util.List;
import java.util.Map;

/**
 * Produces the aircraft overhead at a given moment.
 *
 * Nothing is spawned or remembered. The map is tiled into cells and time into
 * slots; each pair yields a seed, the seed yields the departures, and asking the
 * same question twice always gives the same sky. That is what lets a server hand
 * a client one seed instead of a stream of positions, and what lets the mod run
 * with no server at all.
 */
public final class TrafficGenerator {
    /** Cell edge in metres. Large enough that a whole leg starts within a neighbour. */
    private static final double CELL_M = 512000.0;
    /** Departures are drawn per cell per slot. */
    private static final double SLOT_S = 600.0;
    /**
     * How long one cruise leg lasts. Must exceed the longest trail lifetime, or
     * a trail would vanish the moment its aircraft finished its leg, minutes
     * before the ice in it would really have gone.
     */
    private static final double LEG_S = 3600.0;
    /** Cells to search either side of the observer's own. */
    private static final int CELL_REACH = 2;
    /** Vertical separation between usable cruise levels, in flight levels. */
    private static final int LEVEL_STEP = 10;
    /** Lateral spacing inside a formation, in wingspans. */
    private static final double FORMATION_SPACING = 3.0;

    /** Bounds work even when the renderer or another mod passes extreme inputs. */
    public static final double MAX_DENSITY = 700.0;
    public static final double MAX_TRAIL_WINDOW_S = 14400.0;
    public static final double MAX_PERSISTENCE_MULTIPLIER = 6.0;
    static final int CACHE_LIMIT = 1024;
    private static final int DEPARTURE_LIMIT = 48;
    private static final int FORMATION_LIMIT = 4;
    private static final int RESULT_LIMIT = 512;

    private static final Comparator<Ranked> ENCOUNTER_ORDER = new Comparator<Ranked>() {
        @Override public int compare(Ranked first, Ranked second) {
            return Integer.compare(first.order, second.order);
        }
    };
    private static final Comparator<Ranked> NEAREST_FIRST = new Comparator<Ranked>() {
        @Override public int compare(Ranked first, Ranked second) {
            int distance = Double.compare(first.distance, second.distance);
            return distance != 0 ? distance : ENCOUNTER_ORDER.compare(first, second);
        }
    };
    private static final Comparator<Ranked> FARTHEST_FIRST = Collections.reverseOrder(NEAREST_FIRST);

    private final AircraftCatalog catalog;

    /**
     * Departures already worked out, per cell and slot. They follow from the
     * seed alone, so there is no reason to draw them again every frame; only
     * which of them are close enough to keep depends on the moment.
     */
    private final Map<CellSlot, List<Flight>> departures = new LinkedHashMap<CellSlot, List<Flight>>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<CellSlot, List<Flight>> eldest) {
            return size() > CACHE_LIMIT;
        }
    };
    private long cachedSeed;
    private double cachedMean = Double.NaN;

    public TrafficGenerator(AircraftCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * Every aircraft airborne within {@code radiusM} of the given point.
     * Returns a fresh mutable list so callers can append requested flights.
     *
     * @param worldSeed      shared between all clients; the whole sky follows from it
     * @param timeS          seconds on a clock all clients agree on
     * @param densityPerHour flights entering a 1000 x 1000 km area each hour
     * @param maxAircraft    keeps the nearest this many and drops the rest
     */
    public List<Flight> collect(long worldSeed, double timeS, double centreX, double centreZ,
                                double radiusM, double densityPerHour, int maxAircraft) {
        return collect(worldSeed, timeS, centreX, centreZ, radiusM, densityPerHour,
                maxAircraft, LEG_S);
    }

    /**
     * Returns a fresh mutable list so callers can append requested flights.
     *
     * @param trailWindowS how far back a trail can still be hanging in the sky,
     *                     which is what decides whether a flight is worth keeping
     */
    public synchronized List<Flight> collect(long worldSeed, double timeS,
                                             double centreX, double centreZ,
                                             double radiusM, double densityPerHour,
                                             int maxAircraft, double trailWindowS) {
        int cap = Math.min(maxAircraft, RESULT_LIMIT);
        if (cap <= 0 || !(densityPerHour > 0) || !(radiusM > 0)
                || !isFinite(timeS) || !isFinite(centreX) || !isFinite(centreZ)
                || Math.abs(timeS) > 1.0e12 || Math.abs(centreX) > 1.0e12 || Math.abs(centreZ) > 1.0e12
                || catalog.types().isEmpty()) {
            return new ArrayList<Flight>(0);
        }
        trailWindowS = trailWindowS > 0 ? Math.min(trailWindowS, MAX_TRAIL_WINDOW_S) : 0.0;
        PriorityQueue<Ranked> nearest = new PriorityQueue<Ranked>(cap, FARTHEST_FIRST);
        int matched = 0;

        long centreCellX = (long) StrictMath.floor(centreX / CELL_M);
        long centreCellZ = (long) StrictMath.floor(centreZ / CELL_M);
        // A flight's trail outlives its leg, so legs that ended up to a trail's
        // lifetime ago still count. Leaving them out took every trail away
        // whole, in one frame, the moment its aircraft finished.
        long firstSlot = (long) StrictMath.floor((timeS - LEG_S - trailWindowS) / SLOT_S);
        long lastSlot = (long) StrictMath.floor(timeS / SLOT_S);

        // Flights entering a 1000 x 1000 km area per hour, converted to a mean
        // count for one cell over one slot.
        double requestedMean = Math.min(densityPerHour, MAX_DENSITY) / (1.0e12 * 3600.0) * CELL_M * CELL_M * SLOT_S;
        // Preserve the ordinary presets, including Busy. At a deliberately
        // long look-back, lower the density smoothly to a fixed per-cell
        // expectation instead of admitting the product of two maxima.
        double mean = Math.min(requestedMean, 350.0 / (7 + StrictMath.ceil(trailWindowS / SLOT_S)));

        if (worldSeed != cachedSeed || mean != cachedMean) {
            departures.clear();
            cachedSeed = worldSeed;
            cachedMean = mean;
        }
        for (long cellX = centreCellX - CELL_REACH; cellX <= centreCellX + CELL_REACH; cellX++) {
            for (long cellZ = centreCellZ - CELL_REACH; cellZ <= centreCellZ + CELL_REACH; cellZ++) {
                for (long slot = firstSlot; slot <= lastSlot; slot++) {
                    CellSlot key = new CellSlot(cellX, cellZ, slot);
                    List<Flight> drawn = departures.get(key);
                    if (drawn == null) {
                        drawn = generateCell(worldSeed, cellX, cellZ, slot, mean);
                        departures.put(key, drawn);
                    }
                    for (int i = 0; i < drawn.size(); i++) {
                        Flight flight = drawn.get(i);
                        // Kept if its track came close at any point still
                        // carrying a trail, not merely if the aircraft is close
                        // right now.
                        if (flight.startTimeS <= timeS
                                && flight.startTimeS + flight.durationS + trailWindowS >= timeS
                                && flight.closestApproach(timeS - trailWindowS, timeS,
                                        centreX, centreZ) <= radiusM) {
                            // Rank by the whole leg, not the sliding trail window.
                            double distance = flight.closestApproach(flight.startTimeS,
                                    flight.startTimeS + flight.durationS, centreX, centreZ);
                            Ranked candidate = new Ranked(flight, distance, matched++);
                            if (nearest.size() < cap) {
                                nearest.add(candidate);
                            } else if (NEAREST_FIRST.compare(candidate, nearest.peek()) < 0) {
                                nearest.remove();
                                nearest.add(candidate);
                            }
                        }
                    }
                }
            }
        }

        List<Ranked> ranked = new ArrayList<Ranked>(nearest);
        Collections.sort(ranked, matched > cap ? NEAREST_FIRST : ENCOUNTER_ORDER);
        List<Flight> result = new ArrayList<Flight>(ranked.size());
        for (Ranked item : ranked) {
            result.add(item.flight);
        }
        return result;
    }

    private static boolean isFinite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    synchronized int cachedCellCount() {
        return departures.size();
    }

    private List<Flight> generateCell(long worldSeed, long cellX, long cellZ,
                                      long slot, double mean) {
        List<Flight> out = new ArrayList<Flight>();
        Rng rng = new Rng(Rng.seedOf(worldSeed, cellX, cellZ, slot));
        int departures = Math.min(DEPARTURE_LIMIT, rng.poisson(mean));

        for (int i = 0; i < departures; i++) {
            AircraftType type = catalog.pick(rng);
            double startX = (cellX + rng.nextDouble()) * CELL_M;
            double startZ = (cellZ + rng.nextDouble()) * CELL_M;
            double heading = rng.nextDouble() * 2.0 * StrictMath.PI;
            double startTime = (slot + rng.nextDouble()) * SLOT_S;

            int level = cruiseLevel(rng, type, heading);
            double altitude = Isa.flightLevelToMetres(level);
            double speed = type.trueAirspeed(Isa.temperature(altitude));

            int minFormation = Math.max(1, Math.min(FORMATION_LIMIT, type.minFormation));
            int maxFormation = Math.max(minFormation, Math.min(FORMATION_LIMIT, type.maxFormation));
            int formation = minFormation + (maxFormation > minFormation
                    ? rng.nextInt(maxFormation - minFormation + 1) : 0);

            for (int member = 0; member < formation; member++) {
                // Members sit off the leader's wing, so a flight of fighters
                // draws several parallel trails rather than one.
                double offset = member * type.wingspanM * FORMATION_SPACING;
                double sideX = StrictMath.cos(heading) * offset;
                double sideZ = StrictMath.sin(heading) * offset;

                out.add(new Flight(
                        Rng.seedOf(worldSeed, cellX, cellZ, slot, i, member),
                        type, startX + sideX, startZ + sideZ, heading, altitude, speed,
                        startTime, LEG_S, member, formation));
            }
        }
        return out;
    }

    private static final class Ranked {
        final Flight flight;
        final double distance;
        final int order;

        Ranked(Flight flight, double distance, int order) {
            this.flight = flight;
            this.distance = distance;
            this.order = order;
        }
    }

    private static final class CellSlot {
        final long cellX;
        final long cellZ;
        final long slot;

        CellSlot(long cellX, long cellZ, long slot) {
            this.cellX = cellX;
            this.cellZ = cellZ;
            this.slot = slot;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof CellSlot)) {
                return false;
            }
            CellSlot that = (CellSlot) other;
            return cellX == that.cellX && cellZ == that.cellZ && slot == that.slot;
        }

        @Override
        public int hashCode() {
            long h = cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL ^ slot;
            return (int) (h ^ (h >>> 32));
        }
    }

    /**
     * Picks a cruise level obeying the semicircular rule: aircraft heading east
     * fly odd levels, aircraft heading west fly even ones, which is what keeps
     * opposing traffic a thousand feet apart in reality and what makes a sky
     * full of crossing trails look right.
     */
    private static int cruiseLevel(Rng rng, AircraftType type, double heading) {
        double degrees = StrictMath.toDegrees(heading);
        boolean eastbound = degrees < 180.0;

        int lowStep = type.minFlightLevel / LEVEL_STEP;
        int highStep = type.maxFlightLevel / LEVEL_STEP;
        int steps = Math.max(1, highStep - lowStep);
        int chosen = lowStep + rng.nextInt(steps + 1);

        // Odd multiples of ten flight levels eastbound, even ones westbound.
        if ((chosen % 2 == 0) == eastbound) {
            chosen += (chosen < highStep) ? 1 : -1;
        }
        return chosen * LEVEL_STEP;
    }
}
