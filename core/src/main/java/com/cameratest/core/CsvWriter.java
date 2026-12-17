package com.cameratest.core;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/** RFC 4180 field/row formatting without performing file I/O. */
public final class CsvWriter {
    private CsvWriter() {
    }

    /** Null fields are empty; CR, LF, comma and double quote trigger quoting. */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        boolean quote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0;
        String escaped = value.replace("\"", "\"\"");
        return quote ? '"' + escaped + '"' : escaped;
    }

    public static String writeRow(List<String> fields) {
        Objects.requireNonNull(fields, "fields");
        StringBuilder row = new StringBuilder();
        appendRow(row, fields);
        return row.toString();
    }

    public static void appendRow(StringBuilder destination, List<String> fields) {
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(fields, "fields");
        for (int index = 0; index < fields.size(); index++) {
            if (index > 0) {
                destination.append(',');
            }
            destination.append(escape(fields.get(index)));
        }
        destination.append("\r\n");
    }

    public static byte[] toUtf8(String csv) {
        return Objects.requireNonNull(csv, "csv").getBytes(StandardCharsets.UTF_8);
    }

    public static int utf8ByteCount(String csv) {
        return toUtf8(csv).length;
    }
}
