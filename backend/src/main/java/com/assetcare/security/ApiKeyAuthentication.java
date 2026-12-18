package com.assetcare.security;

import java.util.Optional;

/** Lets another module say who an API key stands for, and whether it may make this request. */
public interface ApiKeyAuthentication {
    String PREFIX = "ak_";

    Optional<AuthUser> authenticate(String key, String method, String path);
}
