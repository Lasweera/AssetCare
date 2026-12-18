package com.assetcare.common;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Sinhala and Tamil for messages the server writes, looked up by their English text. A "{}" stands for a part that
 * varies. Anything without a translation stays in English.
 */
@Component
public class Translator {
    private record Template(Pattern pattern, List<String> translated, int literal) {}

    private final Map<String, List<String>> exact;
    private final List<Template> templates = new ArrayList<>();

    Translator() {
        try (var in = new ClassPathResource("translations.json").getInputStream()) {
            exact = new ObjectMapper().readValue(in, new TypeReference<Map<String, List<String>>>() {});
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        exact.forEach((english, translated) -> {
            if (!english.contains("{}")) return;
            var parts = english.split("\\{}", -1);
            var regex = String.join("(.+?)", java.util.Arrays.stream(parts).map(Pattern::quote).toList());
            templates.add(new Template(Pattern.compile(regex), translated, english.length()));
        });
        // The most specific wording wins.
        templates.sort(Comparator.comparingInt(Template::literal).reversed());
    }

    /** @param language "si", "ta" or anything else for English; may be an Accept-Language header. */
    public String translate(String language, String english) {
        if (english == null || language == null) return english;
        var index = language.startsWith("si") ? 0 : language.startsWith("ta") ? 1 : -1;
        return index < 0 ? english : lookup(index, english);
    }

    private String lookup(int index, String english) {
        var found = exact.get(english);
        if (found != null) return found.get(index);
        for (var template : templates) {
            var match = template.pattern().matcher(english);
            if (!match.matches()) continue;
            var parts = template.translated().get(index).split("\\{}", -1);
            var out = new StringBuilder(parts[0]);
            for (var i = 1; i < parts.length; i++) {
                // A captured part may itself be a known phrase, such as a reminder's title.
                out.append(lookup(index, match.group(i))).append(parts[i]);
            }
            return out.toString();
        }
        return english;
    }
}
