package com.assetcare.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

public record PageView<T>(List<T> items, int page, int size, long total) {
    public static <S, T> PageView<T> of(Page<S> source, Function<S, T> map) {
        return new PageView<>(source.getContent().stream().map(map).toList(), source.getNumber(),
                source.getSize(), source.getTotalElements());
    }
}
