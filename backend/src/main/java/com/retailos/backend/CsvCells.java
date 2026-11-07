package com.retailos.backend;

final class CsvCells {
    private CsvCells() {}
    static String quote(Object value) {
        String text = value == null ? "" : value.toString();
        String leading = text.stripLeading();
        if (!leading.isEmpty() && "=+-@".indexOf(leading.charAt(0)) >= 0
                || !text.isEmpty() && (text.charAt(0) == '\t' || text.charAt(0) == '\r')) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
