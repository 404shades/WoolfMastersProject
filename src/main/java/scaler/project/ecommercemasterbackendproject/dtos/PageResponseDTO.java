package scaler.project.ecommercemasterbackendproject.dtos;

import org.springframework.data.domain.Page;

import java.util.List;

// our own page shape instead of OOB Java Spring Page, so the json doesn't change with Spring versions
// and only shows what a client needs to page through results
public record PageResponseDTO<T>(List<T> items,
                                 int page,
                                 int size,
                                 long totalItems,
                                 int totalPages,
                                 boolean hasNext) {

    public static <T> PageResponseDTO<T> from(Page<T> page) {
        return new PageResponseDTO<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.hasNext());
    }
}
