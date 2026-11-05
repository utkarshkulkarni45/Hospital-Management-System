package com.utkarsh.hms.common;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.function.Function;

public record PageResponse<T>(
        java.util.List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isLast());
    }

    public static <T> PageResponse<T> of(Pageable pageable, java.util.List<T> content) {
        int total = content.size();
        int size = Math.max(pageable.getPageSize(), 1);
        return new PageResponse<>(content, pageable.getPageNumber(), size, total,
                (int) Math.ceil((double) total / size), true);
    }
}
