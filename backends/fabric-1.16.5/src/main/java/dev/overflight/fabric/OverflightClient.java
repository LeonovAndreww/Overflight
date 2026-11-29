package dev.overflight.fabric;

import dev.overflight.api.Overflight;
import dev.overflight.core.config.OverflightConfig;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.FlightRequests;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.multiplayer.ClientLevel;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;

import java.util.List;

public class OverflightClient implements ClientModInitializer {
	public static final String MOD_ID = OverflightCommon.MOD_ID;
	private static final Logger LOGGER = LogManager.getLogger(MOD_ID);
	private static final AircraftCatalog CATALOG = AircraftCatalog.defaults();
	private static final double TICKS_PER_SECOND = 20.0;

	private static SkyRenderer renderer;

	@Override
	public void onInitializeClient() {
		OverflightConfig config = ConfigIo.load();
		renderer = new SkyRenderer(config);
		SkyPipeline.register();
		renderer.register();
		new OverflightCommands(renderer).register();
		Overflight.install(renderer);
		// Dev-only screenshot hook: its class is stripped from release jars.
		try {
			java.lang.reflect.Method hook = Class.forName("dev.overflight.fabric.DevAutoShot").getDeclaredMethod("installIfAsked");
			hook.setAccessible(true);
			hook.invoke(null);
		} catch (ClassNotFoundException ignored) {
			// not present in a release jar
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("DevAutoShot hook failed", e);
		}

		// Hand-placed flights belong to the world they were requested in: leaving must not carry them
		// into the next server or save, where the clock is different and they would hang about or vanish.
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> renderer.manualTraffic().clear());

		ClientPlayNetworking.registerGlobalReceiver(AirspacePayload.TYPE,
				(client, handler, buf, sender) -> {
					AirspacePayload payload = AirspacePayload.read(buf);
					client.execute(() -> receive(payload));
				});

		LOGGER.info("Overflight is watching the sky ({} preset, {} flights/hour)",
				config.preset, config.traffic.densityPerHour);
	}

	/** The most aircraft one request can put up; the command's own limit. */
	private static final int MAX_PER_REQUEST = 24;
	/** The most requested aircraft in the sky at once. */
	private static final int MAX_MANUAL_FLIGHTS = 256;
	/** How far ahead of this client's clock a request's issue tick may be and still be believed. */
	private static final long MAX_TICK_LEAD = 20L * 60L;

	/**
	 * An operator put something in the sky. The request travels, not the
	 * aircraft: this client builds them itself, from the same code the server
	 * would have used, so everyone ends up with identical flights.
	 */
	private static void receive(AirspacePayload payload) {
		if (renderer == null) {
			return;
		}
		if (payload.action() == AirspacePayload.ACTION_CLEAR) {
			renderer.manualTraffic().clear();
			return;
		}

		AircraftType type = CATALOG.byId(payload.typeId());
		ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		if (type == null || level == null) {
			return;
		}
		// The server is trusted to mean well, not to send sane numbers: one
		// count of two billion would have the client allocate until it froze.
		if (!Double.isFinite(payload.overX()) || !Double.isFinite(payload.overZ())
				|| !Double.isFinite(payload.headingDeg())
				|| renderer.manualTraffic().size() >= MAX_MANUAL_FLIGHTS) {
			return;
		}
		int count = Math.max(1, Math.min(payload.count(), MAX_PER_REQUEST));
		// 0 means "the middle of the type's band"; FlightRequests resolves it.
		int flightLevel = payload.flightLevel() <= 0 ? 0 : Math.max(50, Math.min(payload.flightLevel(), 700));

		// Built at the moment the operator asked, not when this client heard: a request replayed to
		// a player who joined later must give the flights everyone else already has. A tick from the
		// future (clock skew beyond a minute, or a forged packet) falls back to this client's clock.
		long now = level.getGameTime();
		long issued = payload.issuedTick();
		long tick = issued >= 0 && issued <= now + MAX_TICK_LEAD ? issued : now;
		double timeS = tick / TICKS_PER_SECOND;
		Flight.Condition[] conditions = Flight.Condition.values();
		int index = payload.condition();
		Flight.Condition condition = index >= 0 && index < conditions.length
				? conditions[index] : Flight.Condition.NORMAL;

		// Seeded from the request rather than the clock, so every client names
		// the same aircraft the same thing and a later clear removes all of them.
		long idBase = ((long) payload.typeId().hashCode() << 20)
				^ Double.doubleToLongBits(payload.overX())
				^ tick;

		List<Flight> flights = FlightRequests.build(type, payload.overX(), payload.overZ(),
				flightLevel, payload.headingDeg(), condition,
				count, payload.formation(), timeS, idBase);
		for (int i = 0; i < flights.size(); i++) {
			renderer.manualTraffic().add(flights.get(i));
		}
		LOGGER.info("Airspace request received: {} flight(s), issued at tick {}", flights.size(), tick);
	}

	/** The live renderer, or null before the client has finished starting. */
	public static SkyRenderer renderer() {
		return renderer;
	}
}
