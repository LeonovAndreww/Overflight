package dev.overflight.forge16;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import cpw.mods.fml.common.Loader;
import dev.overflight.core.config.OverflightConfig;

/** Reads and writes config/overflight.json; a file that does not parse is left alone. */
public final class ConfigIo {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ConfigIo() {}

    public static File path() {
        return new File(Loader.instance().getConfigDir(), "overflight.json");
    }

    public static OverflightConfig load() {
        File file = path();
        if (!file.exists()) {
            OverflightConfig fresh = new OverflightConfig().applyPreset().sanitise();
            save(fresh);
            return fresh;
        }
        try (Reader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            OverflightConfig loaded = GSON.fromJson(reader, OverflightConfig.class);
            if (loaded == null) {
                loaded = new OverflightConfig();
            }
            return loaded.applyPreset().sanitise();
        } catch (IOException | JsonParseException e) {
            Overflight16.LOG.log(java.util.logging.Level.SEVERE, "Could not read " + file + ", running on defaults and leaving the file alone", e);
            backUpBroken(file);
            return new OverflightConfig().applyPreset().sanitise();
        }
    }

    public static void save(OverflightConfig config) {
        File file = path();
        try {
            file.getParentFile().mkdirs();
            // Write beside the target and move into place, so a power cut mid-write
            // cannot leave a truncated config behind.
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            try (Writer writer = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
                GSON.toJson(config, writer);
            }
            java.nio.file.Path from = tmp.toPath();
            java.nio.file.Path to = file.toPath();
            try {
                java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Overflight16.LOG.log(java.util.logging.Level.SEVERE, "Could not write " + file, e);
        }
    }

    /** Keeps a copy of an unreadable config so the next save cannot destroy it. */
    private static void backUpBroken(File file) {
        try {
            java.nio.file.Files.copy(file.toPath(), new File(file.getParentFile(), file.getName() + ".bad").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // best effort only
        }
    }
}
