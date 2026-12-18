package com.assetcare.workspace;

import static com.assetcare.workspace.Permission.READ_ASSETS;
import static com.assetcare.workspace.Permission.READ_MEMBERS;
import static com.assetcare.workspace.Permission.WRITE_ASSETS;

import java.util.Set;

public enum MemberRole {
    OWNER(4, Set.of(Permission.values())),
    ADMIN(3, Set.of(Permission.values())),
    MANAGER(2, Set.of(READ_MEMBERS, READ_ASSETS, WRITE_ASSETS)),
    // Staff reach only the assets assigned to them, through /my-assets, which needs membership alone.
    STAFF(1, Set.of()),
    MEMBER(1, Set.of(READ_MEMBERS, READ_ASSETS, WRITE_ASSETS));

    private final int rank;
    private final Set<Permission> permissions;

    MemberRole(int rank, Set<Permission> permissions) {
        this.rank = rank;
        this.permissions = permissions;
    }

    public boolean can(Permission permission) {
        return permissions.contains(permission);
    }

    /** People can only give, change or remove roles below their own. */
    public boolean outranks(MemberRole other) {
        return rank > other.rank;
    }
}
