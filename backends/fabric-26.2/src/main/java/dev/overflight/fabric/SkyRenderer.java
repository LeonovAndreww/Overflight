package dev.overflight.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Draws the sky.
 *
 * The work is split the way 26.2 wants it: everything that reads the world
 * happens in the extraction phase, and the draw phase does nothing but hand
 * finished numbers to a vertex consumer. Because those two phases can run on
 * different threads, geometry is built into one buffer and published through
 * another.
 *
 * Nothing here decides what the sky looks like -- that all lives in the core,
 * which knows nothing about Minecraft.
 */
public final class SkyRenderer {
    static final Identifier TRAIL_TEXTURE =
            Identifier.fromNamespaceAndPath(OverflightClient.MOD_ID, "textures/trail.png");
    static final Identifier AIRCRAFT_TEXTURE =
            Identifier.fromNamespaceAndPath(OverflightClient.MOD_ID, "textures/aircraft.png");
    static final Identifier PUFF_TEXTURE =
            Identifier.fromNamespaceAndPath(OverflightClient.MOD_ID, "textures/puff.png");
    /**
     * Sky light and block light both at maximum: a contrail is lit by the sun,
     * not by the world around it. Taken from the game rather than written out.
     */
    private static final int FULL_BRIGHT = Compat.FULL_BRIGHT;
    private static final double TICKS_PER_SECOND = 20.0;
    private static final long DAY_LENGTH_TICKS = 24000L;

    private final TrailMeshBuilder meshBuilder = new TrailMeshBuilder();
    private final TrailPuffBuilder puffBuilder = new TrailPuffBuilder();
    private final AircraftMeshBuilder aircraftBuilder = new AircraftMeshBuilder();
    private final ManualTraffic manual = new ManualTraffic();
    private final ManualTraffic server = new ManualTraffic();
    /** Scratch for the colour of the light on a trail; extraction is one thread. */
    private final double[] tint = new double[3];
    private final double[] sun = new double[3];
    private final SurfaceConvection surface = new SurfaceConvection();
    private final EmissionAir air = new EmissionAir();
    /** Sunrise and sunset glow, sky and sky light, as ARGB; see Compat. */
    private final int[] skyColours = {0, 0xFF78A7FF, 0xFFFFFFFF};
    /** 1 with the sky in plain view, falling to 0 under water or in lava. */
    private float clearSky = 1.0f;
    private long lastClearNanos;
    /** Inputs of the last build, and when it was made; see {@link #extract}. */
    private double[] lastBuildKey;
    private double lastBuildTimeS;
    private long lastBuildNanos;
    /** An aircraft crosses about a pixel in this long, so the quads may stand that long. */
    private static final double REUSE_WINDOW_S = 0.04;
    /** Every trail, sampled ten times a second and drawn anew each frame. */
    private final SkySample sky = new SkySample();
    /** Smoke is not ice; how long it hangs is fixed rather than set by the air. */
    private static final double SMOKE_LIFETIME_S = 90.0;

    /** Two buffers so the draw phase can read one while the next frame fills the other. */
    private final MeshBuffer[] trailBuffers = {new MeshBuffer(), new MeshBuffer()};
    private final MeshBuffer[] aircraftBuffers = {new MeshBuffer(), new MeshBuffer()};
    private final MeshBuffer[] puffBuffers = {new MeshBuffer(), new MeshBuffer()};
    /** Trails with soot in them, apart from the white ones: a shader pack needs another program for them. */
    private final MeshBuffer[] smokeBuffers = {new MeshBuffer(), new MeshBuffer()};
    private final MeshBuffer[] smokePuffBuffers = {new MeshBuffer(), new MeshBuffer()};
    private int writeIndex;
    private volatile MeshBuffer readyTrails;
    private volatile MeshBuffer readyAircraft;
    private volatile MeshBuffer readyPuffs;
    private volatile MeshBuffer readySmoke;
    private volatile MeshBuffer readySmokePuffs;

    private OverflightConfig config;
    private TrafficGenerator traffic;
    private TrailSettings trailSettings;
    private SkyProjection projection;

    private HumidityField humidity;
    private long humiditySeed = Long.MIN_VALUE;
    private double shellRadiusInUse;

    /**
     * Paints every quad solid magenta at full opacity.
     *
     * There is one question the sky cannot answer by eye: whether geometry is
     * missing or merely too faint to make out against a bright sky. A contrail
     * is a low-contrast thing by nature, so "I cannot see it" and "it was never
     * drawn" look identical. This makes them look nothing alike.
     */
    private volatile boolean debugSolid;

    private volatile int lastFlightCount;
    private volatile int lastTrailCount;
    private volatile int lastQuadCount;

    public SkyRenderer(OverflightConfig config) {
        applyConfig(config);
    }

    /** Rebuilds everything derived from the config. Safe to call while running. */
    public void applyConfig(OverflightConfig config) {
        this.config = config;
        this.traffic = new TrafficGenerator(
                AircraftCatalog.defaults().withWeights(config.traffic.mix));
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
            // Pushing onset past any trail's lifetime switches the bulging off
            // without a second code path through the sampler.
            settings.crowOnsetSeconds = Double.MAX_VALUE / 4.0;
            settings.crowFullSeconds = Double.MAX_VALUE / 2.0;
        }
        this.trailSettings = settings;

        // Force a rebuild of the humidity field against the new numbers.
        this.humidity = null;
        this.humiditySeed = Long.MIN_VALUE;
    }

    public OverflightConfig config() {
        return config;
    }

    public ManualTraffic serverTraffic() {
        return server;
    }

    public void clearTraffic() {
        manual.clear();
        server.clear();
    }

    public List<Flight> airborneManual(double timeS) {
        List<Flight> airborne = manual.airborne(timeS);
        airborne.addAll(server.airborne(timeS));
        return airborne;
    }

    public ManualTraffic manualTraffic() {
        return manual;
    }

    public TrafficGenerator traffic() {
        return traffic;
    }

    public TrailSettings trailSettings() {
        return trailSettings;
    }

    public HumidityField humidity() {
        return humidity;
    }

    public double densityPerHour() {
        return config.traffic.densityPerHour;
    }

    public void densityPerHour(double value) {
        config.traffic.densityPerHour = value;
    }

    public int maxAircraft() {
        return config.traffic.maxAircraft;
    }

    /** The shell radius actually in use, which depends on whether a pack is drawing. */
    public double shellRadiusInUse() {
        return shellRadiusInUse;
    }

    public double visibleRadius() {
        return config.graphics.visibleRangeM;
    }

    public int lastFlightCount() {
        return lastFlightCount;
    }

    public int lastTrailCount() {
        return lastTrailCount;
    }

    public int lastQuadCount() {
        return lastQuadCount;
    }

    public static long seedForLevel(ClientLevel level) {
        return seedFor(level);
    }

    public void register() {
        SkyRenderHooks.register(this);
    }

    /**
     * Works out what the sky looks like this frame and leaves it in a buffer.
     *
     * Takes the world and the camera rather than the render context, because the
     * context is the one thing that differs between game versions. Everything
     * here is the same on all of them.
     */
    public void extract(ClientLevel level, Camera camera, float partialTick) {
        frame++;
        if (!config.enabled || level == null || camera == null
                || !level.dimensionType().hasSkyLight()) {
            // No sky in the Nether or the End: nothing to draw trails on.
            // Restart the fade clock: after a long pause the next frame's dt
            // would otherwise jump the fade almost to its target at once.
            lastClearNanos = 0L;
            forgetMeshes();
            lastBuildKey = null;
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

        // Game time is the same number on every client, so two players standing
        // together see the same aircraft without a packet passing between them.
        // Added as doubles: a float cannot hold single ticks once a world is ten
        // days old, and aircraft would go in jumps.
        double timeS = (level.getGameTime() + (double) partialTick) / TICKS_PER_SECOND;

        Vec3 eye = camera.position();
        double rain = level.getRainLevel(partialTick);
        surface.update(level, eye.x, eye.y, eye.z, level.getGameTime());
        double convection = surface.value();

        // Where the pack has actually put the sun. Left alone this is Minecraft's
        // own overhead track, but a shader pack usually leans it to one side, and
        // lighting a trail from a sun the player cannot see there would put the
        // bright half of the sky in the wrong place.
        Illumination.sunDirection(Compat.sunAngle(camera),
                ShaderPacks.sunPathRotationDegrees(), sun);
        double sunX = sun[0];
        double sunY = sun[1];
        double sunZ = sun[2];
        double daylight = smoothstep(-0.12, 0.18, sunY);
        double lightsDaylight = config.traffic.navigationLights ? daylight : 1.0;
        double sunElevationDeg = Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, sunY))));

        // A Minecraft night is nowhere near black, and a contrail under a moon is
        // visible in life too, so trails dim after dark rather than going out.
        float[] phases = DimensionType.MOON_BRIGHTNESS_PER_PHASE;
        int moonPhase = (int) ((Compat.dayTime(level) / DAY_LENGTH_TICKS)
                % phases.length);
        double moon = phases[moonPhase];
        double nightGlow = config.trails.nightVisibility * (0.45 + 0.55 * moon);
        double nightAlphaCap = config.trails.nightAlphaCap;
        boolean shaderPack = ShaderPacks.inUse();
        if (shaderPack) {
            nightGlow = Illumination.nightUnderPack(nightGlow);
            nightAlphaCap = Illumination.nightUnderPack(nightAlphaCap);
        }

        updateShellRadius();

        air.rain = rain;
        air.convection = convection;
        aimAt(camera);

        // The colours the game is painting the sky with right now, so the
        // trails take the same light as the sky around them.
        Compat.skyColours(camera, partialTick, skyColours);

        // Under water, in lava or in powder snow the sky is gone; the vanilla
        // sky goes behind fog there, and the trails, drawn without it, stayed
        // crisp. They fade with it instead, over half a second either way.
        float submerged = camera.getFluidInCamera() == FogType.NONE
                || camera.getFluidInCamera() == FogType.ATMOSPHERIC ? 1.0f : 0.0f;
        // Blindness and darkness swallow the sky in fog too.
        if (camera.entity() instanceof net.minecraft.world.entity.LivingEntity living
                && (living.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                || living.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS))) {
            submerged = 0.0f;
        }
        long now = System.nanoTime();
        float dt = lastClearNanos == 0L ? 0.0f : Math.min((now - lastClearNanos) * 1.0e-9f, 0.5f);
        lastClearNanos = now;
        // Time constant 0.15 s: about half a second to fade, whatever the frame rate.
        clearSky += (submerged - clearSky) * (1.0f - (float) Math.exp(-dt / 0.15f));
        if (clearSky < 0.01f) {
            forgetMeshes();
            lastBuildKey = null;
            return;
        }

        // A camera that has not moved sees the same sky a few milliseconds on,
        // within a pixel or two, so the last frame's quads stand in for this
        // one instead of rebuilding every trail.
        double[] key = {eye.x, eye.y, eye.z, trailSettings.viewX, trailSettings.viewY,
                trailSettings.viewZ, trailSettings.pixelAngle, sunX, sunY, sunZ, clearSky,
                skyColours[0], skyColours[1], skyColours[2], rain, convection,
                config.graphics.detailedTrails ? 1.0 : 0.0};
        if (lastBuildKey != null && java.util.Arrays.equals(key, lastBuildKey)
                && timeS >= lastBuildTimeS && timeS - lastBuildTimeS < REUSE_WINDOW_S
                // The game clock may be stopped while the sky is being changed.
                && now - lastBuildNanos < REUSE_WINDOW_S * 1.0e9) {
            return;
        }
        lastBuildKey = key;
        lastBuildTimeS = timeS;
        lastBuildNanos = now;

        MeshBuffer trailMesh = trailBuffers[writeIndex];
        MeshBuffer aircraftMesh = aircraftBuffers[writeIndex];
        MeshBuffer puffMesh = puffBuffers[writeIndex];
        MeshBuffer smokeMesh = smokeBuffers[writeIndex];
        MeshBuffer smokePuffMesh = smokePuffBuffers[writeIndex];
        writeIndex ^= 1;
        trailMesh.clear();
        aircraftMesh.clear();
        puffMesh.clear();
        smokeMesh.clear();
        smokePuffMesh.clear();
        boolean detailed = config.graphics.detailedTrails;
        meshBuilder.spine = detailed;

        if (!sky.advance(timeS, eye.x, eye.z, now)) {
            // Kept for as long as anything they left could still be in the sky, not
            // only while they are flying.
            double trailWindow = longestTrailSeconds();
            double range = config.graphics.visibleRangeM;
            List<Flight> inSight = traffic.collect(seed, timeS, eye.x, eye.z,
                    range, config.traffic.densityPerHour,
                    config.traffic.maxAircraft, trailWindow);
            inSight.addAll(manual.collect(timeS, trailWindow));
            inSight.addAll(server.visible(timeS, trailWindow));
            sky.take(inSight, timeS, eye.x, eye.z, now, air, trailSettings,
                    config.trails.maxSkyCover * Math.PI * range * range);
        }
        List<Flight> flights = sky.flights();
        List<Trail> trails = sky.trails();

        for (int i = 0; i < flights.size(); i++) {
            Flight flight = flights.get(i);
            double altitude = flight.altitudeM;
            Trail trail = trails.get(i);
            // Rain is an overcast sky, and what flies above the cloud goes with the sun and moon.
            double seen = clearSky * Illumination.throughOvercast(rain, altitude);
            if (seen < 0.01) {
                continue;
            }
            // Worked out per aircraft, because how much sun a trail is getting
            // depends on how high it is. After sunset the high ones are still lit
            // while the low ones have gone into the earth's shadow, which is
            // exactly what the evening sky does.
            double effectiveElevation =
                    Illumination.effectiveElevationDegrees(sunElevationDeg, altitude);
            double sunlit = Illumination.sunlight(effectiveElevation);
            Illumination.tintFromSky(effectiveElevation, skyColours[0], skyColours[1], skyColours[2], tint);
            if (shaderPack) {
                Illumination.liftShade(sunlit, tint);
            }
            double lightOnTrail = Math.max(sunlit, nightGlow) * seen;
            // A crisp trail carries far more opacity than a spread one, and at
            // night that reads as a lit strip against a dark sky rather than as
            // something the moon is catching. Capping the alpha leaves the
            // diffuse ones alone and takes the glare off the dense ones, which
            // scaling everything down could not do.
            trailSettings.alphaCap = seen * Illumination.alphaCap(sunlit,
                    nightAlphaCap, config.trails.dayAlphaCap);

            // Scaling the sun vector by how lit the trail is flattens the
            // forward-scattering peak as the sun goes, instead of leaving trails
            // brightest towards a sun no longer reaching them.
            boolean smoke = trail.sootFraction > 0.0;
            meshBuilder.build(trail, eye.x, eye.y, eye.z,
                    sunX * sunlit, sunY * sunlit, sunZ * sunlit, lightOnTrail,
                    tint[0], tint[1], tint[2],
                    projection, trailSettings, smoke ? smokeMesh : trailMesh);
            if (detailed) {
                puffBuilder.build(trail, eye.x, eye.y, eye.z,
                        sunX * sunlit, sunY * sunlit, sunZ * sunlit, lightOnTrail,
                        tint[0], tint[1], tint[2],
                        projection, trailSettings, smoke ? smokePuffMesh : puffMesh);
            }
            aircraftBuilder.build(flight, timeS, eye.x, eye.y, eye.z, sunX, sunY, sunZ,
                    lightsDaylight, seen, projection, aircraftMesh);
        }

        lastFlightCount = flights.size();
        lastTrailCount = sky.trailCount();
        lastQuadCount = trailMesh.quadCount() + aircraftMesh.quadCount() + puffMesh.quadCount()
                + smokeMesh.quadCount() + smokePuffMesh.quadCount();

        if (debugSolid) {
            paintSolid(trailMesh);
            paintSolid(aircraftMesh);
            paintSolid(puffMesh);
            paintSolid(smokeMesh);
            paintSolid(smokePuffMesh);
        }

        readyTrails = trailMesh.quadCount() > 0 ? trailMesh : null;
        readyAircraft = aircraftMesh.quadCount() > 0 ? aircraftMesh : null;
        readyPuffs = puffMesh.quadCount() > 0 ? puffMesh : null;
        readySmoke = smokeMesh.quadCount() > 0 ? smokeMesh : null;
        readySmokePuffs = smokePuffMesh.quadCount() > 0 ? smokePuffMesh : null;
    }

    private void forgetMeshes() {
        readyTrails = null;
        readyAircraft = null;
        readyPuffs = null;
        readySmoke = null;
        readySmokePuffs = null;
    }

    /**
     * Tells the builders where the camera is looking and how large a pixel is,
     * so that trails off screen are not built and nothing is drawn thinner
     * than a pixel.
     */
    private void aimAt(Camera camera) {
        Minecraft client = Minecraft.getInstance();
        org.joml.Vector3fc forward = camera.forwardVector();
        double fov = Math.toRadians(client.options.fov().get());
        if (client.player != null && client.player.isScoping()) {
            // The spyglass narrows the view tenfold.
            fov *= 0.1;
        }
        double height = Math.max(client.getWindow().getHeight(), 1);
        double aspect = client.getWindow().getWidth() / height;
        // Half the diagonal of the view. Sprinting, flying and potions widen it, by
        // half again at the most.
        double halfDiagonal = Math.atan(Math.tan(fov * 0.5 * 1.5) * Math.sqrt(1.0 + aspect * aspect));
        trailSettings.viewX = forward.x();
        trailSettings.viewY = forward.y();
        trailSettings.viewZ = forward.z();
        trailSettings.viewCos = Math.cos(Math.min(halfDiagonal, Math.PI));
        trailSettings.pixelAngle = fov / height;
    }

    /**
     * How long the air keeps a trail, 0 for no time at all to 1 for as long
     * as any trail lasts, from its saturation over ice.
     *
     * Graded rather than a switch at saturation: air only just over the line
     * keeps a trail a minute or two, and only air well over it keeps one the
     * full span. That is what gives a sky trails of every age at once, rather
     * than a few that last forever among many that are gone in seconds.
     */
    static double persistence(double overIce) {
        return smoothstep(0.98, 1.22, overIce);
    }

    /** The longest any trail can last, smoke included. */
    private double longestTrailSeconds() {
        return Math.max(SMOKE_LIFETIME_S, Math.max(trailSettings.shortLifetimeSeconds,
                trailSettings.persistentLifetimeSeconds * trailSettings.persistenceMultiplier));
    }

    /**
     * The air each piece of exhaust was emitted into, read from the humidity
     * field at the place and moment it left the engine.
     */
    private final class EmissionAir implements TrailSampler.Conditions {
        double rain;
        double convection;

        // Everything that depends only on the altitude and the engine, worked
        // out once for the flight being sampled instead of for every point.
        private double forAltitude = Double.NaN;
        private SchmidtAppleman.EngineProfile forEngine;
        private double criticalHumidity;
        private double iceRatio;

        @Override
        public void at(Flight flight, double x, double z, double timeS, double[] out) {
            double altitude = flight.altitudeM;
            if (altitude != forAltitude || flight.type.engine != forEngine) {
                double temperature = Isa.temperature(altitude);
                criticalHumidity = SchmidtAppleman.criticalHumidity(
                        temperature, Isa.pressure(altitude), flight.type.engine);
                iceRatio = SchmidtAppleman.persistenceRatio(temperature, 1.0);
                forAltitude = altitude;
                forEngine = flight.type.engine;
            }
            double relativeHumidity = humidity.relativeHumidity(
                    x, z, altitude, timeS, rain, convection);
            // A few percent either side of each threshold, so a trail fades in
            // and out where the air changes rather than being cut off square.
            out[0] = Double.isInfinite(criticalHumidity) ? 0.0
                    : smoothstep(criticalHumidity - 0.03, criticalHumidity + 0.03,
                            relativeHumidity);
            out[1] = persistence(relativeHumidity * iceRatio);
        }
    }

    /**
     * Puts the sky shell where the rest of the pipeline will treat it correctly.
     *
     * The radius is arbitrary as far as the sky itself goes -- angular sizes come
     * out right whatever it is -- but it is the depth everything downstream sees,
     * and the two renderers want opposite things.
     *
     * A shader pack replaces Minecraft's fog with its own atmosphere, so the
     * shell can sit behind the terrain. Vanilla blends anything past its fog end
     * into the fog colour outright, so the same shell comes out flat grey. Under
     * vanilla the shell therefore comes in to where the fog has barely started.
     */
    private void updateShellRadius() {
        double radius = config.graphics.shellRadius;
        Minecraft client = Minecraft.getInstance();
        int chunks = client == null ? 8 : client.options.getEffectiveRenderDistance();
        // The far plane is four times the render distance away in the plain game and,
        // under a shader pack, less than two in some versions of Iris. Nothing beyond
        // it is drawn, so with a short render distance the shell has to come in.
        double reach = 3.0;
        if (ShaderPacks.inUse()) {
            // Just past the corners of the terrain.
            reach = 1.5;
        } else if (config.graphics.keepInsideVanillaFog) {
            // Well inside the fog rather than merely within it. Anyone running a
            // level-of-detail mod keeps the vanilla render distance low, so the
            // fog ends within a hundred blocks and a shell at half of that still
            // collects half the fog colour. Angular sizes do not care how close
            // the shell is, so there is nothing to lose by coming right in.
            reach = 0.18;
        }
        radius = Math.min(radius, Math.max(16.0, chunks * 16.0 * reach));
        if (radius != shellRadiusInUse) {
            projection = new SkyProjection(radius);
            shellRadiusInUse = radius;
        }
    }

    public boolean debugSolid() {
        return debugSolid;
    }

    public void debugSolid(boolean value) {
        debugSolid = value;
    }

    private static void paintSolid(MeshBuffer mesh) {
        float[] colours = mesh.colours();
        for (int v = 0; v < mesh.vertexCount(); v++) {
            int c = v * 4;
            colours[c] = 1.0f;
            colours[c + 1] = 0.0f;
            colours[c + 2] = 1.0f;
            colours[c + 3] = 1.0f;
        }
    }

    /** The trail geometry the draw phase should put on screen, or null. */
    public MeshBuffer readyTrails() {
        return readyTrails;
    }

    /** The aircraft geometry the draw phase should put on screen, or null. */
    public MeshBuffer readyAircraft() {
        return readyAircraft;
    }

    /** The sprites of ageing trails the draw phase should put on screen, or null. */
    public MeshBuffer readyPuffs() {
        return readyPuffs;
    }

    /** What an aircraft on fire leaves; drawn with the trails' texture. */
    public MeshBuffer readySmoke() {
        return readySmoke;
    }

    /** The puffs of that smoke; drawn with the puffs' texture. */
    public MeshBuffer readySmokePuffs() {
        return readySmokePuffs;
    }

    /**
     * Which vanilla pipeline draws our geometry.
     *
     * Vanilla render types either way, so shader packs route these through their
     * own programs rather than needing anything written for them.
     *
     * Which one depends on who is drawing. Vanilla's entity shader applies
     * directional lighting unless the pipeline asks it not to, and the EMISSIVE
     * define only skips the lightmap, not that. With no usable normal arriving
     * the term collapsed to its ambient floor of exactly 0.4, which is what
     * turned a white trail into the grey of 105 measured against the sky. The
     * eyes pipeline is the one that carries NO_CARDINAL_LIGHTING while still
     * blending as ordinary translucency, so vanilla gets that and the colour
     * reaches the screen intact.
     */
    public static RenderType renderTypeFor(Identifier texture) {
        String choice = renderTypeChoice;
        if (choice != null) {
            return named(choice, texture);
        }
        // Our own pipeline: see SkyPipeline for why no vanilla entity type can
        // draw a contrail. Under a shader pack it runs the pack's program for
        // glowing eyes. The vanilla emissive type runs it too, but loses the faint
        // parts, under BSL most of a trail.
        return ShaderPacks.inUse() && !SkyPipeline.drawsUnderPack()
                ? RenderTypes.entityTranslucentEmissive(texture)
                : SkyPipeline.of(texture, skyDepth);
    }

    /**
     * What a mesh darker than the sky in places has to be drawn with first, or null
     * if there is no need to; see {@link SkyShade}.
     */
    static RenderType shadeTypeFor(Identifier texture) {
        return renderTypeChoice == null && SkyShade.needed() && SkyPipeline.drawsUnderPack()
                ? SkyPipeline.shade(texture, skyDepth) : null;
    }

    /** The candidates {@code /overflight rendertype} can pick between. */
    public static final String[] RENDER_TYPES = {
            "auto", "sky", "eyes", "emissive", "translucent", "breeze_eyes",
            "breeze_wind", "energy_swirl",
    };

    /**
     * Whether the chosen pipeline blends by adding rather than by interpolating.
     *
     * An additive pipeline ignores alpha when it blends, so faintness has to
     * come from the colour instead: a trail is drawn as its colour scaled by how
     * much of it there is, at an alpha of one. That also clears the 0.1 alpha
     * cutout that breaks the interpolating types into dashes, since every
     * fragment now arrives fully opaque.
     */
    public static boolean additive() {
        return "energy_swirl".equals(renderTypeChoice);
    }

    private static RenderType named(String choice, Identifier texture) {
        if (choice.equals("sky")) {
            return SkyPipeline.of(texture, skyDepth);
        }
        if (choice.equals("emissive")) {
            return RenderTypes.entityTranslucentEmissive(texture);
        }
        if (choice.equals("translucent")) {
            return RenderTypes.entityTranslucent(texture);
        }
        if (choice.equals("breeze_eyes")) {
            return RenderTypes.breezeEyes(texture);
        }
        if (choice.equals("breeze_wind")) {
            return RenderTypes.breezeWind(texture, 0.0f, 0.0f);
        }
        if (choice.equals("energy_swirl")) {
            return RenderTypes.energySwirl(texture, 0.0f, 0.0f);
        }
        return RenderTypes.eyes(texture);
    }

    /**
     * Which vanilla pipeline to force, or null to choose by whether a pack is
     * drawing.
     *
     * Here because the choice turned out not to be decidable from the code. The
     * pipeline vanilla was given, eyes, is the only one carrying both
     * NO_CARDINAL_LIGHTING and ordinary translucent blending, which is what the
     * colour needed -- but geometry submitted through it never reaches the
     * screen without a shader pack, while the same geometry through the emissive
     * type does. Nothing in the pipeline description says why, so the remaining
     * way to settle it is to try them.
     */
    private static volatile String renderTypeChoice;

    /** How our own pipeline treats the depth buffer; see SkyPipeline. */
    private static volatile SkyPipeline.Depth skyDepth = SkyPipeline.Depth.TEST;

    public static String skyDepth() {
        return skyDepth.name().toLowerCase();
    }

    public static boolean skyDepth(String value) {
        for (SkyPipeline.Depth depth : SkyPipeline.Depth.values()) {
            if (depth.name().equalsIgnoreCase(value)) {
                skyDepth = depth;
                return true;
            }
        }
        return false;
    }

    public static String renderTypeChoice() {
        return renderTypeChoice == null ? "auto" : renderTypeChoice;
    }

    public static void renderTypeChoice(String value) {
        renderTypeChoice = (value == null || value.equals("auto")) ? null : value;
    }

    /**
     * Vertices for the sky-phase pipeline: position, texture coordinate and
     * colour, already relative to the camera, which is how the sky is drawn.
     */
    static void emitSky(MeshBuffer mesh, VertexConsumer consumer) {
        float[] positions = mesh.positions();
        float[] uvs = mesh.uvs();
        float[] colours = mesh.colours();
        for (int v = 0; v < mesh.vertexCount(); v++) {
            int p = v * 3;
            int t = v * 2;
            int c = v * 4;
            consumer.addVertex(positions[p], positions[p + 1], positions[p + 2])
                    .setUv(uvs[t], uvs[t + 1])
                    .setColor(colours[c], colours[c + 1], colours[c + 2], colours[c + 3]);
        }
    }

    /**
     * Whether the sky goes out with the game's own sky, after the sun and
     * moon, rather than with the world's translucent geometry. Drawn there,
     * everything drawn after the sky covers it as it covers the sun: the
     * terrain, far terrain from level-of-detail mods, the clouds, and a shader
     * pack's clouds and atmosphere too.
     */
    public boolean drawsInSky() {
        return ShaderPacks.drawInSky(config.graphics.drawInSky) && skyFrame >= frame - 1;
    }

    /** How a mesh stands against the sky behind it, which decides how it is drawn under a shader pack. */
    public enum Contrast {
        /** Only makes it brighter: ice. */
        LIGHTER,
        /** Covers it, being brighter or darker as the light has it: an aircraft. */
        SOLID,
        /** Only makes it darker: soot. */
        DARKER,
    }

    /** Puts one mesh on the screen; see {@link #drawSky}. */
    public interface Drawer {
        void draw(MeshBuffer mesh, Identifier texture, Contrast contrast);
    }

    /**
     * Called from the game's sky rendering, after the sun and moon. Notes that
     * the hook is live, so the ordinary path stands down; until it has run,
     * trails go out the ordinary way, so a version where the hook failed to
     * apply still shows them.
     *
     * Checked frame by frame rather than once: a shader pack that hides the
     * vanilla sun can stop the game calling this at all, and loading one
     * mid-game would otherwise leave the trails drawn nowhere.
     */
    public void drawSky(Drawer drawer) {
        skyPhaseSeen = true;
        if (!ShaderPacks.drawInSky(config.graphics.drawInSky)) {
            return;
        }
        MeshBuffer aircraft = readyAircraft;
        MeshBuffer puffs = readyPuffs;
        MeshBuffer trails = readyTrails;
        MeshBuffer smoke = readySmoke;
        MeshBuffer smokePuffs = readySmokePuffs;
        if (aircraft != null) {
            drawer.draw(aircraft, AIRCRAFT_TEXTURE, Contrast.SOLID);
        }
        if (smoke != null) {
            drawer.draw(smoke, TRAIL_TEXTURE, Contrast.DARKER);
        }
        if (smokePuffs != null) {
            drawer.draw(smokePuffs, PUFF_TEXTURE, Contrast.DARKER);
        }
        if (trails != null) {
            drawer.draw(trails, TRAIL_TEXTURE, Contrast.LIGHTER);
        }
        if (puffs != null) {
            drawer.draw(puffs, PUFF_TEXTURE, Contrast.LIGHTER);
        }
        skyFrame = frame;
    }

    private volatile boolean skyPhaseSeen;
    /** Frames extracted so far, and the last of them the sky drew trails in. */
    private volatile int frame;
    private volatile int skyFrame = Integer.MIN_VALUE / 2;

    /** Whether the game has called the sky hook at all, which says the mixin applied. */
    public boolean skyHookSeen() {
        return skyPhaseSeen;
    }

    static void emit(MeshBuffer mesh, PoseStack.Pose pose, VertexConsumer consumer) {
        emit(mesh, pose, consumer, additive());
    }

    static void emit(MeshBuffer mesh, PoseStack.Pose pose, VertexConsumer consumer,
                     boolean premultiply) {
        float[] positions = mesh.positions();
        float[] uvs = mesh.uvs();
        float[] colours = mesh.colours();

        for (int v = 0; v < mesh.vertexCount(); v++) {
            int p = v * 3;
            int t = v * 2;
            int c = v * 4;
            float alpha = colours[c + 3];
            // Additive blending never reads alpha, so the trail would arrive at
            // full strength whatever its opacity said. Folding the opacity into
            // the colour gives back the faintness, and leaving alpha at one
            // keeps every fragment clear of the 0.1 cutout.
            float scale = premultiply ? alpha : 1.0f;
            VertexConsumer vertex = consumer
                    .addVertex(pose, positions[p], positions[p + 1], positions[p + 2])
                    .setColor(colours[c] * scale, colours[c + 1] * scale,
                            colours[c + 2] * scale, premultiply ? 1.0f : alpha)
                    .setUv(uvs[t], uvs[t + 1])
                    // Both required: the ENTITY vertex format has an element for
                    // each, and leaving either out fails the buffer with
                    // "Missing elements in vertex" rather than simply ignoring it.
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(FULL_BRIGHT);
            // Deliberately not through the pose. That matrix carries the camera's
            // rotation, so an "up" normal came out pointing wherever the player
            // happened to be looking, and vanilla's directional lighting graded
            // the trail down to about 0.42 of white -- measured against the sky
            // as a grey of 106 laid on at 43%. Shader packs light emissive
            // geometry themselves and never showed it.
            vertex.setNormal(0.0f, 1.0f, 0.0f);
        }
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = (x - edge0) / (edge1 - edge0);
        t = t < 0.0 ? 0.0 : (t > 1.0 ? 1.0 : t);
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * The seed the whole sky follows from.
     *
     * Taken from the dimension rather than the world seed, which a client is
     * never told. Every client on a server derives the same number from the same
     * dimension, so the ambient sky already agrees everywhere without the server
     * needing this mod at all.
     */
    private static long seedFor(ClientLevel level) {
        return level.dimension().identifier().toString().hashCode() * 0x9E3779B97F4A7C15L;
    }
}
