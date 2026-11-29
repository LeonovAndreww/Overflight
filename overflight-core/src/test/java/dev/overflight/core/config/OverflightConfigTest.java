package dev.overflight.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.TreeMap;

class OverflightConfigTest {

    @Test
    void chemtrailKeepsItsOwnTrafficDensity() {
        OverflightConfig c = new OverflightConfig();
        c.preset = "chemtrail";
        c.applyPreset();
        assertEquals(220.0, c.traffic.densityPerHour, 0.0);
        assertEquals(64, c.traffic.maxAircraft);
    }

    @Test
    void trafficPresetAppliesUnderRealisticLook() {
        OverflightConfig c = new OverflightConfig();
        c.traffic.preset = "quiet";
        c.applyPreset();
        assertEquals(40.0, c.traffic.densityPerHour, 0.0);
    }

    @Test
    void legacyLookNameSelectsTraffic() {
        OverflightConfig c = new OverflightConfig();
        c.preset = "busy";
        c.applyPreset();
        assertEquals("busy", c.traffic.preset);
        assertEquals(700.0, c.traffic.densityPerHour, 0.0);
    }

    @Test
    void customLeavesEverythingAlone() {
        OverflightConfig c = new OverflightConfig();
        c.preset = "custom";
        c.traffic.preset = "custom";
        c.traffic.densityPerHour = 77.0;
        c.applyPreset();
        assertEquals(77.0, c.traffic.densityPerHour, 0.0);
    }

    @Test
    void leavingChemtrailRestoresLookFields() {
        for (String look : new String[] {"realistic", "fancy"}) {
            OverflightConfig c = new OverflightConfig();
            c.preset = "chemtrail";
            c.applyPreset();
            c.preset = look;
            c.applyPreset();
            assertEquals(0.85, c.trails.opacity, 0.0, look);
            assertEquals(0.9, c.trails.spreadRateMPerSec, 0.0, look);
            assertEquals(192, c.graphics.trailDetail, look);
        }
    }

    @Test
    void sanitiseClampsRatios() {
        OverflightConfig c = new OverflightConfig();
        c.trails.nightVisibility = 7;
        c.trails.dayAlphaCap = -1;
        c.trails.windSpeedMs = 1e9;
        c.sanitise();
        assertEquals(1.0, c.trails.nightVisibility, 0.0);
        assertEquals(0.0, c.trails.dayAlphaCap, 0.0);
        assertEquals(200.0, c.trails.windSpeedMs, 0.0);
    }

    @Test
    void sanitiseReplacesNaN() {
        OverflightConfig c = new OverflightConfig();
        c.trails.opacity = Double.NaN;
        c.graphics.trailDetail = 0;
        c.sanitise();
        assertEquals(0.0, c.trails.opacity, 0.0);
        assertEquals(8, c.graphics.trailDetail);
    }

    @Test
    void sanitiseRestoresNonFiniteWindDirection() {
        OverflightConfig c = new OverflightConfig();
        c.trails.windDirectionDeg = Double.NaN;
        c.sanitise();
        assertEquals(270.0, c.trails.windDirectionDeg, 0.0);
        c.trails.windDirectionDeg = Double.POSITIVE_INFINITY;
        c.sanitise();
        assertEquals(270.0, c.trails.windDirectionDeg, 0.0);
    }

    @Test
    void leavingColdwarDropsItsMixButKeepsHandEdits() {
        OverflightConfig c = new OverflightConfig();
        c.traffic.preset = "coldwar";
        c.applyPreset();
        assertEquals(18.0, c.traffic.mix.get("military_transport"), 0.0);
        c.traffic.mix.put("bizjet", 5.0); // hand-edited
        c.traffic.preset = "modern";
        c.applyPreset();
        assertEquals(java.util.Collections.singletonMap("bizjet", 5.0), c.traffic.mix);
    }

    @Test
    void hugeMixWeightsAreCapped() {
        OverflightConfig c = new OverflightConfig();
        c.traffic.mix.put("bizjet", 1.0e308);
        c.traffic.mix.put("regional_jet", 1.0e308);
        c.sanitise();
        assertEquals(1.0e6, c.traffic.mix.get("bizjet"), 0.0);
        assertEquals(1.0e6, c.traffic.mix.get("regional_jet"), 0.0);
    }

    @Test
    void nullSectionsAndBadMixWeightsAreRepaired() {
        OverflightConfig c = new OverflightConfig();
        c.traffic = null;
        c.graphics = null;
        c.applyPreset().sanitise();
        assertEquals(250.0, c.traffic.densityPerHour, 0.0);
        assertEquals(192, c.graphics.trailDetail);

        c.traffic.mix.put("bizjet", Double.NaN);
        c.traffic.mix.put("regional_jet", 2.0);
        c.traffic.mix.put("military_fighter", null);
        c.sanitise();
        assertEquals(1, c.traffic.mix.size());
        assertEquals(2.0, c.traffic.mix.get("regional_jet"), 0.0);
        c.traffic.mix = null;
        c.sanitise();
        assertEquals(0, c.traffic.mix.size());
    }

    /** The settings screen saves a config that was already preset-applied, and the next start applies the preset again. */
    @Test
    void humidityDriftAndWeatherAreClamped() {
        OverflightConfig c = new OverflightConfig();
        c.atmosphere.driftSpeedMs = Double.NaN;
        c.atmosphere.weatherInfluence = 1.0e9;
        c.sanitise();
        org.junit.jupiter.api.Assertions.assertEquals(0.0, c.atmosphere.driftSpeedMs);
        org.junit.jupiter.api.Assertions.assertEquals(2.0, c.atmosphere.weatherInfluence);
        c.atmosphere.driftSpeedMs = Double.POSITIVE_INFINITY;
        c.sanitise();
        org.junit.jupiter.api.Assertions.assertEquals(500.0, c.atmosphere.driftSpeedMs);
    }

    @Test
    void applyingTwiceChangesNothing() throws Exception {
        for (String look : new String[] {"realistic", "fancy", "chemtrail", "custom"}) {
            for (String traffic : new String[] {"modern", "busy", "quiet", "coldwar", "abandoned", "custom"}) {
                OverflightConfig c = new OverflightConfig();
                c.preset = look;
                c.traffic.preset = traffic;
                c.applyPreset().sanitise();
                Map<String, String> once = dump(c, "", new TreeMap<>());
                c.applyPreset().sanitise();
                assertEquals(once, dump(c, "", new TreeMap<>()), look + "/" + traffic);
            }
        }
    }

    private static Map<String, String> dump(Object o, String prefix, Map<String, String> out)
            throws Exception {
        for (Field f : o.getClass().getFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            Object v = f.get(o);
            String key = prefix + f.getName();
            if (v != null && v.getClass().getName().startsWith("dev.overflight")
                    && !v.getClass().isEnum()) {
                dump(v, key + ".", out);
            } else {
                out.put(key, String.valueOf(v));
            }
        }
        return out;
    }

    /** Every double option, whatever hand-edited JSON puts there, must come out of sanitise finite. */
    @Test
    void sanitiseMakesEveryDoubleFinite() throws Exception {
        double[] bad = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (Object section : new Object[] {new OverflightConfig().traffic, new OverflightConfig().atmosphere,
            new OverflightConfig().trails, new OverflightConfig().graphics}) {
            for (Field f : section.getClass().getFields()) {
                if (f.getType() != double.class || Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                for (double value : bad) {
                    OverflightConfig c = new OverflightConfig();
                    Object target = section instanceof OverflightConfig.Traffic ? c.traffic
                        : section instanceof OverflightConfig.Atmosphere ? c.atmosphere
                        : section instanceof OverflightConfig.Trails ? c.trails : c.graphics;
                    f.setDouble(target, value);
                    c.sanitise();
                    double after = f.getDouble(target);
                    org.junit.jupiter.api.Assertions.assertTrue(!Double.isNaN(after) && !Double.isInfinite(after),
                        f.getName() + " stayed non-finite after sanitise for " + value);
                }
            }
        }
    }
}
