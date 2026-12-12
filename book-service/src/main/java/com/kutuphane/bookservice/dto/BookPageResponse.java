package com.kutuphane.bookservice.dto;

import com.kutuphane.bookservice.entity.Book;
import org.springframework.data.domain.Page;

import java.util.List;

// Arama/sayfalama sonuçlarını Redis'te JSON olarak önbelleklemek için yalın sayfa DTO'su.
public record BookPageResponse(
        List<BookResponse> items,
        long totalElements,
        int totalPages
) {
    public static BookPageResponse from(Page<Book> page) {
        List<BookResponse> items = page.getContent().stream()
                .map(BookResponse::from)
                .toList();
        return new BookPageResponse(items, page.getTotalElements(), page.getTotalPages());
    }
}
