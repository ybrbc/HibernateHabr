package ru.habr.hibernate.example.integration;

import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Comment;
import ru.habr.hibernate.example.entity.Info;
import ru.habr.hibernate.example.entity.Publication;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Runs only when the CI PostgreSQL service (or a dedicated local test DB) is configured. */
@EnabledIfEnvironmentVariable(named = "HABR_POSTGRES_URL", matches = "jdbc:postgresql://.+")
class PostgreSqlPersistenceTest {

    @Test
    void persistsAndLoadsPublicationGraphOnPostgreSql() {
        Configuration configuration = new Configuration()
                .configure("hibernate-postgresql.cfg.xml")
                .setProperty("hibernate.connection.url", System.getenv("HABR_POSTGRES_URL"))
                .setProperty("hibernate.connection.username", environmentOrDefault("HABR_POSTGRES_USERNAME", "habr"))
                .setProperty("hibernate.connection.password", environmentOrDefault("HABR_POSTGRES_PASSWORD", "habr"))
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");

        try (SessionFactory sessionFactory = configuration.buildSessionFactory()) {
            Long publicationId;
            try (var session = sessionFactory.openSession()) {
                Transaction transaction = session.beginTransaction();
                Author author = new Author();
                author.setNickname("postgres-test-author");
                author.setName("PostgreSQL Test Author");
                author.setRating(new BigDecimal("111.10"));
                author.setFollowersCount(14);
                session.persist(author);

                Category category = new Category();
                category.setSlug("postgres-test");
                category.setTitle("PostgreSQL Test");
                session.persist(category);

                Publication publication = new Publication();
                publication.setTitle("PostgreSQL persistence test");
                publication.setPublishedAt(LocalDateTime.of(2026, 12, 29, 10, 0));
                publication.setReadingTime(5);
                publication.setViewsCount(100);
                publication.setAuthor(author);

                Info info = new Info();
                info.setFullTextUrl("https://example.test/postgresql-persistence-test");
                publication.setInfo(info);
                publication.addCategory(category);

                Comment comment = new Comment();
                comment.setExternalId("postgres-test-comment");
                comment.setAuthorName("Reader");
                comment.setText("PostgreSQL comment");
                publication.addComment(comment);
                session.persist(publication);

                transaction.commit();
                publicationId = publication.getId();
            }

            try (var session = sessionFactory.openSession()) {
                Publication stored = session.find(Publication.class, publicationId);
                assertNotNull(stored);
                assertEquals("PostgreSQL persistence test", stored.getTitle());
                assertEquals(new BigDecimal("111.10"), stored.getAuthor().getRating());
                assertEquals(14, stored.getAuthor().getFollowersCount());
                assertEquals(1, stored.getCategories().size());
                assertEquals(1, stored.getComments().size());
                assertEquals("PostgreSQL comment", stored.getComments().getFirst().getText());
                assertNotNull(stored.getInfo().getFullTextUrl());
            }
        }
    }

    private static String environmentOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
