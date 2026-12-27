package ru.habr.hibernate.example.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Data returned by a parser before it is converted to Hibernate entities. */
public record ParsedPublicationDto(
        String title,
        LocalDateTime publishedAt,
        Integer readingTime,
        Integer viewsCount,
        String previewText,
        String imageUrl,
        String fullTextUrl,
        ParsedAuthorDto author,
        List<ParsedCategoryDto> categories,
        List<ParsedCommentDto> comments
) {

    public ParsedPublicationDto {
        categories = categories == null ? List.of() : List.copyOf(categories);
        comments = comments == null ? List.of() : List.copyOf(comments);
    }

    public record ParsedAuthorDto(
            String nickname,
            String name,
            BigDecimal rating,
            Integer followersCount
    ) {
    }

    public record ParsedCategoryDto(
            String slug,
            String title
    ) {
    }

    public record ParsedCommentDto(
            String externalId,
            String authorName,
            LocalDateTime publishedAt,
            Integer score,
            String text
    ) {
    }
}
