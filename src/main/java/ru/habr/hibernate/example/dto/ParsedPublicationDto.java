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
        List<ParsedCommentDto> comments,
        boolean commentsLoaded
) {

    /**
     * Creates a complete snapshot. The supplied comment list is authoritative, including when empty.
     * Parsers that can fail to load comments should use the canonical constructor and pass false.
     */
    public ParsedPublicationDto(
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
        this(title, publishedAt, readingTime, viewsCount, previewText, imageUrl,
                fullTextUrl, author, categories, comments, true);
    }

    public ParsedPublicationDto {
        categories = categories == null ? List.of() : List.copyOf(categories);
        comments = comments == null ? List.of() : List.copyOf(comments);
    }

    public record ParsedAuthorDto(
            String nickname,
            String name,
            BigDecimal rating,
            Integer followersCount,
            boolean profileLoaded
    ) {

        /** Creates a complete author snapshot, including explicit null metric values. */
        public ParsedAuthorDto(String nickname, String name, BigDecimal rating, Integer followersCount) {
            this(nickname, name, rating, followersCount, true);
        }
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
