package com.assetcare.document;

import org.springframework.core.io.Resource;

/** Where the (already encrypted) bytes are kept. */
interface RawStorage {
    void save(String key, byte[] content);

    Resource load(String key);

    void delete(String key);
}
