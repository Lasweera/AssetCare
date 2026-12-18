package com.assetcare.insight;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pattern matching over the text of a document. Everything found is a suggestion to be checked. */
final class DocumentReader {
    record Suggestion(String field, String value, String foundIn) {}

    private static final Map<String, List<String>> TYPES = Map.of(
            "INSURANCE", List.of("insurance", "policy number", "premium"),
            "INSPECTION_REPORT", List.of("inspection report"),
            "SERVICE_REPORT", List.of("service report", "job sheet", "repair report"),
            "WARRANTY", List.of("warranty card", "warranty certificate", "terms of warranty"),
            "INVOICE", List.of("invoice"),
            "RECEIPT", List.of("receipt"),
            "MANUAL", List.of("user manual", "instruction manual", "user guide"));
    // Most specific first: an invoice that mentions a warranty is still an invoice.
    private static final List<String> ORDER = List.of("INSURANCE", "INSPECTION_REPORT", "SERVICE_REPORT",
            "WARRANTY", "INVOICE", "RECEIPT", "MANUAL");

    private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Pattern DAY_FIRST = Pattern.compile("\\b(\\d{1,2})[/.](\\d{1,2})[/.](\\d{4})\\b");
    private static final Pattern TOTAL = Pattern.compile(
            "(?i)^(?!.*sub\\s*-?total).*\\btotal\\b.*?(LKR|USD|EUR|GBP|INR|AUD|Rs\\.?)\\s*([0-9][0-9,]*(?:\\.\\d{1,2})?)");
    private static final Pattern NUMBER = Pattern.compile(
            "(?i)\\b(?:invoice|receipt)\\s*(?:no\\.?|number|#)\\s*[:#]?\\s*([A-Z0-9][A-Z0-9/-]*)");
    private static final Pattern SERIAL = Pattern.compile(
            "(?i)\\b(?:serial\\s*(?:no\\.?|number|#)?|s/n)\\s*[:#]\\s*([A-Z0-9][A-Z0-9-]{3,})");
    private static final Pattern WARRANTY = Pattern.compile(
            "(?i)(?:(\\d{1,2})\\s*(year|month)s?\\s+warranty|warranty\\s*(?:period)?\\s*[:-]?\\s*(\\d{1,2})\\s*(year|month))");

    private DocumentReader() {}

    static String type(String text) {
        var lower = text.toLowerCase(Locale.ROOT);
        return ORDER.stream().filter(type -> TYPES.get(type).stream().anyMatch(lower::contains))
                .findFirst().orElse(null);
    }

    static List<Suggestion> read(String text) {
        var found = new ArrayList<Suggestion>();
        for (var raw : text.split("\\R")) {
            var line = raw.strip();
            // A very long line is not a form field, and keeps the patterns from working hard.
            if (line.isEmpty() || line.length() > 300) continue;
            dates(found, line);
            first(found, TOTAL, line, "total", m -> (m.group(1).toUpperCase(Locale.ROOT).startsWith("RS")
                    ? "LKR" : m.group(1).toUpperCase(Locale.ROOT)) + " " + new BigDecimal(m.group(2).replace(",", "")));
            first(found, NUMBER, line, "invoiceNumber", m -> m.group(1));
            first(found, SERIAL, line, "serialNumber", m -> m.group(1));
            first(found, WARRANTY, line, "warrantyMonths", m -> {
                var count = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(3));
                var unit = (m.group(2) != null ? m.group(2) : m.group(4)).toLowerCase(Locale.ROOT);
                return String.valueOf(unit.equals("year") ? count * 12 : count);
            });
        }
        return found;
    }

    private static void first(List<Suggestion> found, Pattern pattern, String line, String field,
            java.util.function.Function<Matcher, String> value) {
        if (found.stream().anyMatch(s -> s.field().equals(field))) return;
        var match = pattern.matcher(line);
        if (match.find()) found.add(new Suggestion(field, value.apply(match), line));
    }

    /** Dates written with slashes or dots are read day first. */
    private static void dates(List<Suggestion> found, String line) {
        var iso = ISO_DATE.matcher(line);
        while (iso.find()) date(found, line, iso.group(1), iso.group(2), iso.group(3));
        var local = DAY_FIRST.matcher(line);
        while (local.find()) date(found, line, local.group(3), local.group(2), local.group(1));
    }

    private static void date(List<Suggestion> found, String line, String year, String month, String day) {
        try {
            var value = LocalDate.of(Integer.parseInt(year), Integer.parseInt(month), Integer.parseInt(day)).toString();
            if (found.size() < 40 && found.stream().noneMatch(s -> s.value().equals(value))) {
                found.add(new Suggestion("date", value, line));
            }
        } catch (DateTimeException e) {
            // Not a real date.
        }
    }
}
