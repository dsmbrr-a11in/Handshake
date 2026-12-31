package org.handshake.prototype;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Set;

final class ImportFiles {
    private ImportFiles() { }

    static String safeName(String value) {
        String name = value == null ? "" : value.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) name = "Shared-file";
        if (name.length() > 120) {
            int dot = name.lastIndexOf('.');
            String suffix = dot > 0 && name.length() - dot <= 16 ? name.substring(dot) : "";
            name = name.substring(0, 120 - suffix.length()) + suffix;
        }
        return name;
    }

    static String uniqueName(String value, Set<String> existing) throws IOException {
        String name = safeName(value);
        if (!existing.contains(name)) return name;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int n = 2; n < 10000; n++) {
            String candidate = stem + " (Handshake " + n + ")" + extension;
            if (!existing.contains(candidate)) return candidate;
        }
        throw new IOException("Could not find an unused filename.");
    }

    static long copy(InputStream input, OutputStream output, long limit) throws IOException {
        if (input == null || output == null) throw new IOException("The file could not be opened.");
        byte[] buffer = new byte[32 * 1024];
        long copied = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (count == 0) continue;
            if (count > limit - copied) throw new IOException("The shared file exceeds the import limit.");
            output.write(buffer, 0, count);
            copied += count;
        }
        return copied;
    }
}
