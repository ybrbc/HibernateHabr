package ru.habr.hibernate.example.parser;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class MockHabrParserTest {

    @Test
    void returnsArticlesWithSharedAuthorAndCategories() {
        MockHabrParser parser = new MockHabrParser();

        var articles = parser.parseArticles();

        assertEquals(2, articles.size());
        assertEquals(
                articles.get(0).author().nickname(),
                articles.get(1).author().nickname()
        );
        assertEquals("java", articles.get(0).categories().getFirst().slug());
        assertEquals("java", articles.get(1).categories().getFirst().slug());
        assertEquals(1, articles.getFirst().comments().size());
    }

    @Test
    void changesViewsBetweenRunsForUpdateTesting() {
        MockHabrParser parser = new MockHabrParser();

        int firstViews = parser.parseArticles().getFirst().viewsCount();
        int secondViews = parser.parseArticles().getFirst().viewsCount();

        assertNotEquals(firstViews, secondViews);
    }
}
