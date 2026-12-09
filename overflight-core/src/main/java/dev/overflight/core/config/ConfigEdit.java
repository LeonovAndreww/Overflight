package dev.overflight.core.config;

/** Commit UI edits without letting preset application overwrite explicit fields. */
public final class ConfigEdit {
    public static final double MAX_TRAFFIC_DENSITY = 700.0;
    public static final double MAX_TRAIL_PERSISTENCE = 6.0;

    private final double initialDensity;
    private final double initialPersistence;
    private final double initialHumidFraction;
    private final int initialDetail;

    public ConfigEdit(OverflightConfig loaded) {
        this.initialDensity = loaded.traffic.densityPerHour;
        this.initialPersistence = loaded.trails.persistenceMultiplier;
        this.initialHumidFraction = loaded.atmosphere.supersaturatedFraction;
        this.initialDetail = loaded.graphics.trailDetail;
    }

    public void commit(OverflightConfig config) {
        double density = config.traffic.densityPerHour;
        double persistence = config.trails.persistenceMultiplier;
        double humid = config.atmosphere.supersaturatedFraction;
        int detail = config.graphics.trailDetail;
        boolean editedDensity = Double.compare(density, initialDensity) != 0;
        boolean editedPersistence = Double.compare(persistence, initialPersistence) != 0;
        boolean editedHumid = Double.compare(humid, initialHumidFraction) != 0;
        boolean editedDetail = detail != initialDetail;

        // Apply the selected defaults first, including unexposed preset fields.
        config.applyPreset();
        if ((editedPersistence && Double.compare(persistence, config.trails.persistenceMultiplier) != 0)
                || (editedHumid && Double.compare(humid, config.atmosphere.supersaturatedFraction) != 0)
                || (editedDetail && detail != config.graphics.trailDetail)) {
            config.preset = "custom";
        }
        if ("custom".equals(config.preset)) {
            // Converting a named look to Custom can lift Chemtrail's forced
            // density, even when the density field itself was not touched.
            config.applyPreset();
        }
        if (editedDensity && Double.compare(density, config.traffic.densityPerHour) != 0) {
            config.traffic.preset = "custom";
            if ("chemtrail".equalsIgnoreCase(config.preset)) {
                config.preset = "custom";
            }
        }
        if (editedDensity) config.traffic.densityPerHour = density;
        if (editedPersistence) config.trails.persistenceMultiplier = persistence;
        if (editedHumid) config.atmosphere.supersaturatedFraction = humid;
        if (editedDetail) config.graphics.trailDetail = detail;
        config.sanitise();
    }
}
