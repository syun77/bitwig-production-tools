package io.github.march7.bitwigmcp.bitwig;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class BitwigPresetDescription {
    public static final String OPERATION = "preset_description_update";

    public record Edit(Path path, String description, String expectedDescription) {}

    private BitwigPresetDescription() {}

    public static synchronized Map<String, Object> update(ClassLoader loader, List<Edit> edits, boolean apply)
            throws ReflectiveOperationException {
        var format = new Format(loader);
        var results = new ArrayList<Map<String, String>>();
        var seen = new HashSet<Path>();
        for (Edit edit : edits) {
            String previous = "";
            String status;
            String detail = "";
            try {
                Path file = checkedPath(edit.path);
                if (!seen.add(file)) throw new IOException("Duplicate preset path");
                Map<?, ?> original = format.read(file);
                previous = format.comment(original);
                if (previous.equals(edit.description)) {
                    status = "unchanged";
                } else {
                    if (edit.expectedDescription != null && !previous.equals(edit.expectedDescription)) {
                        throw new IOException("Current description does not match expected_description");
                    }
                    updateOne(format, edit.description, file, original, apply);
                    status = apply ? "updated" : "ready";
                }
            } catch (Exception error) {
                status = "failed";
                Throwable cause = error instanceof InvocationTargetException invocation ? invocation.getCause() : error;
                detail = Objects.toString(cause.getMessage(), cause.getClass().getSimpleName());
            }
            results.add(Map.of("preset_path", edit.path.toString(), "previous_description", previous,
                "description", edit.description, "status", status, "detail", detail));
        }
        return Map.of("action", apply ? "apply" : "preview", "results", results);
    }

    private static void updateOne(Format format, String comment, Path file, Map<?, ?> original, boolean apply)
            throws ReflectiveOperationException, IOException {
        var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        byte[] before = metadataRegion(file);
        Path stage = Files.createTempFile("bitwig-preset-description-", ".bwpreset");
        try {
            Files.copy(file, stage, StandardCopyOption.REPLACE_EXISTING);
            Map<?, ?> edited = format.read(stage);
            format.setComment.invoke(null, edited, comment);
            format.write.invoke(format.writer, stage.toFile(), edited);
            Map<?, ?> verified = format.read(stage);
            byte[] after = metadataRegion(stage);
            if (!format.comment(verified).equals(comment) || !otherMetadataMatches(original, verified)) {
                throw new IOException("Bitwig did not preserve all other metadata");
            }
            if (after.length != before.length || !payloadMatches(file, stage, before.length)) {
                throw new IOException("The description does not fit in the existing metadata region");
            }
            if (apply) writeInPlace(file, attributes, before, after);
        } finally {
            Files.deleteIfExists(stage);
        }
    }

    private static boolean otherMetadataMatches(Map<?, ?> before, Map<?, ?> after) {
        var keys = new HashSet<Object>(before.keySet());
        keys.addAll(after.keySet());
        keys.remove("comment");
        return keys.stream().allMatch(key -> before.containsKey(key) && after.containsKey(key)
            && Objects.deepEquals(before.get(key), after.get(key)));
    }

    private static Path checkedPath(Path path) throws IOException {
        if (!path.isAbsolute() || path.getFileName() == null
                || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bwpreset")
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Use an absolute path to an existing .bwpreset file");
        }
        return path.toRealPath();
    }

    private static byte[] metadataRegion(Path file) throws IOException {
        try (var input = Files.newInputStream(file)) {
            byte[] header = input.readNBytes(42);
            String text = new String(header, StandardCharsets.US_ASCII);
            if (header.length != 42 || !text.startsWith("BtWg00030002")) {
                throw new IOException("Unsupported Bitwig preset header");
            }
            // Container header offsets point to the serialized device and its optional ZIP payload.
            long offset;
            try {
                offset = Long.parseLong(text.substring(16, 24), 16);
            } catch (NumberFormatException error) {
                throw new IOException("Invalid Bitwig preset offset", error);
            }
            if (offset <= header.length || offset > 1_048_576 || offset >= Files.size(file)) {
                throw new IOException("Unsupported Bitwig metadata region");
            }
            byte[] region = Arrays.copyOf(header, (int) offset);
            int read = input.readNBytes(region, header.length, region.length - header.length);
            if (read != region.length - header.length) throw new IOException("Incomplete preset header");
            return region;
        }
    }

    private static boolean payloadMatches(Path file, Path stage, int offset) throws IOException {
        if (Files.size(file) != Files.size(stage)) return false;
        try (var first = Files.newInputStream(file); var second = Files.newInputStream(stage)) {
            first.skipNBytes(offset);
            second.skipNBytes(offset);
            byte[] block;
            do {
                block = first.readNBytes(65_536);
                if (!Arrays.equals(block, second.readNBytes(65_536))) return false;
            } while (block.length != 0);
            return true;
        }
    }

    private static void writeInPlace(Path file, BasicFileAttributes original, byte[] before, byte[] after) throws IOException {
        try (var target = new RandomAccessFile(file.toFile(), "rw"); var lock = target.getChannel().lock()) {
            var current = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            byte[] observed = new byte[before.length];
            target.readFully(observed);
            if (!original.isRegularFile() || !current.isRegularFile()
                    || !Objects.equals(original.fileKey(), current.fileKey())
                    || original.size() != current.size()
                    || !original.lastModifiedTime().equals(current.lastModifiedTime())
                    || !Arrays.equals(observed, before)) {
                throw new IOException("Preset changed since the update was prepared");
            }
            try {
                target.seek(0);
                target.write(after);
                target.getFD().sync();
                target.seek(0);
                target.readFully(observed);
                if (!Arrays.equals(after, observed)) throw new IOException("Description readback failed");
            } catch (IOException error) {
                try {
                    target.seek(0);
                    target.write(before);
                    target.getFD().sync();
                } catch (IOException rollback) {
                    error.addSuppressed(rollback);
                }
                throw error;
            }
        }
    }

    private static final class Format {
        private final Object writer;
        private final Method read;
        private final Method write;
        private final Method getComment;
        private final Method setComment;

        Format(ClassLoader loader) throws ReflectiveOperationException {
            var format = loader.loadClass("com.bitwig.flt.file.format.FloatDeviceContentsFileFormat");
            writer = format.getMethod("bXk").invoke(null);
            read = format.getMethod("EsT", File.class);
            write = format.getMethod("DkT", File.class, Map.class);
            var fields = loader.loadClass("com.bitwig.flt.file.format.Eu1");
            getComment = fields.getMethod("pjD", Map.class);
            setComment = fields.getMethod("pjD", Map.class, String.class);
        }

        Map<?, ?> read(Path file) throws ReflectiveOperationException, IOException {
            if (read.invoke(writer, file.toFile()) instanceof Map<?, ?> metadata) return metadata;
            throw new IOException("Bitwig could not read preset metadata");
        }

        String comment(Map<?, ?> metadata) throws ReflectiveOperationException {
            return (String) getComment.invoke(null, metadata);
        }
    }
}
