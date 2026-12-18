package com.assetcare.business;

import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/logo")
class LogoController {
    private record Logo(String mimeType, byte[] content) {}

    private final JdbcClient db;
    private final AccessService access;

    LogoController(JdbcClient db, AccessService access) {
        this.db = db;
        this.access = access;
    }

    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.NO_CONTENT)
    void upload(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestPart("file") MultipartFile file) throws IOException {
        access.require(user.id(), workspaceId, Permission.UPDATE_WORKSPACE);
        if (file.getSize() > 256 * 1024) throw Errors.badRequest("The logo must be under 256 KB");
        var content = file.getBytes();
        db.sql("""
                insert into workspace_logo (workspace_id, mime_type, content) values (?, ?, ?)
                on conflict (workspace_id) do update set mime_type = excluded.mime_type, content = excluded.content""")
                .params(workspaceId, type(content), content).update();
    }

    @GetMapping
    ResponseEntity<byte[]> get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId);
        var logo = db.sql("select mime_type, content from workspace_logo where workspace_id = ?")
                .param(workspaceId).query(Logo.class).optional()
                .orElseThrow(() -> Errors.notFound("No logo"));
        return ResponseEntity.ok().header("Content-Type", logo.mimeType()).body(logo.content());
    }

    @DeleteMapping @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.UPDATE_WORKSPACE);
        db.sql("delete from workspace_logo where workspace_id = ?").param(workspaceId).update();
    }

    /** Decided by the first bytes. SVG is not accepted, as it can carry script. */
    private static String type(byte[] b) {
        if (b.length > 8 && b[0] == (byte) 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length > 3 && b[0] == (byte) 0xFF && b[1] == (byte) 0xD8) return "image/jpeg";
        throw Errors.badRequest("The logo must be a PNG or JPEG picture");
    }
}
