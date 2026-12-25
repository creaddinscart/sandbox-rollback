package team.shit.sandboxrollback;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

public final class Journal {
    public static final byte BLOCK = 1;
    public static final byte BLOCK_ENTITY = 2;
    public static final byte ENTITY_ADD = 3;
    public static final byte ENTITY_REMOVE = 4;
    public static final byte PLAYER = 5;
    public static final byte DEATH = 6;
    public static final byte WORLD = 7;

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH");

    public static final class Entry {
        public final long ms;
        public final long tick;
        public final byte type;
        public final String dimension;
        public final CompoundTag data;

        public Entry(long ms, long tick, byte type, String dimension, CompoundTag data) {
            this.ms = ms;
            this.tick = tick;
            this.type = type;
            this.dimension = dimension;
            this.data = data;
        }
    }

    private final Path dir;
    private DataOutputStream out;
    private String currentStamp;

    public Journal(Path dir) {
        this.dir = dir;
    }

    public synchronized void append(Entry entry) throws IOException {
        Files.createDirectories(dir);
        String stamp = LocalDateTime.now().format(STAMP);
        if (out == null || !stamp.equals(currentStamp)) {
            close();
            currentStamp = stamp;
            out = new DataOutputStream(new java.io.BufferedOutputStream(
                    Files.newOutputStream(dir.resolve("journal-" + stamp + ".jrnl"),
                            java.nio.file.StandardOpenOption.CREATE,
                            java.nio.file.StandardOpenOption.APPEND)));
        }
        CompoundTag tag = new CompoundTag();
        tag.putLong("ms", entry.ms);
        tag.putLong("tick", entry.tick);
        tag.putByte("type", entry.type);
        tag.putString("dimension", entry.dimension == null ? "" : entry.dimension);
        tag.put("data", entry.data);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(raw));
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(raw.toByteArray());
        }
        byte[] bytes = compressed.toByteArray();
        CRC32 crc = new CRC32();
        crc.update(bytes);
        out.writeInt(bytes.length);
        out.writeLong(crc.getValue());
        out.write(bytes);
    }

    public synchronized void flush() {
        if (out != null) {
            try {
                out.flush();
            } catch (IOException ignored) {
            }
        }
    }

    public synchronized void close() {
        if (out != null) {
            try {
                out.close();
            } catch (IOException ignored) {
            }
            out = null;
        }
    }

    public static List<Entry> loadAll(Path dir, long cutoffMs) {
        List<Entry> result = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return result;
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(p -> p.getFileName().toString().endsWith(".jrnl"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
        } catch (IOException e) {
            return result;
        }
        for (Path file : files) {
            try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(file)))) {
                while (true) {
                    int len;
                    try {
                        len = in.readInt();
                    } catch (EOFException end) {
                        break;
                    }
                    if (len <= 0 || len > 32 * 1024 * 1024) {
                        break;
                    }
                    long crc = in.readLong();
                    byte[] bytes = in.readNBytes(len);
                    if (bytes.length != len) {
                        break;
                    }
                    CRC32 check = new CRC32();
                    check.update(bytes);
                    if (check.getValue() != crc) {
                        break;
                    }
                    byte[] raw;
                    try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                        raw = gzip.readAllBytes();
                    }
                    CompoundTag tag = NbtIo.read(new DataInputStream(new ByteArrayInputStream(raw)));
                    long ms = tag.getLongOr("ms", 0L);
                    if (ms < cutoffMs) {
                        continue;
                    }
                    result.add(new Entry(ms, tag.getLongOr("tick", 0L), tag.getByteOr("type", (byte) 0),
                            tag.getStringOr("dimension", ""), tag.getCompoundOrEmpty("data")));
                }
            } catch (Exception ignored) {
            }
        }
        result.sort(Comparator.comparingLong(e -> e.ms));
        return result;
    }

    public static void prune(Path dir, long cutoffFileMillis, long maxBytes) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(p -> p.getFileName().toString().endsWith(".jrnl"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
        } catch (IOException e) {
            return;
        }
        long total = 0;
        for (Path p : files) {
            try {
                total += Files.size(p);
            } catch (IOException ignored) {
            }
        }
        for (Path p : files) {
            String name = p.getFileName().toString();
            String stamp = name.replace("journal-", "").replace(".jrnl", "");
            boolean old = false;
            try {
                LocalDateTime t = LocalDateTime.parse(stamp, STAMP);
                old = t.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() < cutoffFileMillis;
            } catch (Exception ignored) {
            }
            long size = 0;
            try {
                size = Files.size(p);
            } catch (IOException ignored) {
            }
            if (old || total > maxBytes) {
                try {
                    Files.deleteIfExists(p);
                    total -= size;
                } catch (IOException ignored) {
                }
            }
        }
    }
}
