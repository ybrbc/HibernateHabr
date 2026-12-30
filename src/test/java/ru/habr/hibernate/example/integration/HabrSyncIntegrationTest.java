package ru.habr.hibernate.example.integration;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Publication;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.repository.AuthorRepository;
import ru.habr.hibernate.example.repository.CategoryRepository;
import ru.habr.hibernate.example.repository.PublicationRepository;
import ru.habr.hibernate.example.service.HabrSyncService;

import java.math.BigDecimal;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HabrSyncIntegrationTest {

    private static SessionFactory sessionFactory;
    private static AuthorRepository authorRepository;
    private static CategoryRepository categoryRepository;
    private static PublicationRepository publicationRepository;
    private static PublicationMapper mapper;
    private static HabrSyncService syncService;

    @BeforeAll
    static void setUpDatabase() {
        sessionFactory = new Configuration()
                .configure("hibernate-test.cfg.xml")
                .buildSessionFactory();
        authorRepository = new AuthorRepository(sessionFactory);
        categoryRepository = new CategoryRepository(sessionFactory);
        publicationRepository = new PublicationRepository(sessionFactory);
        mapper = new PublicationMapper();
        syncService = new HabrSyncService(
                sessionFactory,
                authorRepository,
                categoryRepository,
                publicationRepository,
                mapper
        );
    }

    @AfterAll
    static void closeDatabase() {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
    }

    @BeforeEach
    void clearDatabase() {
        inTransaction(session -> {
            session.doWork(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("DELETE FROM comments");
                    statement.executeUpdate("DELETE FROM publication_categories");
                    statement.executeUpdate("DELETE FROM infos");
                    statement.executeUpdate("DELETE FROM publications");
                    statement.executeUpdate("DELETE FROM authors");
                    statement.executeUpdate("DELETE FROM categories");
                }
            });
            return null;
        });
    }

    @Test
    void insertStoresArticlesWithoutDuplicatingAuthorsAndCategories() {
        ParsedPublicationDto first = article(
                "First article", "https://habr.com/articles/1/", 100,
                "shared-author", "java", "Java"
        );
        ParsedPublicationDto second = article(
                "Second article", "https://habr.com/articles/2/", 200,
                "shared-author", "java", "Java"
        );

        syncService.saveOrUpdateArticles(List.of(first, second));

        assertEquals(2L, count("Publication"));
        assertEquals(1L, count("Author"));
        assertEquals(1L, count("Category"));
        assertEquals(2L, count("Info"));
        assertEquals(2L, count("Comment"));

        Author storedAuthor = inTransaction(session -> authorRepository
                .findByNickname("shared-author")
                .orElseThrow());
        assertEquals(new BigDecimal("4.50"), storedAuthor.getRating());
        assertEquals(100, storedAuthor.getFollowersCount());
    }

    @Test
    void repeatedSynchronizationUpdatesExistingArticleInsteadOfInsertingDuplicates() {
        ParsedPublicationDto first = article(
                "Initial title", "https://habr.com/articles/10/", 100,
                "stable-author", "java", "Java"
        );
        ParsedPublicationDto updated = new ParsedPublicationDto(
                "Updated title",
                LocalDateTime.of(2026, 2, 1, 10, 0),
                9,
                999,
                "Updated preview",
                "https://example.com/new.png",
                "https://habr.com/articles/10/",
                new ParsedPublicationDto.ParsedAuthorDto(
                        "stable-author", "Updated Author", new BigDecimal("4.90"), 500
                ),
                List.of(new ParsedPublicationDto.ParsedCategoryDto("backend", "Backend")),
                List.of(new ParsedPublicationDto.ParsedCommentDto(
                        "comment-Initial-title", "Reader", LocalDateTime.of(2026, 2, 1, 11, 0), 2, "Updated comment"
                ))
        );

        syncService.saveOrUpdateArticles(List.of(first));
        Long originalCommentId = inTransaction(session -> publicationRepository
                .findByFullTextUrl("https://habr.com/articles/10/")
                .orElseThrow()
                .getComments()
                .getFirst()
                .getId());

        syncService.saveOrUpdateArticles(List.of(updated));

        assertEquals(1L, count("Publication"));
        assertEquals(1L, count("Author"));
        assertEquals(2L, count("Category"));
        assertEquals(1L, count("Info"));
        assertEquals(1L, count("Comment"));

        Publication stored = inTransaction(session -> publicationRepository
                .findAllWithDetails()
                .getFirst());
        assertEquals("Updated title", stored.getTitle());
        assertEquals(999, stored.getViewsCount());
        assertEquals("Updated Author", stored.getAuthor().getName());
        assertEquals(new BigDecimal("4.90"), stored.getAuthor().getRating());
        assertEquals(500, stored.getAuthor().getFollowersCount());
        assertEquals("backend", stored.getCategories().iterator().next().getSlug());
        assertEquals("Updated comment", stored.getComments().getFirst().getText());
        assertEquals(originalCommentId, stored.getComments().getFirst().getId());
    }

    @Test
    void preservesProfileMetricsAndCommentsWhenSupplementaryEndpointsFail() {
        ParsedPublicationDto initial = article(
                "Initial article", "https://habr.com/articles/preserve/", 100,
                "stable-author", "java", "Java"
        );
        syncService.saveOrUpdateArticles(List.of(initial));

        ParsedPublicationDto updateWithoutSupplementaryData = new ParsedPublicationDto(
                "Updated article",
                LocalDateTime.of(2026, 3, 1, 10, 0),
                8,
                200,
                "Updated preview",
                null,
                "https://habr.com/articles/preserve/",
                new ParsedPublicationDto.ParsedAuthorDto(
                        "stable-author", "Updated Author", null, null, false
                ),
                List.of(new ParsedPublicationDto.ParsedCategoryDto("java", "Java")),
                List.of(),
                false
        );

        syncService.saveOrUpdateArticles(List.of(updateWithoutSupplementaryData));

        Publication stored = inTransaction(session -> publicationRepository
                .findByFullTextUrl("https://habr.com/articles/preserve/")
                .orElseThrow());
        assertEquals("Updated article", stored.getTitle());
        assertEquals("Updated Author", stored.getAuthor().getName());
        assertEquals(new BigDecimal("4.50"), stored.getAuthor().getRating());
        assertEquals(100, stored.getAuthor().getFollowersCount());
        assertEquals(1, stored.getComments().size());
        assertEquals("Comment text", stored.getComments().getFirst().getText());
        assertEquals(1L, count("Comment"));
    }

    @Test
    void removesOldCommentsWhenSuccessfullyLoadedCommentListIsEmpty() {
        ParsedPublicationDto initial = article(
                "Article with comment", "https://habr.com/articles/empty-comments/", 100,
                "comment-author", "java", "Java"
        );
        syncService.saveOrUpdateArticles(List.of(initial));
        assertEquals(1L, count("Comment"));

        ParsedPublicationDto noComments = new ParsedPublicationDto(
                "Article without comments", LocalDateTime.of(2026, 3, 2, 10, 0),
                6, 120, "Updated preview", null,
                "https://habr.com/articles/empty-comments/",
                new ParsedPublicationDto.ParsedAuthorDto(
                        "comment-author", "Author", new BigDecimal("4.50"), 100
                ),
                List.of(new ParsedPublicationDto.ParsedCategoryDto("java", "Java")),
                List.of(),
                true
        );
        syncService.saveOrUpdateArticles(List.of(noComments));

        assertEquals(0L, count("Comment"));
    }

    @Test
    void failedArticleIsRolledBackAndDoesNotStopTheRestOfTheBatch() {
        ParsedPublicationDto invalid = new ParsedPublicationDto(
                "Invalid article",
                LocalDateTime.now(),
                5,
                10,
                "Preview",
                null,
                "https://habr.com/articles/invalid/",
                new ParsedPublicationDto.ParsedAuthorDto(
                        "rollback-author", "Rollback Author", new BigDecimal("4.5"), 10
                ),
                List.of(new ParsedPublicationDto.ParsedCategoryDto("invalid-category", null)),
                List.of()
        );
        ParsedPublicationDto missingAuthor = new ParsedPublicationDto(
                "Missing author",
                LocalDateTime.now(),
                5,
                10,
                "Preview",
                null,
                "https://habr.com/articles/missing-author/",
                null,
                List.of(),
                List.of()
        );
        ParsedPublicationDto valid = article(
                "Valid after failures", "https://habr.com/articles/valid/", 20,
                "valid-author", "java", "Java"
        );

        syncService.saveOrUpdateArticles(java.util.Arrays.asList(invalid, null, missingAuthor, valid));

        assertEquals(1L, count("Publication"));
        assertEquals(1L, count("Author"));
        assertEquals(1L, count("Category"));
        assertEquals(1L, count("Info"));
        assertEquals(1L, count("Comment"));
        boolean validArticleFound = inTransaction(session -> publicationRepository
                .findByFullTextUrl("https://habr.com/articles/valid/")
                .isPresent());
        boolean invalidArticleMissing = inTransaction(session -> publicationRepository
                .findByFullTextUrl("https://habr.com/articles/invalid/")
                .isEmpty());
        assertTrue(validArticleFound);
        assertTrue(invalidArticleMissing);
    }

    @Test
    void publicationRemainsInHashSetAfterGeneratedIdIsAssigned() {
        var authorDto = new ParsedPublicationDto.ParsedAuthorDto(
                "hash-author", "Hash Author", new BigDecimal("4.5"), 10
        );
        Author author = mapper.toAuthorEntity(authorDto);
        Category category = mapper.toCategoryEntity(
                new ParsedPublicationDto.ParsedCategoryDto("hash-category", "Hash category")
        );
        ParsedPublicationDto dto = article(
                "Hash article", "https://habr.com/articles/hash/", 10,
                "hash-author", "hash-category", "Hash category"
        );
        Set<Publication> publications = new HashSet<>();
        Publication publication = inTransaction(session -> {
            authorRepository.save(author);
            categoryRepository.save(category);
            Publication newPublication = mapper.toPublicationEntity(dto, author, Set.of(category));
            publications.add(newPublication);
            publicationRepository.save(newPublication);
            return newPublication;
        });

        assertNotNull(publication.getId());
        assertTrue(publications.contains(publication));
        assertEquals(1, publications.size());
    }

    @Test
    void skipsArticleWithTooLongTitleAndKeepsValidArticle() {
        ParsedPublicationDto tooLongTitle = articleWith(
                "t".repeat(256), // лимит Publication.title = 255
                "author-ok",
                "https://example.com/ok.png",
                "https://habr.com/articles/too-long-title/"
        );
        ParsedPublicationDto valid = articleWith(
                "Valid article",
                "valid-author",
                "https://example.com/valid.png",
                "https://habr.com/articles/valid-1/"
        );

        syncService.saveOrUpdateArticles(List.of(tooLongTitle, valid));

        assertEquals(1L, count("Publication"));
        assertEquals(1L, count("Author"));
        assertEquals(1L, count("Info"));
        assertEquals(1L, count("Category"));
    }

    @Test
    void skipsArticleWithTooLongAuthorNicknameAndKeepsValidArticle() {
        ParsedPublicationDto tooLongNickname = articleWith(
                "Article with long nickname",
                "n".repeat(65), // лимит Author.nickname = 64
                "https://example.com/ok.png",
                "https://habr.com/articles/too-long-nickname/"
        );
        ParsedPublicationDto valid = articleWith(
                "Valid article",
                "valid-author",
                "https://example.com/valid.png",
                "https://habr.com/articles/valid-2/"
        );

        syncService.saveOrUpdateArticles(List.of(tooLongNickname, valid));

        assertEquals(1L, count("Publication"));
        assertEquals(1L, count("Author"));
        assertEquals(1L, count("Info"));
        assertEquals(1L, count("Category"));
    }

    @Test
    void skipsArticleWithTooLongImageUrlAndKeepsValidArticle() {
        ParsedPublicationDto tooLongImageUrl = articleWith(
                "Article with long image url",
                "author-ok",
                "https://example.com/" + "i".repeat(500), // 520 > лимита Info.image_url = 512
                "https://habr.com/articles/too-long-image/"
        );
        ParsedPublicationDto valid = articleWith(
                "Valid article",
                "valid-author",
                "https://example.com/valid.png",
                "https://habr.com/articles/valid-3/"
        );

        syncService.saveOrUpdateArticles(List.of(tooLongImageUrl, valid));

        assertEquals(1L, count("Publication"));
        assertEquals(1L, count("Author"));
        assertEquals(1L, count("Info"));
        assertEquals(1L, count("Category"));
    }

    private static ParsedPublicationDto articleWith(
            String title,
            String nickname,
            String imageUrl,
            String fullTextUrl
    ) {
        return new ParsedPublicationDto(
                title,
                LocalDateTime.of(2026, 1, 10, 12, 0),
                5,
                100,
                "Preview",
                imageUrl,
                fullTextUrl,
                new ParsedPublicationDto.ParsedAuthorDto(
                        nickname, "Author Name", new BigDecimal("4.50"), 100
                ),
                List.of(new ParsedPublicationDto.ParsedCategoryDto("java", "Java")),
                List.of()
        );
    }


    private long count(String entityName) {
        return inTransaction(session -> session
                .createQuery("SELECT COUNT(entity) FROM " + entityName + " entity", Long.class)
                .getSingleResult());
    }

    private static <T> T inTransaction(java.util.function.Function<Session, T> action) {
        Session session = sessionFactory.getCurrentSession();
        Transaction transaction = session.beginTransaction();
        try {
            T result = action.apply(session);
            transaction.commit();
            return result;
        } catch (RuntimeException exception) {
            if (transaction.isActive()) {
                transaction.rollback();
            }
            throw exception;
        }
    }

    private static ParsedPublicationDto article(
            String title,
            String url,
            int views,
            String authorNickname,
            String categorySlug,
            String categoryTitle
    ) {
        return new ParsedPublicationDto(
                title,
                LocalDateTime.of(2026, 1, 10, 12, 0),
                6,
                views,
                "Preview text",
                null,
                url,
                new ParsedPublicationDto.ParsedAuthorDto(
                        authorNickname, "Author", new BigDecimal("4.50"), 100
                ),
                List.of(new ParsedPublicationDto.ParsedCategoryDto(categorySlug, categoryTitle)),
                List.of(new ParsedPublicationDto.ParsedCommentDto(
                        "comment-" + title.replace(' ', '-'),
                        "Reader",
                        LocalDateTime.of(2026, 1, 10, 13, 0),
                        1,
                        "Comment text"
                ))
        );
    }
}
