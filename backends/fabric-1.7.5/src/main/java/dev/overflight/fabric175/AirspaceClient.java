package dev.overflight.fabric175;

import java.io.IOException;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.client.world.ClientWorld;

import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.AirspaceLog;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.FlightRequests;

/** The client half of the shared sky: builds the flights a server asked for. */
public final class AirspaceClient {

    /** How far ahead of this client's clock a request's issue tick may be and still be believed. */
    private static final long MAX_TICK_LEAD = 20L * 60L;
    private static final int MAX_PER_REQUEST = 24;
    private static final AircraftCatalog CATALOG = AircraftCatalog.defaults();

    private static final Queue<AirspaceMessage> PENDING = new ConcurrentLinkedQueue<AirspaceMessage>();

    private AirspaceClient() {}

    /** Takes a payload off the mod's channel; it is applied at the end of the client tick. */
    public static void receive(byte[] payload) {
        try {
            PENDING.add(AirspaceMessage.fromBytes(payload));
        } catch (IOException e) {
            Overflight175.LOG.warn("Ignored a malformed airspace message: " + e);
        }
    }

    /** End of a client tick. What a server put in the sky lasts through its dimensions and goes with the connection. */
    static void tick(ClientWorld world) {
        if (world == null) {
            PENDING.clear();
            SkyRenderer.get().serverTraffic().clear();
            return;
        }
        AirspaceMessage message;
        while ((message = PENDING.poll()) != null) {
            if (message.action == AirspaceMessage.ACTION_CLEAR) {
                SkyRenderer.get().serverTraffic().clear();
            } else {
                add(message.request, world.getLastUpdateTime());
            }
        }
    }

    private static void add(AirspaceLog.Request request, long now) {
        AircraftType type = CATALOG.byId(request.typeId);
        // The server is trusted to mean well, not to send sane numbers.
        if (type == null || !finite(request.overX) || !finite(request.overZ) || !finite(request.headingDeg)) {
            return;
        }
        int count = Math.max(1, Math.min(request.count, MAX_PER_REQUEST));
        int flightLevel = request.flightLevel <= 0 ? 0 : Math.max(50, Math.min(request.flightLevel, 700));
        Flight.Condition[] conditions = Flight.Condition.values();
        Flight.Condition condition = request.condition >= 0 && request.condition < conditions.length
            ? conditions[request.condition]
            : Flight.Condition.NORMAL;
        // Built at the moment the operator asked, not when this client heard: a request replayed to a player who
        // logged in later must give the flights everyone else already has. A tick from the future (clock skew beyond
        // a minute, or a forged packet) falls back to this client's clock.
        long tick = request.issuedTick >= 0 && request.issuedTick <= now + MAX_TICK_LEAD ? request.issuedTick : now;
        long idBase = ((long) request.typeId.hashCode() << 20) ^ Double.doubleToLongBits(request.overX) ^ tick;
        List<Flight> flights = FlightRequests.build(type, request.overX, request.overZ, flightLevel,
            request.headingDeg, condition, count, request.formation, tick / 20.0, idBase);
        for (Flight flight : flights) {
            SkyRenderer.get().serverTraffic().add(flight);
        }
        Overflight175.LOG.info("Airspace request received: " + flights.size() + " flight(s), issued at tick " + tick);
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }
}
