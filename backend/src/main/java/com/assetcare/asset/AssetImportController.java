package com.assetcare.asset;

import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Bulk registration from CSV. Either every row is imported or none is. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets/import")
class AssetImportController {
    private static final int MAX_ROWS = 1000;
    private static final List<String> COLUMNS = List.of("name", "description", "category", "brand", "manufacturer",
            "model", "serialnumber", "sku", "status", "condition", "tags", "location", "barcode", "externalproductid");

    record RowError(long row, String message) {}

    record Result(int rows, int imported, List<RowError> errors, List<String> ignoredColumns) {}

    private record Row(long number, AssetDetails details, UUID locationId) {}

    private final AssetService service;
    private final AccessService access;
    private final JdbcClient db;
    private final Validator validator;
    private final TransactionTemplate transaction;

    AssetImportController(AssetService service, AccessService access, JdbcClient db, Validator validator,
            TransactionTemplate transaction) {
        this.service = service;
        this.access = access;
        this.db = db;
        this.validator = validator;
        this.transaction = transaction;
    }

    /** With dryRun, the file is checked and nothing is saved. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Result upload(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestPart("file") MultipartFile file, @RequestParam(defaultValue = "false") boolean dryRun,
            /** Their column names to ours, as "Item=name,Make=brand". */
            @RequestParam(required = false) String mapping) {
        var renamed = mapping(mapping);
        access.require(user.id(), workspaceId, Permission.WRITE_ASSETS);
        var categories = names("""
                select name, id from asset_category where workspace_id is null or workspace_id = ?
                order by workspace_id nulls first""", workspaceId);
        var locations = names("select name, id from location where workspace_id = ? and archived_at is null",
                workspaceId);
        var rows = new ArrayList<Row>();
        var errors = new ArrayList<RowError>();
        var ignored = new ArrayList<String>();
        try (var parser = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true).setTrim(true).get()
                .parse(new StringReader(text(file)))) {
            var headers = new HashMap<String, Integer>();
            for (var header : parser.getHeaderMap().entrySet()) {
                var key = header.getKey().toLowerCase(Locale.ROOT).replace(" ", "");
                key = renamed.getOrDefault(key, key);
                if (COLUMNS.contains(key)) headers.put(key, header.getValue());
                else ignored.add(header.getKey());
            }
            if (!headers.containsKey("name")) throw Errors.badRequest("The file needs a \"name\" column");
            for (var record : parser) {
                if (rows.size() + errors.size() >= MAX_ROWS) {
                    throw Errors.badRequest("Import at most " + MAX_ROWS + " rows at a time");
                }
                var number = record.getRecordNumber() + 1;
                try {
                    rows.add(row(number, record, headers, categories, locations));
                } catch (IllegalArgumentException e) {
                    errors.add(new RowError(number, e.getMessage()));
                }
            }
        } catch (IOException | UncheckedIOException e) {
            throw Errors.badRequest("This is not a readable CSV file");
        }
        if (dryRun || !errors.isEmpty()) return new Result(rows.size() + errors.size(), 0, errors, ignored);
        transaction.executeWithoutResult(status -> rows.forEach(row ->
                service.register(user.id(), workspaceId, row.details()).asset().moveTo(row.locationId())));
        return new Result(rows.size(), rows.size(), errors, ignored);
    }

    private static Map<String, String> mapping(String mapping) {
        var renamed = new HashMap<String, String>();
        if (mapping == null || mapping.isBlank()) return renamed;
        for (var pair : mapping.split(",")) {
            var parts = pair.toLowerCase(Locale.ROOT).replace(" ", "").split("=", 2);
            if (parts.length != 2 || !COLUMNS.contains(parts[1])) {
                throw Errors.badRequest("mapping is TheirColumn=ourColumn, where ours is one of " + COLUMNS);
            }
            renamed.put(parts[0], parts[1]);
        }
        return renamed;
    }

    private Row row(long number, CSVRecord record, Map<String, Integer> headers, Map<String, UUID> categories,
            Map<String, UUID> locations) {
        var values = new HashMap<String, String>();
        headers.forEach((key, index) -> {
            var value = index < record.size() ? record.get(index) : "";
            // Undo the guard our own exports put in front of formula-like text.
            if (value.length() > 1 && value.charAt(0) == '\'' && "=+-@".indexOf(value.charAt(1)) >= 0) {
                value = value.substring(1);
            }
            if (!value.isBlank()) values.put(key, value);
        });
        var tags = values.containsKey("tags")
                ? Arrays.stream(values.get("tags").split(";")).map(String::strip).filter(t -> !t.isEmpty()).toList()
                : null;
        var details = new AssetDetails(values.get("name"), values.get("description"),
                known(categories, values.get("category"), "category"), values.get("brand"),
                values.get("manufacturer"), values.get("model"), values.get("serialnumber"), values.get("sku"),
                value(AssetStatus.class, values.get("status")), value(AssetCondition.class, values.get("condition")),
                tags, null, null, values.get("barcode"), values.get("externalproductid"), null, null, null, null, null);
        var violations = validator.validate(details);
        if (!violations.isEmpty()) {
            var first = violations.iterator().next();
            throw new IllegalArgumentException(first.getPropertyPath() + " " + first.getMessage());
        }
        if (details.status() == AssetStatus.TRANSFERRED) {
            throw new IllegalArgumentException("status cannot be TRANSFERRED");
        }
        return new Row(number, details, known(locations, values.get("location"), "location"));
    }

    private static UUID known(Map<String, UUID> ids, String name, String what) {
        if (name == null) return null;
        var id = ids.get(name.toLowerCase(Locale.ROOT));
        if (id == null) throw new IllegalArgumentException("Unknown " + what + ": " + name);
        return id;
    }

    private static <E extends Enum<E>> E value(Class<E> type, String text) {
        if (text == null) return null;
        try {
            return Enum.valueOf(type, text.toUpperCase(Locale.ROOT).replace(' ', '_'));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown value: " + text);
        }
    }

    private Map<String, UUID> names(String sql, UUID workspaceId) {
        var ids = new HashMap<String, UUID>();
        db.sql(sql).param(workspaceId).query(results -> {
            ids.put(results.getString("name").toLowerCase(Locale.ROOT), results.getObject("id", UUID.class));
        });
        return ids;
    }

    private static String text(MultipartFile file) {
        try {
            var text = new String(file.getBytes(), StandardCharsets.UTF_8);
            // Spreadsheet programs often start UTF-8 files with a byte order mark.
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
