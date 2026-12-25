package team.shit.sandboxrollback;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RollbackConfig {
    public int historyMinutes = 15;
    public int maxHistoryMB = 256;
    public int defaultRadius = 48;
    public int deathOffsetSeconds = 10;
    public boolean autoRewindOnDeath = false;
    public int autoRewindDelaySeconds = 3;
    public int quickRewindSeconds = 30;
    public boolean restoreGameTime = true;
    public boolean restoreWeather = true;
    public boolean preRewindBackup = true;
    public boolean requireConfirmDialog = true;
    public boolean enabledOnDedicatedServers = false;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static RollbackConfig load(Path path) {
        RollbackConfig config = new RollbackConfig();
        if (!Files.exists(path)) {
            save(config, path);
            return config;
        }
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            RollbackConfig parsed = GSON.fromJson(json, RollbackConfig.class);
            if (parsed != null) {
                config = parsed;
            }
        } catch (Exception ignored) {
        }
        config.clamp();
        return config;
    }

    public static void save(RollbackConfig config, Path path) {
        config.clamp();
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(config), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    public void clamp() {
        historyMinutes = Math.max(1, Math.min(120, historyMinutes));
        maxHistoryMB = Math.max(8, Math.min(4096, maxHistoryMB));
        defaultRadius = Math.max(8, Math.min(256, defaultRadius));
        deathOffsetSeconds = Math.max(1, Math.min(3600, deathOffsetSeconds));
        autoRewindDelaySeconds = Math.max(0, Math.min(60, autoRewindDelaySeconds));
        quickRewindSeconds = Math.max(1, Math.min(3600, quickRewindSeconds));
    }
}
