package ru.habr.hibernate.example.mapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Publication;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class PublicationMapperTest {

    private PublicationMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new PublicationMapper();
    }

    @Test
    void toPublicationEntityCreatesBothSidesOfRelationships() {
        var authorDto = new ParsedPublicationDto.ParsedAuthorDto(
                "author", "Author Name", new BigDecimal("4.75"), 120
        );
        var dto = new ParsedPublicationDto(
                "Hibernate introduction",
                LocalDateTime.of(2026, 1, 10, 12, 0),
                7,
                1500,
                "Preview",
                "https://example.com/image.png",
                "https://habr.com/articles/123/",
                authorDto,
                java.util.List.of(new ParsedPublicationDto.ParsedCategoryDto("java", "Java")),
                java.util.List.of(new ParsedPublicationDto.ParsedCommentDto(
                        "comment-1", "Reader", LocalDateTime.of(2026, 1, 10, 13, 0), 1, "Good article"
                ))
        );

        Author author = mapper.toAuthorEntity(authorDto);
        assertEquals(new BigDecimal("4.75"), author.getRating());
        assertEquals(120, author.getFollowersCount());
        Category category = mapper.toCategoryEntity(dto.categories().getFirst());
        Publication publication = mapper.toPublicationEntity(dto, author, Set.of(category));

        assertEquals("Hibernate introduction", publication.getTitle());
        assertSame(author, publication.getAuthor());
        assertSame(publication, author.getPublications().getFirst());
        assertSame(publication, publication.getInfo().getPublication());
        assertEquals(dto.fullTextUrl(), publication.getInfo().getFullTextUrl());
        assertEquals(1, publication.getCategories().size());
        assertSame(publication, category.getPublications().iterator().next());
        assertEquals(1, publication.getComments().size());
        assertSame(publication, publication.getComments().getFirst().getPublication());
    }

    @Test
    void updateAuthorPreservesMetricsWhenProfileWasNotLoaded() {
        Author author = new Author();
        author.setNickname("author");
        author.setName("Old name");
        author.setRating(new BigDecimal("111.10"));
        author.setFollowersCount(14);

        mapper.updateAuthorEntity(author, new ParsedPublicationDto.ParsedAuthorDto(
                "author", "New name", null, null, false
        ));

        assertEquals("New name", author.getName());
        assertEquals(new BigDecimal("111.10"), author.getRating());
        assertEquals(14, author.getFollowersCount());
    }

    @Test
    void updateAuthorCanClearMetricsWhenLoadedProfileExplicitlyReturnsNull() {
        Author author = new Author();
        author.setRating(new BigDecimal("111.10"));
        author.setFollowersCount(14);

        mapper.updateAuthorEntity(author, new ParsedPublicationDto.ParsedAuthorDto(
                "author", "Author", null, null, true
        ));

        assertNull(author.getRating());
        assertNull(author.getFollowersCount());
    }

    @Test
    void updatePublicationPreservesCommentsWhenTheyWereNotLoaded() {
        Author author = new Author();
        author.setNickname("author");
        author.setName("Author");
        var authorDto = new ParsedPublicationDto.ParsedAuthorDto("author", "Author", null, null);
        var initialDto = new ParsedPublicationDto(
                "Article", null, 5, 10, "Preview", null, "https://habr.com/articles/1/",
                authorDto, java.util.List.of(), java.util.List.of(new ParsedPublicationDto.ParsedCommentDto(
                        "comment-1", "Reader", null, 1, "Saved comment"
                ))
        );
        Publication publication = mapper.toPublicationEntity(initialDto, author, Set.of());

        var updateDto = new ParsedPublicationDto(
                "Updated article", null, 5, 20, "Updated preview", null,
                "https://habr.com/articles/1/", new ParsedPublicationDto.ParsedAuthorDto(
                        "author", "Author", null, null, false
                ), java.util.List.of(), java.util.List.of(), false
        );
        mapper.updatePublicationEntity(publication, updateDto, author, Set.of());

        assertEquals("Updated article", publication.getTitle());
        assertEquals(1, publication.getComments().size());
        assertEquals("Saved comment", publication.getComments().getFirst().getText());
    }

    @Test
    void updatePublicationEntityPreservesIdAndUpdatesFields() {
        var authorDto = new ParsedPublicationDto.ParsedAuthorDto(
                "new-author", "New Name", new BigDecimal("4.90"), 200
        );
        var dto = new ParsedPublicationDto(
                "Updated title",
                LocalDateTime.of(2026, 2, 1, 10, 0),
                9,
                2500,
                "Updated preview",
                null,
                "https://habr.com/articles/123/",
                authorDto,
                java.util.List.of(new ParsedPublicationDto.ParsedCategoryDto("backend", "Backend")),
                java.util.List.of()
        );

        Publication publication = mapper.toPublicationEntity(
                new ParsedPublicationDto(
                        "Old title", null, 3, 10, "Old preview", null,
                        "https://habr.com/articles/123/", authorDto,
                        java.util.List.of(new ParsedPublicationDto.ParsedCategoryDto("java", "Java")),
                        java.util.List.of()
                ),
                mapper.toAuthorEntity(authorDto),
                Set.of(mapper.toCategoryEntity(new ParsedPublicationDto.ParsedCategoryDto("java", "Java")))
        );
        publication.setId(42L);
        Category newCategory = mapper.toCategoryEntity(dto.categories().getFirst());
        Author newAuthor = mapper.toAuthorEntity(authorDto);

        mapper.updatePublicationEntity(publication, dto, newAuthor, Set.of(newCategory));

        assertEquals(42L, publication.getId());
        assertEquals("Updated title", publication.getTitle());
        assertEquals(2500, publication.getViewsCount());
        assertSame(newAuthor, publication.getAuthor());
        assertEquals("https://habr.com/articles/123/", publication.getInfo().getFullTextUrl());
        assertEquals(1, publication.getCategories().size());
        assertEquals("backend", publication.getCategories().iterator().next().getSlug());
        assertNotNull(publication.getInfo());
    }
}
