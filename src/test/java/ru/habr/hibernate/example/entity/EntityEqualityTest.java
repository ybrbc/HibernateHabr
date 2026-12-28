package ru.habr.hibernate.example.entity;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityEqualityTest {

    @Test
    void authorUsesStableIdEqualityAndHashCode() {
        verifyEqualityContract(Author::new, Author::setId, new Category());
    }

    @Test
    void categoryUsesStableIdEqualityAndHashCode() {
        verifyEqualityContract(Category::new, Category::setId, new Author());
    }

    @Test
    void publicationUsesStableIdEqualityAndHashCode() {
        verifyEqualityContract(Publication::new, Publication::setId, new Comment());
    }

    @Test
    void infoUsesStableIdEqualityAndHashCode() {
        verifyEqualityContract(Info::new, Info::setId, new Publication());
    }

    @Test
    void commentUsesStableIdEqualityAndHashCode() {
        verifyEqualityContract(Comment::new, Comment::setId, new Info());
    }

    private static <T> void verifyEqualityContract(
            Supplier<T> factory,
            BiConsumer<T, Long> setId,
            Object differentType
    ) {
        T first = factory.get();
        T second = factory.get();
        T differentId = factory.get();

        assertEquals(first, first);
        assertNotEquals(first, second, "Transient entities without IDs must not be equal");
        assertFalse(first.equals(differentType));

        int originalHashCode = first.hashCode();
        HashSet<T> entities = new HashSet<>();
        entities.add(first);

        setId.accept(first, 10L);
        setId.accept(second, 10L);
        setId.accept(differentId, 20L);

        assertEquals(first, second);
        assertNotEquals(first, differentId);
        assertEquals(originalHashCode, first.hashCode());
        assertTrue(entities.contains(first), "Changing generated ID must not break HashSet lookup");
        assertEquals(1, entities.size());
    }
}
