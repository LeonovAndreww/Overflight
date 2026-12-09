package dev.overflight.forge;

import dev.overflight.core.config.ConfigEdit;

import dev.overflight.core.config.OverflightConfig;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.text.ITextComponent;

/**
 * The settings screen, for people who would rather not edit a file.
 *
 * Only built when Cloth Config is installed -- nothing else in the mod touches
 * these classes, so their absence is simply the screen not being offered. The
 * config file remains the whole truth either way.
 *
 * Only the settings worth reaching for are here. The rest exist in the file and
 * are documented there; putting forty numbers on a screen helps nobody.
 */
public final class OverflightConfigScreen {

    private OverflightConfigScreen() {}

    public static Screen create(Screen parent) {
        OverflightConfig config = ConfigIo.load();
        ConfigEdit edits = new ConfigEdit(config);

        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(new net.minecraft.util.text.StringTextComponent("Overflight"));
        ConfigEntryBuilder entry = builder.entryBuilder();

        sky(builder, entry, config);
        trails(builder, entry, config);
        performance(builder, entry, config);

        builder.setSavingRunnable(() -> {
            edits.commit(config);
            ConfigIo.save(config);
            SkyRenderer renderer = OverflightClient.renderer();
            if (renderer != null) {
                renderer.applyConfig(config);
            }
        });
        return builder.build();
    }

    private static void sky(ConfigBuilder builder, ConfigEntryBuilder entry,
                            OverflightConfig config) {
        ConfigCategory category = builder.getOrCreateCategory(new net.minecraft.util.text.StringTextComponent("Sky"));

        category.addEntry(entry.startBooleanToggle(
                        new net.minecraft.util.text.StringTextComponent("Enabled"), config.enabled)
                .setDefaultValue(true)
                .setTooltip(new net.minecraft.util.text.StringTextComponent("Turns the whole sky off."))
                .setSaveConsumer(value -> config.enabled = value)
                .build());

        category.addEntry(entry.startStringDropdownMenu(
                        new net.minecraft.util.text.StringTextComponent("Preset"), config.preset)
                .setSelections(java.util.Arrays.asList(
                        "realistic", "fancy", "chemtrail", "custom"))
                .setDefaultValue("realistic")
                .setTooltip(
                        new net.minecraft.util.text.StringTextComponent("A Minecraft day is twenty minutes, so this"),
                        new net.minecraft.util.text.StringTextComponent("sky runs 72x faster than the real one. That is"),
                        new net.minecraft.util.text.StringTextComponent("the difference between the first two:"),
                        new net.minecraft.util.text.StringTextComponent(""),
                        new net.minecraft.util.text.StringTextComponent("realistic - the sky as measured. Trails last"),
                        new net.minecraft.util.text.StringTextComponent("  40 minutes and build up slowly; one flight in"),
                        new net.minecraft.util.text.StringTextComponent("  five leaves one. Aircraft are drawn true to"),
                        new net.minecraft.util.text.StringTextComponent("  size, so past 60 km you see the trail and not"),
                        new net.minecraft.util.text.StringTextComponent("  the aircraft."),
                        new net.minecraft.util.text.StringTextComponent("fancy - the same physics at a pace you can"),
                        new net.minecraft.util.text.StringTextComponent("  watch. A trail forms, spreads, frays and goes"),
                        new net.minecraft.util.text.StringTextComponent("  over about 40 minutes. More flights leave one, the"),
                        new net.minecraft.util.text.StringTextComponent("  sky holds trails of several ages at once, and"),
                        new net.minecraft.util.text.StringTextComponent("  aircraft are drawn larger than life so there"),
                        new net.minecraft.util.text.StringTextComponent("  is something to follow."),
                        new net.minecraft.util.text.StringTextComponent("chemtrail - the look rather than the physics"),
                        new net.minecraft.util.text.StringTextComponent("custom - keep everything below as set"),
                        new net.minecraft.util.text.StringTextComponent(""),
                        new net.minecraft.util.text.StringTextComponent("Editing a preset-owned value switches that group to Custom."))
                .setSaveConsumer(value -> config.preset = value)
                .build());

        category.addEntry(entry.startStringDropdownMenu(
                        new net.minecraft.util.text.StringTextComponent("Traffic"), config.traffic.preset)
                .setSelections(java.util.Arrays.asList(
                        "modern", "busy", "quiet", "coldwar", "abandoned", "custom"))
                .setDefaultValue("modern")
                .setTooltip(
                        new net.minecraft.util.text.StringTextComponent("Who is flying, independent of how the sky looks."),
                        new net.minecraft.util.text.StringTextComponent(""),
                        new net.minecraft.util.text.StringTextComponent("modern - today's mix, world average density"),
                        new net.minecraft.util.text.StringTextComponent("busy - European traffic density"),
                        new net.minecraft.util.text.StringTextComponent("quiet - remote ocean levels"),
                        new net.minecraft.util.text.StringTextComponent("coldwar - military-heavy, low-bypass engines"),
                        new net.minecraft.util.text.StringTextComponent("abandoned - nothing flying at all"),
                        new net.minecraft.util.text.StringTextComponent("custom - keep the density and mix as set"))
                .setSaveConsumer(value -> config.traffic.preset = value)
                .build());

        category.addEntry(entry.startDoubleField(
                        new net.minecraft.util.text.StringTextComponent("Traffic density"), config.traffic.densityPerHour)
                .setDefaultValue(250.0)
                .setMin(0.0).setMax(ConfigEdit.MAX_TRAFFIC_DENSITY)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "Flights entering a 1000 x 1000 km area each hour."),
                        new net.minecraft.util.text.StringTextComponent("The Busy preset uses 700. Manual edits switch to Custom."))
                .setSaveConsumer(value -> config.traffic.densityPerHour = value)
                .build());

        category.addEntry(entry.startDoubleField(
                        new net.minecraft.util.text.StringTextComponent("Sky holding trails up"),
                        config.atmosphere.supersaturatedFraction)
                .setDefaultValue(0.22)
                .setMin(0.0).setMax(1.0)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "How much of the sky is damp enough for a trail to survive"),
                        new net.minecraft.util.text.StringTextComponent("in it. The rest gives the short stub and"),
                        new net.minecraft.util.text.StringTextComponent("nothing more."))
                .setSaveConsumer(value -> config.atmosphere.supersaturatedFraction = value)
                .build());

        category.addEntry(entry.startBooleanToggle(
                        new net.minecraft.util.text.StringTextComponent("Navigation lights"), config.traffic.navigationLights)
                .setDefaultValue(true)
                .setSaveConsumer(value -> config.traffic.navigationLights = value)
                .build());
    }

    private static void trails(ConfigBuilder builder, ConfigEntryBuilder entry,
                               OverflightConfig config) {
        ConfigCategory category = builder.getOrCreateCategory(new net.minecraft.util.text.StringTextComponent("Trails"));

        category.addEntry(entry.startDoubleField(
                        new net.minecraft.util.text.StringTextComponent("How long they last"),
                        config.trails.persistenceMultiplier)
                .setDefaultValue(1.0)
                .setMin(0.0).setMax(ConfigEdit.MAX_TRAIL_PERSISTENCE)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "1 is realistic: about forty minutes, which is two"),
                        new net.minecraft.util.text.StringTextComponent("Minecraft days. Fancy also defaults to 1;"),
                        new net.minecraft.util.text.StringTextComponent("lower values make it easier to watch a whole trail"),
                        new net.minecraft.util.text.StringTextComponent("form, spread and disperse."))
                .setSaveConsumer(value -> config.trails.persistenceMultiplier = value)
                .build());

        category.addEntry(entry.startDoubleField(
                        new net.minecraft.util.text.StringTextComponent("Visible at night"), config.trails.nightVisibility)
                .setDefaultValue(0.45)
                .setMin(0.0).setMax(1.0)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "Against 1 for full daylight, scaled by the moon."),
                        new net.minecraft.util.text.StringTextComponent("0 hides them after dark."))
                .setSaveConsumer(value -> config.trails.nightVisibility = value)
                .build());

        category.addEntry(entry.startDoubleField(
                        new net.minecraft.util.text.StringTextComponent("Spread unevenness"), config.trails.spreadVariation)
                .setDefaultValue(0.85)
                .setMin(0.0).setMax(1.0)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "0 gives a ribbon of constant width, which is not what"),
                        new net.minecraft.util.text.StringTextComponent("the real ones look like."))
                .setSaveConsumer(value -> config.trails.spreadVariation = value)
                .build());

        category.addEntry(entry.startDoubleField(
                        new net.minecraft.util.text.StringTextComponent("Meander"), config.trails.shearVariationMs)
                .setDefaultValue(2.6)
                .setMin(0.0).setMax(30.0)
                .setTooltip(new net.minecraft.util.text.StringTextComponent("How much an ageing trail wanders. 0 keeps"),
                        new net.minecraft.util.text.StringTextComponent("it ruler-straight."))
                .setSaveConsumer(value -> config.trails.shearVariationMs = value)
                .build());

        category.addEntry(entry.startIntSlider(
                        new net.minecraft.util.text.StringTextComponent("Strands when frayed"), config.trails.fibres, 1, 8)
                .setDefaultValue(4)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "An old trail frays into this many. 1 is a flat ribbon:"),
                        new net.minecraft.util.text.StringTextComponent("cheaper, and much less convincing."))
                .setSaveConsumer(value -> config.trails.fibres = value)
                .build());
    }

    private static void performance(ConfigBuilder builder, ConfigEntryBuilder entry,
                                    OverflightConfig config) {
        ConfigCategory category = builder.getOrCreateCategory(new net.minecraft.util.text.StringTextComponent("Performance"));

        category.addEntry(entry.startIntSlider(
                        new net.minecraft.util.text.StringTextComponent("Trail detail"), config.graphics.trailDetail, 8, 512)
                .setDefaultValue(192)
                .setTooltip(new net.minecraft.util.text.StringTextComponent("Samples along one trail. The setting that"),
                        new net.minecraft.util.text.StringTextComponent("actually costs frames."))
                .setSaveConsumer(value -> config.graphics.trailDetail = value)
                .build());

        category.addEntry(entry.startBooleanToggle(
                        new net.minecraft.util.text.StringTextComponent("Detailed trails"), config.graphics.detailedTrails)
                .setDefaultValue(true)
                .setTooltip(new net.minecraft.util.text.StringTextComponent("Old trails spread into cloud on one side, hang"),
                        new net.minecraft.util.text.StringTextComponent("fall streaks and break into pieces as they go."),
                        new net.minecraft.util.text.StringTextComponent("Off draws every trail as a plain ribbon, which"),
                        new net.minecraft.util.text.StringTextComponent("costs far less on a busy sky."))
                .setSaveConsumer(value -> config.graphics.detailedTrails = value)
                .build());

        category.addEntry(entry.startBooleanToggle(
                        new net.minecraft.util.text.StringTextComponent("Draw trails with the sky"), config.graphics.drawInSky)
                .setDefaultValue(true)
                .setTooltip(new net.minecraft.util.text.StringTextComponent("Trails drawn with the sun and moon, so terrain,"),
                        new net.minecraft.util.text.StringTextComponent("clouds and a shader pack's clouds cover them."),
                        new net.minecraft.util.text.StringTextComponent("Off draws them with the world, as before."))
                .setSaveConsumer(value -> config.graphics.drawInSky = value)
                .build());

        category.addEntry(entry.startIntSlider(
                        new net.minecraft.util.text.StringTextComponent("Aircraft at once"), config.traffic.maxAircraft, 0, 128)
                .setDefaultValue(32)
                .setSaveConsumer(value -> config.traffic.maxAircraft = value)
                .build());

        category.addEntry(entry.startDoubleField(
                        new net.minecraft.util.text.StringTextComponent("Sky shell radius"), config.graphics.shellRadius)
                .setDefaultValue(512.0)
                .setMin(16.0).setMax(100000.0)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "How far out the sky is drawn. Sizes are right whatever"),
                        new net.minecraft.util.text.StringTextComponent("this is, but it decides what the sky ends up in"),
                        new net.minecraft.util.text.StringTextComponent("front of and behind. Raise it if trails appear"),
                        new net.minecraft.util.text.StringTextComponent("over far terrain drawn by Voxy or Distant"),
                        new net.minecraft.util.text.StringTextComponent("Horizons."))
                .setSaveConsumer(value -> config.graphics.shellRadius = value)
                .build());

        category.addEntry(entry.startBooleanToggle(
                        new net.minecraft.util.text.StringTextComponent("Keep inside vanilla fog"),
                        config.graphics.keepInsideVanillaFog)
                .setDefaultValue(false)
                .setTooltip(new net.minecraft.util.text.StringTextComponent(
                        "Without a shader pack, pull the shell in so Minecraft's"),
                        new net.minecraft.util.text.StringTextComponent("own fog cannot reach the trails."))
                .setSaveConsumer(value -> config.graphics.keepInsideVanillaFog = value)
                .build());
    }
}
