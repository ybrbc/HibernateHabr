package ru.habr.hibernate.example.repository;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.habr.hibernate.example.entity.Author;

import java.sql.Statement;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BaseRepositoryIntegrationTest {

    private static SessionFactory sessionFactory;
    private static AuthorRepository repository;

    @BeforeAll
    static void setUpDatabase() {
        sessionFactory = new Configuration()
                .configure("hibernate-test.cfg.xml")
                .buildSessionFactory();
        repository = new AuthorRepository(sessionFactory);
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
                    statement.executeUpdate("DELETE FROM authors");
                }
            });
            return null;
        });
    }

    @Test
    void savesFindsAndListsEntities() {
        Long id = inTransaction(session -> {
            Author author = newAuthor("repo-author", "Repository Author");
            repository.save(author);
            return author.getId();
        });

        assertTrue(id > 0);
        boolean found = inTransaction(session -> repository.findById(id).isPresent());
        boolean missing = inTransaction(session -> repository.findById(-1L).isPresent());
        int allCount = inTransaction(session -> Integer.valueOf(repository.findAll().size()));
        assertTrue(found);
        assertFalse(missing);
        assertEquals(1, allCount);
    }

    @Test
    void mergesDetachedEntityOnUpdate() {
        Long id = inTransaction(session -> {
            Author author = newAuthor("before", "Before update");
            repository.save(author);
            return author.getId();
        });
        Author detached = new Author();
        detached.setId(id);
        detached.setNickname("after");
        detached.setName("After update");

        inTransaction(session -> repository.update(detached));

        Author stored = inTransaction(session -> repository.findById(id).orElseThrow());
        assertEquals("after", stored.getNickname());
        assertEquals("After update", stored.getName());
    }

    @Test
    void deletesBothManagedAndDetachedEntities() {
        Long managedId = inTransaction(session -> {
            Author author = newAuthor("managed", "Managed");
            repository.save(author);
            return author.getId();
        });
        inTransaction(session -> {
            repository.delete(repository.findById(managedId).orElseThrow());
            return null;
        });
        boolean managedStillExists = inTransaction(
                session -> repository.findById(managedId).isPresent());
        assertFalse(managedStillExists);

        Long detachedId = inTransaction(session -> {
            Author author = newAuthor("detached", "Detached");
            repository.save(author);
            return author.getId();
        });
        Author detached = new Author();
        detached.setId(detachedId);
        detached.setNickname("detached");
        detached.setName("Detached");

        inTransaction(session -> {
            repository.delete(detached);
            return null;
        });

        boolean detachedStillExists = inTransaction(
                session -> repository.findById(detachedId).isPresent());
        int remainingCount = inTransaction(
                session -> Integer.valueOf(repository.findAll().size()));
        assertFalse(detachedStillExists);
        assertEquals(0, remainingCount);
    }

    private static Author newAuthor(String nickname, String name) {
        Author author = new Author();
        author.setNickname(nickname);
        author.setName(name);
        return author;
    }

    private static <T> T inTransaction(Function<Session, T> action) {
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
}
