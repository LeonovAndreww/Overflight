package dev.overflight.fabric175;

import dev.overflight.core.atmo.SampleClock;
import dev.overflight.core.atmo.WorldScope;

import java.util.Arrays;
import java.util.List;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.dimension.Dimension;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.block.material.Material;

import dev.overflight.core.atmo.HumidityField;
import dev.overflight.core.atmo.Illumination;
import dev.overflight.core.atmo.Isa;
import dev.overflight.core.atmo.SchmidtAppleman;
import dev.overflight.core.config.OverflightConfig;
import dev.overflight.core.render.AircraftMeshBuilder;
import dev.overflight.core.render.MeshBuffer;
import dev.overflight.core.render.SkyProjection;
import dev.overflight.core.render.TrailMeshBuilder;
import dev.overflight.core.render.TrailPuffBuilder;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.traffic.ManualTraffic;
import dev.overflight.core.traffic.TrafficGenerator;
import dev.overflight.core.trail.SkySample;
import dev.overflight.core.trail.Trail;
import dev.overflight.core.trail.TrailSampler;
import dev.overflight.core.trail.TrailSettings;

/**
 * The sky for 1.7.5: reads the world and builds the meshes ({@link #extract}), then {@link SkyDraw} draws them.
 * Both run on the render thread, from the end of {@code WorldRenderer.renderSky}. Nothing here decides what the sky
 * looks like; that all lives in the core.
 */
public final class SkyRenderer {

    static final Identifier TRAIL_TEXTURE = new Identifier(Overflight175.MODID, "textures/trail.png");
    static final Identifier AIRCRAFT_TEXTURE = new Identifier(Overflight175.MODID, "textures/aircraft.png");
    static final Identifier PUFF_TEXTURE = new Identifier(Overflight175.MODID, "textures/puff.png");

    private static final double TICKS_PER_SECOND = 20.0;
    private static final long DAY_LENGTH_TICKS = 24000L;
    private static final double REUSE_WINDOW_S = 0.04;
    private static final double SMOKE_LIFETIME_S = 90.0;
    /** Brightness of the moon by phase, full moon first (as in the newer versions). */
    private static final float[] MOON_BRIGHTNESS = {1.0f, 0.75f, 0.5f, 0.25f, 0.0f, 0.25f, 0.5f, 0.75f};

    private static SkyRenderer instance;

    private final TrailMeshBuilder meshBuilder = new TrailMeshBuilder();
    private final TrailPuffBuilder puffBuilder = new TrailPuffBuilder();
    private final AircraftMeshBuilder aircraftBuilder = new AircraftMeshBuilder();
    private final ManualTraffic manual = new ManualTraffic();
    private final ManualTraffic server = new ManualTraffic();
    private final double[] tint = new double[3];
    private final double[] sun = new double[3];
    private final EmissionAir air = new EmissionAir();
    private final int[] skyColours = {0, 0xFF78A7FF, 0xFFFFFFFF};
    /** Every trail, sampled ten times a second and drawn anew each frame. */
    private final SkySample sky = new SkySample();

    private final MeshBuffer trailMesh = new MeshBuffer();
    private final MeshBuffer aircraftMesh = new MeshBuffer();
    private final MeshBuffer puffMesh = new MeshBuffer();

    private OverflightConfig config;
    private TrafficGenerator traffic;
    private TrailSettings trailSettings;
    private SkyProjection projection;
    private HumidityField humidity;
    private long humiditySeed = Long.MIN_VALUE;
    private double shellRadiusInUse;
    private double[] lastBuildKey;
    private double lastBuildTimeS;
    private long lastBuildNanos;
    private float clearSky = 1.0f;
    private long lastClearNanos;
    private double convection = 0.5;
    private final SampleClock convectionClock = new SampleClock();
    private final WorldScope worldScope = new WorldScope();
    private int lastFlightCount;
    private int lastQuadCount;

    private SkyRenderer(OverflightConfig config) {
        applyConfig(config);
    }

    public static synchronized SkyRenderer get() {
        if (instance == null) {
            instance = new SkyRenderer(ConfigIo.load());
        }
        return instance;
    }

    /** Rebuilds everything derived from the config. */
    public void applyConfig(OverflightConfig config) {
        this.config = config;
        this.traffic = new TrafficGenerator(AircraftCatalog.defaults().withWeights(config.traffic.mix));
        this.projection = new SkyProjection(config.graphics.shellRadius);
        this.shellRadiusInUse = config.graphics.shellRadius;
        this.aircraftBuilder.minAngularHalfSize = config.graphics.aircraftMinAngularSize;
        this.aircraftBuilder.lightFullRangeM = config.traffic.lightFullRangeM;

        TrailSettings settings = new TrailSettings();
        settings.persistenceMultiplier = config.trails.persistenceMultiplier;
        settings.spreadRateMPerSec = config.trails.spreadRateMPerSec;
        settings.maxHalfWidthM = config.trails.maxHalfWidthM;
        settings.opacity = config.trails.opacity;
        settings.windSpeedMs = config.trails.windSpeedMs;
        settings.windDirectionDeg = config.trails.windDirectionDeg;
        settings.shearVariationMs = config.trails.shearVariationMs;
        settings.spreadVariation = config.trails.spreadVariation;
        settings.vortexSinkM = config.trails.vortexSinkM;
        settings.fibres = config.trails.fibres;
        settings.maxPoints = config.graphics.trailDetail;
        if (!config.trails.crowInstability) {
            settings.crowOnsetSeconds = Double.MAX_VALUE / 4.0;
            settings.crowFullSeconds = Double.MAX_VALUE / 2.0;
        }
        this.trailSettings = settings;
        this.humidity = null;
        this.humiditySeed = Long.MIN_VALUE;
        this.lastBuildKey = null;
    }

    public OverflightConfig config() {
        return config;
    }

    public TrafficGenerator trafficGenerator() {
        return traffic;
    }

    public List<Flight> airborneManual(double timeS) {
        List<Flight> airborne = manual.airborne(timeS);
        airborne.addAll(server.airborne(timeS));
        return airborne;
    }

    /** What the server put in the sky for everyone; kept apart from this player's own flights. */
    public ManualTraffic serverTraffic() {
        return server;
    }

    public ManualTraffic manualTraffic() {
        return manual;
    }

    /** Flights in range right now, as extract() would collect them (for /overflight list). */
    public List<Flight> collectFlights(MinecraftClient mc, double timeS) {
        ClientWorld level = mc.world;
        List<Flight> flights = traffic.collect(
            seedFor(level),
            timeS,
            mc.field_3805.x,
            mc.field_3805.z,
            config.graphics.visibleRangeM,
            config.traffic.densityPerHour,
            config.traffic.maxAircraft,
            longestTrailSeconds());
        flights.addAll(manual.collect(timeS, longestTrailSeconds()));
        flights.addAll(server.visible(timeS, longestTrailSeconds()));
        return flights;
    }

    /** Relative humidity (over water, 0..1+) at a point, or 0 before the first frame built the field. */
    public double relativeHumidity(MinecraftClient mc, double x, double z, double altitudeM, double timeS) {
        if (humidity == null) {
            return 0.0;
        }
        return humidity.relativeHumidity(x, z, altitudeM, timeS, mc.world.getRainGradient(1.0f), convection);
    }

    public int lastFlightCount() {
        return lastFlightCount;
    }

    public int lastQuadCount() {
        return lastQuadCount;
    }

    /** How many of them were sprites, the spread-out part of the older trails. */
    public int lastSpriteCount() {
        return puffMesh.quadCount();
    }

    MeshBuffer trails() {
        return trailMesh.quadCount() > 0 ? trailMesh : null;
    }

    MeshBuffer aircraft() {
        return aircraftMesh.quadCount() > 0 ? aircraftMesh : null;
    }

    MeshBuffer puffs() {
        return puffMesh.quadCount() > 0 ? puffMesh : null;
    }

    static void onWorldTick(ClientWorld level) {
        if (instance != null) {
            instance.updateWorld(level);
        }
    }

    private void updateWorld(ClientWorld level) {
        if (!worldScope.changed(level)) {
            return;
        }
        manual.clear();
        sky.forget();
        clearMeshes();
        lastBuildKey = null;
        lastClearNanos = 0L;
        clearSky = 1.0f;
        lastFlightCount = 0;
        lastQuadCount = 0;
        convection = 0.5;
        convectionClock.reset();
        humidity = null;
        traffic = new TrafficGenerator(AircraftCatalog.defaults().withWeights(config.traffic.mix));
    }

    /** Works out what the sky looks like this frame and leaves it in the three meshes. */
    public void extract(MinecraftClient mc, float partialTick) {
        ClientWorld level = mc.world;
        updateWorld(level);
        Entity camera = mc.field_6279;
        if (!config.enabled || level == null || camera == null
                || level.dimension.hasNoSkylight) {
            lastClearNanos = 0L;
            clearMeshes();
            return;
        }
        long seed = seedFor(level);
        if (humidity == null || humiditySeed != seed) {
            humidity = new HumidityField(seed);
            humidity.supersaturatedFraction = config.atmosphere.supersaturatedFraction;
            humidity.patchSizeM = config.atmosphere.patchSizeM;
            humidity.driftSpeedMs = config.atmosphere.driftSpeedMs;
            humidity.evolutionSeconds = config.atmosphere.evolutionSeconds;
            humidity.weatherInfluence = config.atmosphere.weatherInfluence;
            humidity.biomeInfluence = config.atmosphere.biomeInfluence;
            humiditySeed = seed;
            sky.forget();
        }

        long gameTime = level.getLastUpdateTime();
        // Added as doubles: a float cannot hold single ticks once a world is ten days old, and
        // aircraft would go in jumps.
        double timeS = (gameTime + (double) partialTick) / TICKS_PER_SECOND;
        double eyeX = camera.prevTickX + (camera.x - camera.prevTickX) * partialTick;
        double eyeY = camera.prevTickY + (camera.y - camera.prevTickY) * partialTick;
        double eyeZ = camera.prevTickZ + (camera.z - camera.prevTickZ) * partialTick;
        double rain = level.getRainGradient(partialTick);
        updateConvection(level, eyeX, eyeY, eyeZ, gameTime);
        air.rain = rain;
        air.convection = convection;

        long dayTime = level.getTimeOfDay();
        double dayAngle = Math.floorMod(dayTime, DAY_LENGTH_TICKS) / (double) DAY_LENGTH_TICKS * 2.0 * Math.PI;
        Illumination.rotateSunPath(Math.cos(dayAngle), Math.sin(dayAngle), 0.0, sun);
        double sunX = sun[0];
        double sunY = sun[1];
        double sunZ = sun[2];
        double daylight = smoothstep(-0.12, 0.18, sunY);
        double lightsDaylight = config.traffic.navigationLights ? daylight : 1.0;
        double sunElevationDeg = Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, sunY))));
        double moon = MOON_BRIGHTNESS[level.getMoonPhase() & 7];
        double nightGlow = config.trails.nightVisibility * (0.45 + 0.55 * moon);

        updateShellRadius(mc);
        aimAt(mc, camera, partialTick);
        skyColours(level, camera, partialTick);

        // Under water or in lava the sky is gone behind fog: fade the trails out with it.
        float submerged = camera.isSubmergedIn(Material.WATER) || camera.isSubmergedIn(Material.LAVA)
            ? 0.0f
            : 1.0f;
        if (camera instanceof LivingEntity && ((LivingEntity) camera).hasStatusEffect(StatusEffect.BLINDNESS)) {
            submerged = 0.0f;
        }
        long now = System.nanoTime();
        float dt = lastClearNanos == 0L ? 0.0f : Math.min((now - lastClearNanos) * 1.0e-9f, 0.5f);
        lastClearNanos = now;
        clearSky += (submerged - clearSky) * (1.0f - (float) Math.exp(-dt / 0.15f));
        if (clearSky < 0.01f) {
            clearMeshes();
            return;
        }

        double[] key = {eyeX, eyeY, eyeZ, trailSettings.viewX, trailSettings.viewY, trailSettings.viewZ,
            trailSettings.pixelAngle, sunX, sunY, sunZ, clearSky, skyColours[0], skyColours[1], skyColours[2], rain,
            convection, config.graphics.detailedTrails ? 1.0 : 0.0};
        if (lastBuildKey != null && Arrays.equals(key, lastBuildKey)
            && timeS >= lastBuildTimeS
            && timeS - lastBuildTimeS < REUSE_WINDOW_S
            // The game clock may be stopped while the sky is being changed.
            && now - lastBuildNanos < REUSE_WINDOW_S * 1.0e9) {
            return;
        }
        // Forgets the key as well, so it comes first.
        clearMeshes();
        lastBuildKey = key;
        lastBuildTimeS = timeS;
        lastBuildNanos = now;

        boolean detailed = config.graphics.detailedTrails;
        meshBuilder.spine = detailed;

        if (!sky.advance(timeS, eyeX, eyeZ, now)) {
            double trailWindow = longestTrailSeconds();
            double range = config.graphics.visibleRangeM;
            List<Flight> inSight = traffic.collect(
                seed,
                timeS,
                eyeX,
                eyeZ,
                range,
                config.traffic.densityPerHour,
                config.traffic.maxAircraft,
                trailWindow);
            inSight.addAll(manual.collect(timeS, trailWindow));
            inSight.addAll(server.visible(timeS, trailWindow));
            sky.take(
                inSight,
                timeS,
                eyeX,
                eyeZ,
                now,
                air,
                trailSettings,
                config.trails.maxSkyCover * Math.PI * range * range);
        }
        List<Flight> flights = sky.flights();
        List<Trail> trails = sky.trails();

        for (int i = 0; i < flights.size(); i++) {
            Flight flight = flights.get(i);
            Trail trail = trails.get(i);
            // Rain is an overcast sky, and what flies above the cloud goes with the sun and moon.
            double seen = clearSky * Illumination.throughOvercast(rain, flight.altitudeM);
            if (seen < 0.01) {
                continue;
            }
            double effectiveElevation = Illumination.effectiveElevationDegrees(sunElevationDeg, flight.altitudeM);
            double sunlit = Illumination.sunlight(effectiveElevation);
            Illumination.tintFromSky(sunlit, skyColours[0], skyColours[1], skyColours[2], tint);
            double lightOnTrail = Math.max(sunlit, nightGlow) * seen;
            trailSettings.alphaCap = seen * (sunlit > 0.05 ? config.trails.dayAlphaCap : config.trails.nightAlphaCap);
            meshBuilder.build(
                trail,
                eyeX,
                eyeY,
                eyeZ,
                sunX * sunlit,
                sunY * sunlit,
                sunZ * sunlit,
                lightOnTrail,
                tint[0],
                tint[1],
                tint[2],
                projection,
                trailSettings,
                trailMesh);
            if (detailed) {
                puffBuilder.build(
                    trail,
                    eyeX,
                    eyeY,
                    eyeZ,
                    sunX * sunlit,
                    sunY * sunlit,
                    sunZ * sunlit,
                    lightOnTrail,
                    tint[0],
                    tint[1],
                    tint[2],
                    projection,
                    trailSettings,
                    puffMesh);
            }
            aircraftBuilder.build(
                flight,
                timeS,
                eyeX,
                eyeY,
                eyeZ,
                sunX,
                sunY,
                sunZ,
                lightsDaylight,
                seen,
                projection,
                aircraftMesh);
        }
        lastFlightCount = flights.size();
        lastQuadCount = trailMesh.quadCount() + aircraftMesh.quadCount() + puffMesh.quadCount();
    }

    private void clearMeshes() {
        trailMesh.clear();
        aircraftMesh.clear();
        puffMesh.clear();
        lastBuildKey = null;
    }

    private void aimAt(MinecraftClient mc, Entity camera, float partialTick) {
        Vec3d forward = camera instanceof LivingEntity
            ? ((LivingEntity) camera).method_6146(partialTick)
            : camera.getRotation();
        // Seen from the front, the camera looks back at the player.
        double way = mc.options.perspective == 2 ? -1.0 : 1.0;
        // The slider runs from 0 to 1, for 70 to 110 degrees.
        double fov = Math.toRadians(70.0 + 40.0 * mc.options.fov);
        double height = Math.max(mc.height, 1);
        double aspect = mc.width / height;
        // Half the diagonal of the view. Sprinting, flying and potions widen it, by
        // half again at the most.
        double halfDiagonal = Math.atan(Math.tan(fov * 0.5 * 1.5) * Math.sqrt(1.0 + aspect * aspect));
        trailSettings.viewX = way * forward.x;
        trailSettings.viewY = way * forward.y;
        trailSettings.viewZ = way * forward.z;
        trailSettings.viewCos = Math.cos(Math.min(halfDiagonal, Math.PI));
        trailSettings.pixelAngle = fov / height;
    }

    /** The shell sits well inside the clip planes; angular sizes do not depend on its radius. */
    private void updateShellRadius(MinecraftClient mc) {
        double radius = config.graphics.shellRadius;
        int chunks = mc.options.viewDistance;
        radius = Math.min(radius, Math.max(16.0, chunks * 16.0 * 0.5));
        if (radius != shellRadiusInUse) {
            projection = new SkyProjection(radius);
            shellRadiusInUse = radius;
        }
    }

    private void skyColours(ClientWorld level, Entity camera, float partialTick) {
        Dimension provider = level.dimension;
        float[] glow = provider.getBackgroundColor(level.getSkyAngle(partialTick), partialTick);
        skyColours[0] = glow == null ? 0 : argb(glow[3], glow[0], glow[1], glow[2]);
        Vec3d sky = level.method_3631(camera, partialTick);
        skyColours[1] = argb(1.0f, (float) sky.x, (float) sky.y, (float) sky.z);
        skyColours[2] = argb(
            1.0f,
            0.5f + 0.5f * (float) sky.x,
            0.5f + 0.5f * (float) sky.y,
            0.5f + 0.5f * (float) sky.z);
    }

    private static int argb(float a, float r, float g, float b) {
        return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255.0f)));
    }

    /**
     * How hard the ground below is pushing air upwards, read from the biomes around and eased towards, so that a
     * rainforest trails more often than a desert (see the newer backends' SurfaceConvection).
     */
    private void updateConvection(ClientWorld level, double x, double y, double z, long gameTime) {
        if (!convectionClock.sample(gameTime, 40L)) {
            return;
        }
        double total = 0.0;
        int samples = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int bx = (int) Math.floor(x + dx * 96);
                int bz = (int) Math.floor(z + dz * 96);
                Biome biome = level.getBiome(bx, bz);
                total += convectionOf(biome, bx, (int) y, bz);
                samples++;
            }
        }
        convection += (total / samples - convection) * 0.08;
    }

    private static double convectionOf(Biome biome, int x, int y, int z) {
        double temperature = biome.method_6418(x, y, z);
        if (biome.method_3830() || biome.isMutated()) {
            double warmth = Math.max(0.0, Math.min(1.0, (temperature - 0.4) / 0.7));
            return 0.62 + 0.28 * warmth;
        }
        double aridity = Math.max(0.0, Math.min(1.0, (temperature - 0.6) / 1.0));
        return 0.55 - 0.40 * aridity;
    }

    static double persistence(double overIce) {
        return smoothstep(0.98, 1.22, overIce);
    }

    private double longestTrailSeconds() {
        return Math.max(
            SMOKE_LIFETIME_S,
            Math.max(
                trailSettings.shortLifetimeSeconds,
                trailSettings.persistentLifetimeSeconds * trailSettings.persistenceMultiplier));
    }

    /** The air each piece of exhaust was emitted into, read from the humidity field. */
    private final class EmissionAir implements TrailSampler.Conditions {

        double rain;
        double convection;
        private double forAltitude = Double.NaN;
        private SchmidtAppleman.EngineProfile forEngine;
        private double criticalHumidity;
        private double iceRatio;

        @Override
        public void at(Flight flight, double x, double z, double timeS, double[] out) {
            double altitude = flight.altitudeM;
            if (altitude != forAltitude || flight.type.engine != forEngine) {
                double temperature = Isa.temperature(altitude);
                criticalHumidity = SchmidtAppleman
                    .criticalHumidity(temperature, Isa.pressure(altitude), flight.type.engine);
                iceRatio = SchmidtAppleman.persistenceRatio(temperature, 1.0);
                forAltitude = altitude;
                forEngine = flight.type.engine;
            }
            double relativeHumidity = humidity.relativeHumidity(x, z, altitude, timeS, rain, convection);
            out[0] = Double.isInfinite(criticalHumidity) ? 0.0
                : smoothstep(criticalHumidity - 0.03, criticalHumidity + 0.03, relativeHumidity);
            out[1] = persistence(relativeHumidity * iceRatio);
        }
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = (x - edge0) / (edge1 - edge0);
        t = t < 0.0 ? 0.0 : (t > 1.0 ? 1.0 : t);
        return t * t * (3.0 - 2.0 * t);
    }

    /** The seed the sky follows from: the dimension, which every client on a server derives alike. */
    public static long seedFor(ClientWorld level) {
        return ("dim" + level.dimension.dimensionType).hashCode() * 0x9E3779B97F4A7C15L;
    }
}
