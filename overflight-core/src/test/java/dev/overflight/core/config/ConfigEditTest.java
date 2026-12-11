package dev.overflight.core.config;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfigEditTest {
    @Test
    void presetOwnedEditsSurviveReload() {
        OverflightConfig config = new OverflightConfig().applyPreset().sanitise();
        ConfigEdit edit = new ConfigEdit(config);
        config.traffic.densityPerHour = 91;
        config.trails.persistenceMultiplier = 2;
        edit.commit(config);
        config.applyPreset().sanitise();
        assertEquals("custom", config.preset);
        assertEquals("custom", config.traffic.preset);
        assertEquals(91, config.traffic.densityPerHour);
        assertEquals(2, config.trails.persistenceMultiplier);
    }

    @Test
    void choosingNamedPresetsWithoutEditingTheirFieldsUsesTheirDefaults() {
        OverflightConfig config = new OverflightConfig().applyPreset().sanitise();
        ConfigEdit edit = new ConfigEdit(config);
        config.preset = "fancy";
        config.traffic.preset = "busy";
        edit.commit(config);
        assertEquals("fancy", config.preset);
        assertEquals("busy", config.traffic.preset);
        assertEquals(700, config.traffic.densityPerHour);
        assertEquals(1, config.trails.persistenceMultiplier);
    }

    @Test
    void leavingChemtrailByEditingItsLookPreservesNamedTrafficOnReload() {
        OverflightConfig config = new OverflightConfig();
        config.preset = "chemtrail";
        config.applyPreset().sanitise();
        ConfigEdit edit = new ConfigEdit(config);
        config.trails.persistenceMultiplier = 2.0;
        edit.commit(config);
        double density = config.traffic.densityPerHour;
        config.applyPreset().sanitise();
        assertEquals("custom", config.preset);
        assertEquals(density, config.traffic.densityPerHour);
        assertEquals(2.0, config.trails.persistenceMultiplier);
    }
}
