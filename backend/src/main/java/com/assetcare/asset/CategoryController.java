package com.assetcare.asset;

import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/categories")
class CategoryController {
    record CategoryRequest(@NotBlank @Size(max = 80) String name, UUID parentId) {
        CategoryRequest { name = Text.clean(name); }
    }

    record CategoryView(UUID id, UUID parentId, String name, boolean custom) {
        static CategoryView of(AssetCategory c) {
            return new CategoryView(c.getId(), c.getParentId(), c.getName(), c.getWorkspaceId() != null);
        }
    }

    private final AssetCategoryRepository categories;
    private final AccessService access;

    CategoryController(AssetCategoryRepository categories, AccessService access) {
        this.categories = categories;
        this.access = access;
    }

    @GetMapping
    List<CategoryView> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return categories.findVisible(workspaceId).stream().map(CategoryView::of).toList();
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    CategoryView create(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody CategoryRequest body) {
        access.require(user.id(), workspaceId, Permission.WRITE_ASSETS);
        if (body.parentId() != null) {
            var parent = categories.findVisibleById(body.parentId(), workspaceId)
                    .orElseThrow(() -> Errors.badRequest("Unknown parent category"));
            if (parent.getParentId() != null) throw Errors.badRequest("Subcategories cannot be nested further");
        }
        // A duplicate name hits the unique index and becomes 409.
        return CategoryView.of(categories.saveAndFlush(new AssetCategory(workspaceId, body.parentId(), body.name())));
    }
}
