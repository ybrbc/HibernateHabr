package ru.habr.hibernate.example.parser;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HabrApiParserTest {

    private HttpServer server;
    private HabrApiParser parser;
    private boolean commentsFail;
    private boolean authorProfileFail;
    private boolean authorProfileMalformed;
    private boolean authorProfileOutOfRange;
    private boolean commentsIncomplete;
    private final Map<String, Integer> profileRequestCounts = new HashMap<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/kek/v2/users/", exchange -> {
            String[] pathParts = exchange.getRequestURI().getPath().split("/");
            String nickname = pathParts[pathParts.length - 2];
            profileRequestCounts.merge(nickname, 1, Integer::sum);
            if (authorProfileFail) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
                return;
            }
            if (authorProfileMalformed) {
                sendJson(exchange, "{\"alias\":\"" + nickname + "\"}");
                return;
            }
            if (authorProfileOutOfRange) {
                sendJson(exchange, "{\"rating\":1,\"followStats\":{\"followersCount\":2147483648}}");
                return;
            }
            String response = switch (nickname) {
                case "java_dev" -> fixture("profile-java_dev.json");
                case "another_author" -> fixture("profile-another_author.json");
                case "no_metrics" -> fixture("profile-no_metrics.json");
                default -> "{}";
            };
            sendJson(exchange, response);
        });
        server.createContext("/kek/v2/articles/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String response;
            if (path.endsWith("/comments/")) {
                if (commentsFail) {
                    exchange.sendResponseHeaders(503, -1);
                    exchange.close();
                    return;
                }
                if (commentsIncomplete) {
                    response = "{\"comments\":{},\"threads\":[\"missing-comment\"]}";
                } else {
                    response = path.contains("/123/")
                            ? fixture("comments-123.json")
                            : fixture("comments-456.json");
                }
            } else if (exchange.getRequestURI().getRawQuery().contains("page=1")) {
                response = fixture("articles-page-1.json");
            } else if (exchange.getRequestURI().getRawQuery().contains("page=2")) {
                response = fixture("articles-page-2.json");
            } else {
                response = "{}";
            }
            sendJson(exchange, response);
        });
        server.start();

        parser = new HabrApiParser(
                HttpClient.newHttpClient(),
                new com.fasterxml.jackson.databind.ObjectMapper(),
                "http://127.0.0.1:" + server.getAddress().getPort() + "/kek/v2/articles",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/kek/v2/users",
                1,
                2,
                20,
                true,
                Duration.ZERO
        );
    }

    private static void sendJson(com.sun.net.httpserver.HttpExchange exchange, String response)
            throws IOException {
        byte[] body = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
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

        assertEquals(4, articles.size());
        var first = articles.getFirst();
        assertEquals("Hibernate и Java: тестирование", first.title());
        assertEquals("java_dev", first.author().nickname());
        assertEquals("Иван Иванов", first.author().name());
        assertEquals(new BigDecimal("1"), first.author().rating());
        assertEquals(0, first.author().followersCount());
        assertEquals(12500, first.viewsCount());
        assertEquals(8, first.readingTime());
        assertEquals("Краткое описание.", first.previewText());
        assertEquals("java", first.categories().getFirst().slug());
        assertEquals("https://habr.com/ru/articles/123/", first.fullTextUrl());
        assertTrue(first.commentsLoaded());
        assertTrue(first.author().profileLoaded());
        assertEquals(1, first.comments().size());
        assertEquals("100", first.comments().getFirst().externalId());
        assertEquals("Полезная статья!", first.comments().getFirst().text());
        assertTrue(first.comments().stream().noneMatch(comment -> comment.externalId().equals("101")));
        assertTrue(articles.get(1).commentsLoaded());
        assertEquals(0, articles.get(1).comments().size());
        assertEquals(new BigDecimal("111.1"), articles.get(1).author().rating());
        assertEquals(14, articles.get(1).author().followersCount());
        assertEquals(new BigDecimal("1"), articles.get(2).author().rating());
        assertEquals(0, articles.get(2).author().followersCount());
        assertEquals(1, profileRequestCounts.get("java_dev"));
        assertEquals(1, profileRequestCounts.get("another_author"));
        assertEquals(1, profileRequestCounts.get("no_metrics"));
        assertTrue(articles.get(2).author().profileLoaded());
        assertTrue(articles.get(3).author().profileLoaded());
        assertNull(articles.get(3).author().rating());
        assertNull(articles.get(3).author().followersCount());
    }


    @Test
    void keepsArticlesWhenOneCommentsRequestFails() {
        commentsFail = true;

        var articles = parser.parseArticles();

        assertEquals(4, articles.size());
        assertTrue(articles.stream().allMatch(article -> article.comments().isEmpty()));
        assertTrue(articles.stream().noneMatch(ParsedPublicationDto::commentsLoaded));
    }

    @Test
    void keepsArticlesWhenAuthorProfileRequestFails() {
        authorProfileFail = true;

        var articles = parser.parseArticles();

        assertEquals(4, articles.size());
        assertTrue(articles.stream().allMatch(article -> article.author().rating() == null));
        assertTrue(articles.stream().allMatch(article -> article.author().followersCount() == null));
        assertTrue(articles.stream().noneMatch(article -> article.author().profileLoaded()));
    }

    @Test
    void marksMalformedAuthorCardsAsNotLoaded() {
        authorProfileMalformed = true;

        var articles = parser.parseArticles();

        assertEquals(4, articles.size());
        assertTrue(articles.stream().noneMatch(article -> article.author().profileLoaded()));
    }

    @Test
    void marksAuthorCardsWithOutOfRangeFollowerCountsAsNotLoaded() {
        authorProfileOutOfRange = true;

        var articles = parser.parseArticles();

        assertEquals(4, articles.size());
        assertTrue(articles.stream().noneMatch(article -> article.author().profileLoaded()));
    }

    @Test
    void marksCommentThreadsWithMissingEntriesAsNotLoaded() {
        commentsIncomplete = true;

        var articles = parser.parseArticles();

        assertEquals(4, articles.size());
        assertTrue(articles.stream().noneMatch(ParsedPublicationDto::commentsLoaded));
    }

    @Test
    void marksCommentsAsNotLoadedWhenCommentFetchingIsDisabled() {
        HabrApiParser noCommentsParser = new HabrApiParser(
                HttpClient.newHttpClient(),
                new com.fasterxml.jackson.databind.ObjectMapper(),
                "http://127.0.0.1:" + server.getAddress().getPort() + "/kek/v2/articles",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/kek/v2/users",
                1,
                1,
                20,
                false,
                Duration.ZERO
        );

        var articles = noCommentsParser.parseArticles();

        assertFalse(articles.getFirst().commentsLoaded());
        assertTrue(articles.getFirst().comments().isEmpty());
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
                    "http://127.0.0.1:" + errorServer.getAddress().getPort() + "/users",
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
