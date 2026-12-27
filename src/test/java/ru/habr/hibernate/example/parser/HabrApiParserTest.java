package ru.habr.hibernate.example.parser;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HabrApiParserTest {

    private HttpServer server;
    private HabrApiParser parser;
    private boolean commentsFail;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/kek/v2/articles/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String response;
            if (path.endsWith("/comments/")) {
                if (commentsFail) {
                    exchange.sendResponseHeaders(503, -1);
                    exchange.close();
                    return;
                }
                response = path.contains("/123/")
                        ? fixture("comments-123.json")
                        : fixture("comments-456.json");
            } else if (exchange.getRequestURI().getRawQuery().contains("page=1")) {
                response = fixture("articles-page-1.json");
            } else if (exchange.getRequestURI().getRawQuery().contains("page=2")) {
                response = fixture("articles-page-2.json");
            } else {
                response = "{}";
            }
            byte[] body = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        parser = new HabrApiParser(
                HttpClient.newHttpClient(),
                new com.fasterxml.jackson.databind.ObjectMapper(),
                "http://127.0.0.1:" + server.getAddress().getPort() + "/kek/v2/articles",
                1,
                2,
                20,
                true,
                Duration.ZERO
        );
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void parsesPagesAndMapsArticleFieldsAndFirstLevelComments() {
        var articles = parser.parseArticles();

        assertEquals(2, articles.size());
        var first = articles.getFirst();
        assertEquals("Hibernate и Java: тестирование", first.title());
        assertEquals("java_dev", first.author().nickname());
        assertEquals("Иван Иванов", first.author().name());
        assertEquals(12500, first.viewsCount());
        assertEquals(8, first.readingTime());
        assertEquals("Краткое описание.", first.previewText());
        assertEquals("java", first.categories().getFirst().slug());
        assertEquals("https://habr.com/ru/articles/123/", first.fullTextUrl());
        assertEquals(1, first.comments().size());
        assertEquals("100", first.comments().getFirst().externalId());
        assertEquals("Полезная статья!", first.comments().getFirst().text());
        assertTrue(first.comments().stream().noneMatch(comment -> comment.externalId().equals("101")));
        assertEquals(0, articles.get(1).comments().size());
    }


    @Test
    void keepsArticlesWhenOneCommentsRequestFails() {
        commentsFail = true;

        var articles = parser.parseArticles();

        assertEquals(2, articles.size());
        assertTrue(articles.stream().allMatch(article -> article.comments().isEmpty()));
    }

    @Test
    void failsClearlyWhenApiReturnsAnErrorStatus() {
        server.stop(0);
        server = null;
        HttpServer errorServer;
        try {
            errorServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            errorServer.createContext("/", exchange -> {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
            });
            errorServer.start();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }

        try {
            HabrApiParser errorParser = new HabrApiParser(
                    HttpClient.newHttpClient(),
                    new com.fasterxml.jackson.databind.ObjectMapper(),
                    "http://127.0.0.1:" + errorServer.getAddress().getPort(),
                    1, 1, 10, false, Duration.ZERO
            );
            IllegalStateException exception = assertThrows(IllegalStateException.class, errorParser::parseArticles);
            assertTrue(exception.getMessage().contains("HTTP 503"));
        } finally {
            errorServer.stop(0);
        }
    }

    private static String fixture(String name) {
        try (var input = HabrApiParserTest.class.getResourceAsStream("/parser/" + name)) {
            if (input == null) {
                throw new IllegalStateException("Fixture not found: " + name);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read fixture: " + name, exception);
        }
    }
}
