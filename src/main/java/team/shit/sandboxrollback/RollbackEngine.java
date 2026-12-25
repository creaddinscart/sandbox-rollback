package team.shit.sandboxrollback;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

public final class RollbackEngine {
    public static final RollbackEngine INSTANCE = new RollbackEngine();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss");

    public static final class Scope {
        public String type = "radius";
        public int x;
        public int y;
        public int z;
        public int radius = 48;
        public int x1;
        public int y1;
        public int z1;
        public int x2;
        public int y2;
        public int z2;

        public static Scope radius(ServerPlayer player, int radius) {
            Scope s = new Scope();
            s.type = "radius";
            s.x = (int) Math.floor(player.getX());
            s.y = (int) Math.floor(player.getY());
            s.z = (int) Math.floor(player.getZ());
            s.radius = Math.max(8, Math.min(256, radius));
            return s;
        }

        public static Scope area(int x1, int y1, int z1, int x2, int y2, int z2) {
            Scope s = new Scope();
            s.type = "area";
            s.x1 = Math.min(x1, x2);
            s.y1 = Math.min(y1, y2);
            s.z1 = Math.min(z1, z2);
            s.x2 = Math.max(x1, x2);
            s.y2 = Math.max(y1, y2);
            s.z2 = Math.max(z1, z2);
            return s;
        }

        public static Scope world() {
            Scope s = new Scope();
            s.type = "world";
            return s;
        }

        public int minX() {
            return type.equals("area") ? x1 : x - radius;
        }

        public int maxX() {
            return type.equals("area") ? x2 : x + radius;
        }

        public int minY() {
            return type.equals("area") ? y1 : y - radius;
        }

        public int maxY() {
            return type.equals("area") ? y2 : y + radius;
        }

        public int minZ() {
            return type.equals("area") ? z1 : z - radius;
        }

        public int maxZ() {
            return type.equals("area") ? z2 : z + radius;
        }

        public boolean contains(int px, int py, int pz) {
            if (type.equals("world")) {
                return true;
            }
            return px >= minX() && px <= maxX() && py >= minY() && py <= maxY() && pz >= minZ() && pz <= maxZ();
        }

        public long blockCount() {
            if (type.equals("world")) {
                return Long.MAX_VALUE;
            }
            long dx = (long) maxX() - minX() + 1;
            long dy = (long) maxY() - minY() + 1;
            long dz = (long) maxZ() - minZ() + 1;
            return dx * dy * dz;
        }
    }

    public static final class Pin {
        public String name;
        public long ms;
        public String dimension;
        public Scope scope;
        public String file;
    }

    private RollbackConfig config;
    private MinecraftServer server;
    private Path root;
    private Path journalDir;
    private Path checkpointDir;
    private Path undoDir;
    private Path pinsFile;
    private Journal journal;
    private final List<Journal.Entry> entries = new ArrayList<>();
    private final Map<String, Pin> pins = new LinkedHashMap<>();
    private final Map<String, CompoundTag> knownEntities = new HashMap<>();
    private long lastTick = -1;
    private long pendingAutoRewindAt = 0;
    private int pendingAutoRewindOffset = 10;
    private Scope anchorScope = null;
    private Scope areaScope = null;
    private boolean active = false;
    private boolean restoring = false;

    public synchronized void init(MinecraftServer server) {
        if (active || server == null) {
            return;
        }
        this.server = server;
        Path configPath = server.getServerDirectory().resolve("config/sandboxrollback.json");
        config = RollbackConfig.load(configPath);
        if (!config.enabledOnDedicatedServers && !server.isSingleplayer()) {
            return;
        }
        root = server.getWorldPath(LevelResource.ROOT).resolve("sandboxrollback");
        journalDir = root.resolve("journal");
        checkpointDir = root.resolve("checkpoints");
        undoDir = root.resolve("undo");
        pinsFile = root.resolve("pins.json");
        try {
            Files.createDirectories(journalDir);
            Files.createDirectories(checkpointDir);
            Files.createDirectories(undoDir);
        } catch (IOException ignored) {
        }
        journal = new Journal(journalDir);
        long cutoff = System.currentTimeMillis() - config.historyMinutes * 60000L;
        entries.clear();
        entries.addAll(Journal.loadAll(journalDir, cutoff));
        Journal.prune(journalDir, cutoff - 3600000L, config.maxHistoryMB * 1024L * 1024L);
        loadPins();
        active = true;
    }

    public synchronized void shutdown() {
        if (journal != null) {
            journal.close();
        }
        active = false;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isRestoring() {
        return restoring;
    }

    public RollbackConfig config() {
        return config;
    }

    public void onBlockChange(Level level, BlockPos pos, net.minecraft.world.level.block.state.BlockState before,
                              net.minecraft.world.level.block.state.BlockState after) {
        if (!active || restoring || before == after || level.isClientSide()) {
            return;
        }
        long ms = System.currentTimeMillis();
        String dim = dimension(level);
        append(Journal.BLOCK, ms, level.getGameTime(), dim, StateBridge.blockTag(level, pos));
        CompoundTag be = StateBridge.blockEntityTag(level, pos);
        if (be != null) {
            append(Journal.BLOCK_ENTITY, ms, level.getGameTime(), dim, be);
        }
    }

    public void onPlayerDeath(ServerPlayer player) {
        if (!active || restoring) {
            return;
        }
        long ms = System.currentTimeMillis();
        String dim = dimension(player.level());
        append(Journal.PLAYER, ms, player.level().getGameTime(), dim, StateBridge.playerTag(player));
        CompoundTag tag = new CompoundTag();
        tag.putString("player", player.getUUID().toString());
        tag.putDouble("x", player.getX());
        tag.putDouble("y", player.getY());
        tag.putDouble("z", player.getZ());
        append(Journal.DEATH, ms, player.level().getGameTime(), dim, tag);
        if (config.autoRewindOnDeath) {
            pendingAutoRewindAt = ms + config.autoRewindDelaySeconds * 1000L;
            pendingAutoRewindOffset = config.deathOffsetSeconds;
        }
    }

    public synchronized void tick() {
        if (!active || server == null) {
            return;
        }
        int tickCount = server.getTickCount();
        if (tickCount == lastTick) {
            return;
        }
        lastTick = tickCount;
        long now = System.currentTimeMillis();
        if (tickCount % 20 == 0) {
            for (ServerLevel level : server.getAllLevels()) {
                String dim = dimension(level);
                for (ServerPlayer player : level.players()) {
                    append(Journal.PLAYER, now, level.getGameTime(), dim, StateBridge.playerTag(player));
                }
                append(Journal.WORLD, now, level.getGameTime(), dim, StateBridge.worldTag(level));
                sampleEntities(level, now, dim);
            }
            if (pendingAutoRewindAt > 0 && now >= pendingAutoRewindAt) {
                pendingAutoRewindAt = 0;
                ServerPlayer player = server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
                if (player != null) {
                    rewindDeath(pendingAutoRewindOffset, defaultScope(player), player, true);
                }
            }
        }
        if (journal != null) {
            journal.flush();
        }
        if (tickCount % 600 == 0) {
            long cutoff = now - config.historyMinutes * 60000L;
            entries.removeIf(e -> e.ms < cutoff);
            Journal.prune(journalDir, cutoff - 3600000L, config.maxHistoryMB * 1024L * 1024L);
        }
    }

    private void sampleEntities(ServerLevel level, long now, String dim) {
        for (ServerPlayer player : level.players()) {
            int r = Math.max(32, Math.min(96, config.defaultRadius + 16));
            AABB box = new AABB(player.getX() - r, player.getY() - r, player.getZ() - r,
                    player.getX() + r, player.getY() + r, player.getZ() + r);
            List<Entity> found = level.getEntities(EntityTypeTest.forClass(Entity.class), box, e -> true);
            Map<String, CompoundTag> current = new HashMap<>();
            for (Entity e : found) {
                String key = dim + ":" + e.getUUID();
                current.put(key, StateBridge.entityTag(e));
            }
            for (Map.Entry<String, CompoundTag> item : current.entrySet()) {
                if (!knownEntities.containsKey(item.getKey())) {
                    CompoundTag tag = item.getValue().copy();
                    tag.putLong("ms", now);
                    append(Journal.ENTITY_ADD, now, level.getGameTime(), dim, tag);
                }
            }
            for (Map.Entry<String, CompoundTag> item : knownEntities.entrySet()) {
                if (!item.getKey().startsWith(dim + ":")) {
                    continue;
                }
                if (!current.containsKey(item.getKey())) {
                    CompoundTag tag = item.getValue().copy();
                    tag.putLong("ms", now);
                    append(Journal.ENTITY_REMOVE, now, level.getGameTime(), dim, tag);
                }
            }
            knownEntities.keySet().removeIf(k -> k.startsWith(dim + ":") && !current.containsKey(k));
            knownEntities.putAll(current);
        }
    }

    private void append(byte type, long ms, long tick, String dim, CompoundTag data) {
        if (data == null) {
            return;
        }
        Journal.Entry entry = new Journal.Entry(ms, tick, type, dim, data);
        entries.add(entry);
        if (journal != null) {
            try {
                journal.append(entry);
            } catch (IOException ignored) {
            }
        }
    }

    public Scope defaultScope(ServerPlayer player) {
        if (anchorScope != null) {
            return anchorScope;
        }
        if (areaScope != null) {
            return areaScope;
        }
        return Scope.radius(player, config.defaultRadius);
    }

    public void setAnchor(Scope scope) {
        this.anchorScope = scope;
        this.areaScope = null;
    }

    public void setArea(int x1, int y1, int z1, int x2, int y2, int z2) {
        this.areaScope = Scope.area(x1, y1, z1, x2, y2, z2);
        this.anchorScope = null;
    }

    public void clearScope() {
        this.anchorScope = null;
        this.areaScope = null;
    }

    public String saveCheckpoint(String name, Scope scope, ServerPlayer player) {
        if (!active) {
            return "Rollback is not active in this world.";
        }
        String safe = name.replaceAll("[^A-Za-z0-9_-]", "_");
        if (safe.isEmpty()) {
            return "Invalid checkpoint name.";
        }
        if (scope.blockCount() > 3000000L) {
            return "Checkpoint scope is too large. Use a radius of 96 or smaller.";
        }
        CompoundTag snapshot = snapshot(scope, player);
        Path file = checkpointDir.resolve(safe + ".srck");
        try {
            NbtIo.writeCompressed(snapshot, file);
        } catch (IOException e) {
            return "Failed to write checkpoint: " + e.getMessage();
        }
        Pin pin = new Pin();
        pin.name = safe;
        pin.ms = snapshot.getLongOr("ms", System.currentTimeMillis());
        pin.dimension = dimension(player.level());
        pin.scope = scope;
        pin.file = file.getFileName().toString();
        pins.put(safe, pin);
        savePins();
        return "Saved checkpoint '" + safe + "' (" + countBlocks(snapshot) + " blocks).";
    }

    public String loadCheckpoint(String name, ServerPlayer player, boolean force) {
        if (name.equals("latest") && !pins.isEmpty()) {
            Pin newest = null;
            for (Pin candidate : pins.values()) {
                if (newest == null || candidate.ms >= newest.ms) {
                    newest = candidate;
                }
            }
            name = newest.name;
        }
        Pin pin = pins.get(name);
        if (pin == null) {
            return "No checkpoint named '" + name + "'.";
        }
        CompoundTag snapshot;
        try {
            snapshot = NbtIo.readCompressed(checkpointDir.resolve(pin.file), NbtAccounter.unlimitedHeap());
        } catch (Exception e) {
            return "Cannot read checkpoint '" + name + "': " + e.getMessage();
        }
        if (!force) {
            return "Checkpoint '" + name + "' would restore " + countBlocks(snapshot)
                    + " blocks. Run again with force or confirm in the GUI.";
        }
        writeUndo(snapshot, player);
        restoreSnapshot(snapshot, player);
        return "Restored checkpoint '" + name + "'.";
    }

    public String listCheckpoints() {
        if (pins.isEmpty()) {
            return "No checkpoints saved.";
        }
        StringBuilder sb = new StringBuilder("Checkpoints:");
        for (Pin pin : pins.values()) {
            sb.append("\n  ").append(pin.name).append("  ")
                    .append(LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(pin.ms),
                            java.time.ZoneId.systemDefault()).format(FILE_STAMP))
                    .append("  ").append(pin.scope.type).append(" ")
                    .append(pin.scope.type.equals("radius") ? pin.scope.radius : "");
        }
        return sb.toString();
    }

    public String deleteCheckpoint(String name) {
        Pin pin = pins.remove(name);
        if (pin == null) {
            return "No checkpoint named '" + name + "'.";
        }
        try {
            Files.deleteIfExists(checkpointDir.resolve(pin.file));
        } catch (IOException ignored) {
        }
        savePins();
        return "Deleted checkpoint '" + name + "'.";
    }

    public String rewindTime(long seconds, Scope scope, ServerPlayer player, boolean force) {
        long targetMs = System.currentTimeMillis() - seconds * 1000L;
        return rewindTo(targetMs, scope, player, force);
    }

    public String rewindUntil(long targetMs, Scope scope, ServerPlayer player, boolean force) {
        return rewindTo(targetMs, scope, player, force);
    }

    public String rewindDeath(int seconds, Scope scope, ServerPlayer player, boolean force) {
        Journal.Entry death = null;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).type == Journal.DEATH) {
                death = entries.get(i);
                break;
            }
        }
        if (death == null) {
            return "No recorded death in the current timeline.";
        }
        return rewindTo(death.ms - seconds * 1000L, scope, player, force);
    }

    public String previewDeath(int seconds, Scope scope, ServerPlayer player) {
        Journal.Entry death = null;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).type == Journal.DEATH) {
                death = entries.get(i);
                break;
            }
        }
        if (death == null) {
            return "No recorded death in the current timeline.";
        }
        return countPreview(death.ms - seconds * 1000L, scope, player);
    }

    public String previewTime(long seconds, Scope scope, ServerPlayer player) {
        return countPreview(System.currentTimeMillis() - seconds * 1000L, scope, player);
    }

    private String countPreview(long targetMs, Scope scope, ServerPlayer player) {
        long[] counts = new long[4];
        for (Journal.Entry e : entries) {
            if (e.ms <= targetMs || !inScope(e, scope, player)) {
                continue;
            }
            if (e.type == Journal.BLOCK || e.type == Journal.BLOCK_ENTITY) {
                counts[0]++;
            } else if (e.type == Journal.ENTITY_ADD || e.type == Journal.ENTITY_REMOVE) {
                counts[1]++;
            } else if (e.type == Journal.DEATH) {
                counts[2]++;
            }
        }
        return "Preview: " + counts[0] + " block changes, " + counts[1] + " entity changes, "
                + counts[2] + " deaths. Append 'force' to apply.";
    }

    public String rewindTo(long targetMs, Scope scope, ServerPlayer player, boolean force) {
        if (!active) {
            return "Rollback is not active in this world.";
        }
        long earliest = entries.isEmpty() ? System.currentTimeMillis() : entries.get(0).ms;
        if (targetMs < earliest) {
            return "Target is older than the recorded timeline ("
                    + ((System.currentTimeMillis() - earliest) / 1000) + "s available). Increase historyMinutes.";
        }
        if (!force) {
            return countPreview(targetMs, scope, player);
        }
        writeUndo(snapshot(scope, player), player);
        restoring = true;
        int applied = 0;
        try {
            for (int i = entries.size() - 1; i >= 0; i--) {
                Journal.Entry e = entries.get(i);
                if (e.ms <= targetMs || !inScope(e, scope, player)) {
                    continue;
                }
                Level level = player.level();
                switch (e.type) {
                    case Journal.BLOCK -> {
                        StateBridge.restoreBlock(level, e.data);
                        applied++;
                    }
                    case Journal.BLOCK_ENTITY -> {
                        StateBridge.restoreBlockEntity(level, e.data);
                        applied++;
                    }
                    case Journal.ENTITY_ADD -> {
                        Entity entity = level.getEntity(parseUuid(e.data.getStringOr("uuid", "")));
                        if (entity != null && !(entity instanceof ServerPlayer)) {
                            entity.discard();
                            applied++;
                        }
                    }
                    case Journal.ENTITY_REMOVE -> {
                        if (!hasEntity(level, parseUuid(e.data.getStringOr("uuid", "")))) {
                            StateBridge.restoreEntity(level, e.data);
                            applied++;
                        }
                    }
                    default -> {
                    }
                }
            }
            CompoundTag playerState = null;
            CompoundTag worldState = null;
            for (int i = entries.size() - 1; i >= 0; i--) {
                Journal.Entry e = entries.get(i);
                if (e.ms > targetMs || !dimension(player.level()).equals(e.dimension)) {
                    continue;
                }
                if (e.type == Journal.PLAYER && playerState == null) {
                    playerState = e.data;
                } else if (e.type == Journal.WORLD && worldState == null) {
                    worldState = e.data;
                }
                if (playerState != null && worldState != null) {
                    break;
                }
            }
            if (playerState != null) {
                StateBridge.restorePlayer(player, playerState);
            }
            if (worldState != null) {
                StateBridge.restoreWorld(player.level(), worldState,
                        config.restoreGameTime, config.restoreWeather);
            }
        } finally {
            restoring = false;
            if (journal != null) {
                journal.flush();
            }
        }
        return "Rewound " + ((System.currentTimeMillis() - targetMs) / 1000)
                + "s and applied " + applied + " changes.";
    }

    private boolean hasEntity(Level level, UUID uuid) {
        return uuid != null && level.getEntity(uuid) != null;
    }

    public String undo(ServerPlayer player) {
        if (!active) {
            return "Rollback is not active in this world.";
        }
        Path newest = newestFile(undoDir, ".srck");
        if (newest == null) {
            return "No undo snapshot available.";
        }
        try {
            CompoundTag snapshot = NbtIo.readCompressed(newest, NbtAccounter.unlimitedHeap());
            restoreSnapshot(snapshot, player);
            Files.deleteIfExists(newest);
            return "Undid the last rollback.";
        } catch (Exception e) {
            return "Failed to undo: " + e.getMessage();
        }
    }

    public String status(ServerPlayer player) {
        if (!active) {
            return "Sandbox Rollback is inactive in this world.";
        }
        long now = System.currentTimeMillis();
        long oldest = entries.isEmpty() ? now : entries.get(0).ms;
        long lastDeath = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).type == Journal.DEATH) {
                lastDeath = entries.get(i).ms;
                break;
            }
        }
        return "Sandbox Rollback | records=" + entries.size()
                + " | timeline=" + ((now - oldest) / 1000) + "s / " + (config.historyMinutes * 60) + "s"
                + " | checkpoints=" + pins.size()
                + " | defaultRadius=" + config.defaultRadius
                + " | deathOffset=" + config.deathOffsetSeconds + "s"
                + (lastDeath > 0 ? " | lastDeath=" + ((now - lastDeath) / 1000) + "s ago" : "");
    }

    public String configSet(String key, String value) {
        try {
            switch (key) {
                case "historyMinutes" -> config.historyMinutes = Integer.parseInt(value);
                case "maxHistoryMB" -> config.maxHistoryMB = Integer.parseInt(value);
                case "defaultRadius" -> config.defaultRadius = Integer.parseInt(value);
                case "deathOffsetSeconds" -> config.deathOffsetSeconds = Integer.parseInt(value);
                case "autoRewindOnDeath" -> config.autoRewindOnDeath = Boolean.parseBoolean(value);
                case "autoRewindDelaySeconds" -> config.autoRewindDelaySeconds = Integer.parseInt(value);
                case "quickRewindSeconds" -> config.quickRewindSeconds = Integer.parseInt(value);
                case "restoreGameTime" -> config.restoreGameTime = Boolean.parseBoolean(value);
                case "restoreWeather" -> config.restoreWeather = Boolean.parseBoolean(value);
                case "preRewindBackup" -> config.preRewindBackup = Boolean.parseBoolean(value);
                case "requireConfirmDialog" -> config.requireConfirmDialog = Boolean.parseBoolean(value);
                case "enabledOnDedicatedServers" -> config.enabledOnDedicatedServers = Boolean.parseBoolean(value);
                default -> {
                    return "Unknown config key '" + key + "'.";
                }
            }
        } catch (NumberFormatException e) {
            return "Invalid value '" + value + "' for " + key + ".";
        }
        config.clamp();
        RollbackConfig.save(config, server.getServerDirectory().resolve("config/sandboxrollback.json"));
        return "Set " + key + " = " + value + ".";
    }

    public String reloadConfig() {
        config = RollbackConfig.load(server.getServerDirectory().resolve("config/sandboxrollback.json"));
        return "Reloaded config.";
    }

    private boolean inScope(Journal.Entry e, Scope scope, ServerPlayer player) {
        if (!dimension(player.level()).equals(e.dimension)) {
            return false;
        }
        if (scope.type.equals("world") || e.type == Journal.PLAYER || e.type == Journal.DEATH
                || e.type == Journal.WORLD) {
            return true;
        }
        int x;
        int y;
        int z;
        if (e.type == Journal.BLOCK || e.type == Journal.BLOCK_ENTITY) {
            x = e.data.getIntOr("x", 0);
            y = e.data.getIntOr("y", 0);
            z = e.data.getIntOr("z", 0);
        } else if (e.type == Journal.ENTITY_ADD || e.type == Journal.ENTITY_REMOVE) {
            x = (int) Math.floor(e.data.getDoubleOr("x", 0.0));
            y = (int) Math.floor(e.data.getDoubleOr("y", 0.0));
            z = (int) Math.floor(e.data.getDoubleOr("z", 0.0));
        } else {
            return true;
        }
        return scope.contains(x, y, z);
    }

    private CompoundTag snapshot(Scope scope, ServerPlayer player) {
        Level level = player.level();
        CompoundTag snap = new CompoundTag();
        snap.putLong("ms", System.currentTimeMillis());
        snap.putString("dimension", dimension(level));
        snap.put("scope", scopeToTag(scope));
        snap.put("player", StateBridge.playerTag(player));
        snap.put("world", StateBridge.worldTag(level));
        ListTag blocks = new ListTag();
        ListTag blockEntities = new ListTag();
        int minY = Math.max(level.getMinY(), scope.minY());
        int maxY = Math.min(level.getMaxY() - 1, scope.maxY());
        for (int x = scope.minX(); x <= scope.maxX(); x++) {
            for (int z = scope.minZ(); z <= scope.maxZ(); z++) {
                for (int y = minY; y <= maxY; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    CompoundTag tag = StateBridge.blockTag(level, pos);
                    if (!tag.getCompoundOrEmpty("state").getStringOr("Name", "").equals("minecraft:air")) {
                        blocks.add(tag);
                        CompoundTag be = StateBridge.blockEntityTag(level, pos);
                        if (be != null) {
                            blockEntities.add(be);
                        }
                    }
                }
            }
        }
        snap.put("blocks", blocks);
        snap.put("blockEntities", blockEntities);
        return snap;
    }

    private void restoreSnapshot(CompoundTag snap, ServerPlayer player) {
        Level level = player.level();
        Scope scope = tagToScope(snap.getCompoundOrEmpty("scope"));
        restoring = true;
        try {
            int minY = Math.max(level.getMinY(), scope.minY());
            int maxY = Math.min(level.getMaxY() - 1, scope.maxY());
            for (int x = scope.minX(); x <= scope.maxX(); x++) {
                for (int z = scope.minZ(); z <= scope.maxZ(); z++) {
                    for (int y = minY; y <= maxY; y++) {
                        level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
            for (Object item : snap.getListOrEmpty("blocks")) {
                if (item instanceof CompoundTag tag) {
                    StateBridge.restoreBlock(level, tag);
                }
            }
            for (Object item : snap.getListOrEmpty("blockEntities")) {
                if (item instanceof CompoundTag tag) {
                    StateBridge.restoreBlockEntity(level, tag);
                }
            }
            StateBridge.restorePlayer(player, snap.getCompoundOrEmpty("player"));
            StateBridge.restoreWorld(level, snap.getCompoundOrEmpty("world"),
                    config.restoreGameTime, config.restoreWeather);
        } finally {
            restoring = false;
            if (journal != null) {
                journal.flush();
            }
        }
    }

    private void writeUndo(CompoundTag snapshot, ServerPlayer player) {
        if (!config.preRewindBackup || !active) {
            return;
        }
        String stamp = LocalDateTime.now().format(FILE_STAMP) + "-" + UUID.randomUUID().toString().substring(0, 6);
        try {
            NbtIo.writeCompressed(snapshot, undoDir.resolve(stamp + ".srck"));
            List<Path> files;
            try (Stream<Path> stream = Files.list(undoDir)) {
                files = stream.sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
            }
            while (files.size() > 5) {
                Files.deleteIfExists(files.remove(0));
            }
        } catch (IOException ignored) {
        }
    }

    private static CompoundTag scopeToTag(Scope scope) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", scope.type);
        tag.putInt("x", scope.x);
        tag.putInt("y", scope.y);
        tag.putInt("z", scope.z);
        tag.putInt("radius", scope.radius);
        tag.putInt("x1", scope.x1);
        tag.putInt("y1", scope.y1);
        tag.putInt("z1", scope.z1);
        tag.putInt("x2", scope.x2);
        tag.putInt("y2", scope.y2);
        tag.putInt("z2", scope.z2);
        return tag;
    }

    private static Scope tagToScope(CompoundTag tag) {
        Scope scope = new Scope();
        scope.type = tag.getStringOr("type", "radius");
        scope.x = tag.getIntOr("x", 0);
        scope.y = tag.getIntOr("y", 0);
        scope.z = tag.getIntOr("z", 0);
        scope.radius = tag.getIntOr("radius", 48);
        scope.x1 = tag.getIntOr("x1", 0);
        scope.y1 = tag.getIntOr("y1", 0);
        scope.z1 = tag.getIntOr("z1", 0);
        scope.x2 = tag.getIntOr("x2", 0);
        scope.y2 = tag.getIntOr("y2", 0);
        scope.z2 = tag.getIntOr("z2", 0);
        return scope;
    }

    private static int countBlocks(CompoundTag snapshot) {
        return snapshot.getListOrEmpty("blocks").size();
    }

    private static Path newestFile(Path dir, String suffix) {
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(p -> p.getFileName().toString().endsWith(suffix))
                    .max(Comparator.comparing(p -> p.getFileName().toString())).orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static UUID parseUuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String dimension(Level level) {
        return level.dimension().identifier().toString();
    }

    private void loadPins() {
        pins.clear();
        if (!Files.exists(pinsFile)) {
            return;
        }
        try {
            String json = Files.readString(pinsFile, StandardCharsets.UTF_8);
            Map<String, Pin> parsed = GSON.fromJson(json, Map.class);
            if (parsed != null) {
                pins.putAll(parsed);
            }
        } catch (Exception ignored) {
        }
    }

    private void savePins() {
        try {
            Files.writeString(pinsFile, GSON.toJson(pins), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }
}
