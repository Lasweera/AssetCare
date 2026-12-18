package com.assetcare.document;

import com.assetcare.common.AppProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** A directory on this machine. Set app.s3.endpoint to use an object store instead. */
@Component
@ConditionalOnExpression("'${app.s3.endpoint:}'.isBlank()")
class LocalFileStorage implements FileStorage {
    private final Path root;

    LocalFileStorage(AppProperties properties) {
        root = Path.of(properties.storageDir()).toAbsolutePath().normalize();
    }

    @Override
    public void save(String key, byte[] content) {
        try {
            Files.createDirectories(root);
            Files.write(path(key), content, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Resource load(String key) {
        return new FileSystemResource(path(key));
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(path(key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path path(String key) {
        var path = root.resolve(key).normalize();
        if (!path.getParent().equals(root)) throw new IllegalArgumentException("Invalid storage key");
        return path;
    }
}
