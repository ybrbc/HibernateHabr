package ru.habr.hibernate.example.app;

import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import ru.habr.hibernate.example.parser.HabrApiParser;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.parser.MockHabrParser;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HabrApplicationTest {

    @Test
    void createsMockParserWhenSelected() {
        HabrParser parser = HabrApplication.createParser("mock");

        assertInstanceOf(MockHabrParser.class, parser);
    }

    @Test
    void createsApiParserWhenSelected() {
        HabrParser parser = HabrApplication.createParser("api");

        assertInstanceOf(HabrApiParser.class, parser);
    }

    @Test
    void rejectsUnknownOrNullParserType() {
        assertThrows(IllegalArgumentException.class, () -> HabrApplication.createParser("unknown"));
        assertThrows(IllegalArgumentException.class, () -> HabrApplication.createParser(null));
    }

    @Test
    void usesApiParserByDefaultWhenParserPropertyIsMissing() {
        String previousValue = System.getProperty("habr.parser");
        try {
            System.clearProperty("habr.parser");
            assertInstanceOf(HabrApiParser.class, HabrApplication.createParser());
        } finally {
            restoreProperty("habr.parser", previousValue);
        }
    }

    @Test
    void usesParserSelectedBySystemProperty() {
        String previousValue = System.getProperty("habr.parser");
        try {
            System.setProperty("habr.parser", "mock");
            assertInstanceOf(MockHabrParser.class, HabrApplication.createParser());
        } finally {
            restoreProperty("habr.parser", previousValue);
        }
    }

    private static void restoreProperty(String name, String previousValue) {
        if (previousValue == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, previousValue);
        }
    }

    @Test
    void detectsH2AndPostgreSqlConfigurations() {
        Configuration h2 = new Configuration();
        h2.setProperty("hibernate.connection.url", "jdbc:h2:mem:test");
        Configuration postgreSql = new Configuration();
        postgreSql.setProperty("hibernate.connection.driver_class", "org.postgresql.Driver");
        postgreSql.setProperty("hibernate.connection.url", "jdbc:postgresql://localhost/habrdb");

        assertTrue(HabrApplication.isH2Configuration(h2));
        assertFalse(HabrApplication.isH2Configuration(postgreSql));
    }
}
