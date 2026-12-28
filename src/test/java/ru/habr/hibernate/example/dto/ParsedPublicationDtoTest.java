package ru.habr.hibernate.example.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParsedPublicationDtoTest {

    @Test
    void normalizesNullCollectionsToImmutableEmptyLists() {
        ParsedPublicationDto dto = new ParsedPublicationDto(
                "Article", null, null, null, null, null, "https://example.test/article",
                null, null, null, false
        );

        assertTrue(dto.categories().isEmpty());
        assertTrue(dto.comments().isEmpty());
        assertFalse(dto.commentsLoaded());
    }

    @Test
    void legacyConstructorTreatsSuppliedCommentListAsCompleteSnapshot() {
        ParsedPublicationDto dto = new ParsedPublicationDto(
                "Article", null, null, null, null, null, "https://example.test/article",
                null, java.util.List.of(), java.util.List.of()
        );

        assertTrue(dto.commentsLoaded());
        assertEquals(0, dto.comments().size());
    }
}
