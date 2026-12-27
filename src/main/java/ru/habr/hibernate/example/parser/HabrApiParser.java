package ru.habr.hibernate.example.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads article summaries and first-level comments from the public Habr API. */
@Slf4j
public class HabrApiParser implements HabrParser {

    private static final String DEFAULT_API_URL = "https://habr.com/kek/v2/articles";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String apiUrl;
    private final int startPage;
    private final int endPage;
    private final int perPage;
    private final boolean fetchComments;
    private final Duration requestDelay;

    public HabrApiParser() {
        this(
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(15))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build(),
                new ObjectMapper(),
                System.getProperty("habr.api.url", DEFAULT_API_URL),
                Integer.getInteger("habr.parser.start-page", 1),
                Integer.getInteger("habr.parser.end-page", 1),
                Integer.getInteger("habr.parser.per-page", 20),
                Boolean.parseBoolean(System.getProperty("habr.parser.fetch-comments", "true")),
                Duration.ofMillis(Long.getLong("habr.parser.request-delay-ms", 250L))
        );
    }

    HabrApiParser(
            HttpClient httpClient,
            ObjectMapper objectMapper,
            String apiUrl,
            int startPage,
            int endPage,
            int perPage,
            boolean fetchComments,
            Duration requestDelay
    ) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.apiUrl = trimTrailingSlash(apiUrl);
        this.startPage = startPage;
        this.endPage = endPage;
        this.perPage = perPage;
        this.fetchComments = fetchComments;
        this.requestDelay = requestDelay;

        if (startPage < 1 || endPage < startPage) {
            throw new IllegalArgumentException("Invalid Habr page range");
        }
        if (perPage < 1 || perPage > 100) {
            throw new IllegalArgumentException("perPage must be between 1 and 100");
        }
    }

    @Override
    public List<ParsedPublicationDto> parseArticles() {
        List<ParsedPublicationDto> result = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        int lastPage = endPage;

        for (int page = startPage; page <= lastPage; page++) {
            JsonNode response = getJson(articlesPageUrl(page));
            int pagesCount = response.path("pagesCount").asInt(page);
            if (page == startPage) {
                lastPage = Math.min(endPage, pagesCount > 0 ? pagesCount : endPage);
            }

            JsonNode ids = response.path("publicationIds");
            JsonNode refs = response.path("publicationRefs");
            if (!ids.isArray() || !refs.isObject()) {
                log.warn("Habr API page {} has no publicationIds/publicationRefs", page);
                continue;
            }

            int pageCount = 0;
            for (JsonNode idNode : ids) {
                String id = idNode.asText();
                if (id.isBlank() || !seenIds.add(id)) {
                    continue;
                }
                JsonNode article = refs.path(id);
                if (article.isMissingNode() || article.isNull()) {
                    log.warn("Habr API page {} references missing article {}", page, id);
                    continue;
                }
                result.add(toPublication(id, article));
                pageCount++;
            }
            log.info("Habr page {}/{} parsed: {} article(s)", page, lastPage, pageCount);
        }

        log.info("Habr parser finished: {} unique article(s)", result.size());
        return List.copyOf(result);
    }

    private ParsedPublicationDto toPublication(String id, JsonNode article) {
        JsonNode author = article.path("author");
        String nickname = nonBlank(text(author, "alias", null), "unknown");
        String authorName = nonBlank(text(author, "fullname", null), nickname);
        JsonNode statistics = article.path("statistics");
        JsonNode leadData = article.path("leadData");

        List<ParsedPublicationDto.ParsedCategoryDto> categories = new ArrayList<>();
        JsonNode hubs = article.path("hubs");
        if (hubs.isArray()) {
            for (JsonNode hub : hubs) {
                String title = text(hub, "title", "");
                String slug = nonBlank(text(hub, "alias", null), slugify(title));
                if (!title.isBlank() && !slug.isBlank()) {
                    categories.add(new ParsedPublicationDto.ParsedCategoryDto(slug, title));
                }
            }
        }

        List<ParsedPublicationDto.ParsedCommentDto> comments = fetchComments
                ? loadFirstLevelComments(id)
                : List.of();

        String articleUrl = "https://habr.com/ru/articles/" + id + "/";
        return new ParsedPublicationDto(
                htmlToText(text(article, "titleHtml", "Без названия")),
                parseDate(text(article, "timePublished", null)),
                nullableInt(article.path("readingTime")),
                nullableInt(statistics.path("readingCount")),
                htmlToText(text(leadData, "textHtml", "")),
                nullableText(leadData, "imageUrl"),
                articleUrl,
                new ParsedPublicationDto.ParsedAuthorDto(
                        nickname,
                        authorName,
                        null,
                        null
                ),
                categories,
                comments
        );
    }

    private List<ParsedPublicationDto.ParsedCommentDto> loadFirstLevelComments(String articleId) {
        JsonNode response;
        try {
            response = getJson(apiUrl + "/" + articleId + "/comments/");
        } catch (IllegalStateException exception) {
            log.warn("Cannot load comments for Habr article {}: {}", articleId, exception.getMessage());
            return List.of();
        }
        JsonNode comments = response.path("comments");
        JsonNode threads = response.path("threads");
        if (!comments.isObject() || !threads.isArray()) {
            return List.of();
        }

        List<ParsedPublicationDto.ParsedCommentDto> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode threadId : threads) {
            String id = threadId.asText();
            JsonNode comment = comments.path(id);
            if (comment.isMissingNode() || comment.isNull()) {
                continue;
            }
            int level = comment.path("level").asInt(0);
            String parentId = nullableText(comment, "parentId");
            if (level > 1 || parentId != null || !seen.add(id)) {
                continue;
            }

            JsonNode author = comment.path("author");
            String authorName = nonBlank(
                    text(author, "fullname", null),
                    nonBlank(text(author, "alias", null), "Unknown")
            );
            result.add(new ParsedPublicationDto.ParsedCommentDto(
                    text(comment, "id", id),
                    authorName,
                    parseDate(text(comment, "timePublished", null)),
                    nullableInt(comment.path("score")),
                    htmlToText(text(comment, "message", ""))
            ));
        }
        return List.copyOf(result);
    }

    private JsonNode getJson(String url) {
        pauseBeforeRequest();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
                .header("User-Agent", "Mozilla/5.0 (compatible; HibernateHabrLab/1.0)")
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "Habr API returned HTTP " + response.statusCode() + " for " + url
                );
            }
            JsonNode json = objectMapper.readTree(response.body());
            if (json == null) {
                throw new IllegalStateException("Habr API returned an empty JSON body: " + url);
            }
            return json;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read Habr API response: " + url, exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while requesting Habr API: " + url, exception);
        }
    }

    private void pauseBeforeRequest() {
        if (requestDelay.isZero() || requestDelay.isNegative()) {
            return;
        }
        try {
            Thread.sleep(requestDelay.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting before Habr API request", exception);
        }
    }

    private String articlesPageUrl(int page) {
        return apiUrl + "/?queryType=articles&sort=rating&fl=ru&hl=ru&page=" + page + "&perPage=" + perPage;
    }

    private static LocalDateTime parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toLocalDateTime();
        } catch (DateTimeParseException exception) {
            log.warn("Cannot parse Habr date '{}': {}", value, exception.getMessage());
            return null;
        }
    }

    private static String htmlToText(String html) {
        return html == null || html.isBlank() ? "" : Jsoup.parse(html).text();
    }

    private static String text(JsonNode node, String field, String fallback) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? fallback : value.asText(fallback);
    }

    private static String nonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String nullableText(JsonNode node, String field) {
        String value = text(node, field, null);
        return value == null || value.isBlank() ? null : value;
    }

    private static Integer nullableInt(JsonNode value) {
        return value == null || value.isMissingNode() || value.isNull() ? null : value.asInt();
    }

    private static String slugify(String value) {
        return value == null ? "" : value.toLowerCase().trim().replaceAll("[^\\p{L}\\p{N}]+", "-")
                .replaceAll("^-|-$", "");
    }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Habr API URL must not be blank");
        }
        return value.replaceAll("/+$", "");
    }
}
