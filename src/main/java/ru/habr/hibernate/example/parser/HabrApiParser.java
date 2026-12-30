package ru.habr.hibernate.example.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Reads article summaries, author cards and first-level comments from the public Habr API. */
@Slf4j
public class HabrApiParser implements HabrParser {

    private static final String DEFAULT_API_URL = "https://habr.com/kek/v2/articles";
    private static final String DEFAULT_USERS_API_URL = "https://habr.com/kek/v2/users";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String apiUrl;
    private final String usersApiUrl;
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
                System.getProperty("habr.users.api.url", DEFAULT_USERS_API_URL),
                Integer.getInteger("habr.parser.start-page", 1),
                Integer.getInteger("habr.parser.end-page", 1),
                Integer.getInteger("habr.parser.per-page", 100),
                Boolean.parseBoolean(System.getProperty("habr.parser.fetch-comments", "true")),
                Duration.ofMillis(Long.getLong("habr.parser.request-delay-ms", 20L))
        );
    }

    HabrApiParser(
            HttpClient httpClient,
            ObjectMapper objectMapper,
            String apiUrl,
            String usersApiUrl,
            int startPage,
            int endPage,
            int perPage,
            boolean fetchComments,
            Duration requestDelay
    ) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.apiUrl = trimTrailingSlash(apiUrl);
        this.usersApiUrl = trimTrailingSlash(usersApiUrl);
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
        Map<String, Optional<AuthorProfile>> authorProfiles = new HashMap<>();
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
                result.add(toPublication(id, article, authorProfiles));
                pageCount++;
            }
            log.info("Habr page {}/{} parsed: {} article(s)", page, lastPage, pageCount);
        }

        log.info("Habr parser finished: {} unique article(s)", result.size());
        return List.copyOf(result);
    }

    private ParsedPublicationDto toPublication(
            String id,
            JsonNode article,
            Map<String, Optional<AuthorProfile>> authorProfiles
    ) {
        JsonNode author = article.path("author");
        ParsedPublicationDto.ParsedAuthorDto parsedAuthor = toAuthor(author, authorProfiles);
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

        CommentLoadResult commentResult = fetchComments
                ? loadFirstLevelComments(id)
                : CommentLoadResult.notLoaded();

        String articleUrl = "https://habr.com/ru/articles/" + id + "/";
        return new ParsedPublicationDto(
                htmlToText(text(article, "titleHtml", "Без названия")),
                parseDate(text(article, "timePublished", null)),
                nullableInt(article.path("readingTime")),
                nullableInt(statistics.path("readingCount")),
                htmlToText(text(leadData, "textHtml", "")),
                nullableText(leadData, "imageUrl"),
                articleUrl,
                parsedAuthor,
                categories,
                commentResult.comments(),
                commentResult.loaded()
        );
    }

    private ParsedPublicationDto.ParsedAuthorDto toAuthor(
            JsonNode author,
            Map<String, Optional<AuthorProfile>> authorProfiles
    ) {
        String nickname = nonBlank(text(author, "alias", null), "unknown");
        String name = nonBlank(text(author, "fullname", null), nickname);
        if ("unknown".equals(nickname)) {
            return new ParsedPublicationDto.ParsedAuthorDto(nickname, name, null, null, false);
        }

        Optional<AuthorProfile> profile = authorProfiles.computeIfAbsent(
                nickname,
                this::loadAuthorProfile
        );
        return new ParsedPublicationDto.ParsedAuthorDto(
                nickname,
                name,
                profile.map(AuthorProfile::rating).orElse(null),
                profile.map(AuthorProfile::followersCount).orElse(null),
                profile.isPresent()
        );
    }

    private Optional<AuthorProfile> loadAuthorProfile(String nickname) {
        String encodedNickname = URLEncoder.encode(nickname, StandardCharsets.UTF_8).replace("+", "%20");
        String url = usersApiUrl + "/" + encodedNickname + "/card";
        try {
            JsonNode response = getJson(url);
            if (!response.isObject() || !response.has("rating") || !response.has("followStats")) {
                throw new IllegalStateException("Habr profile response has an unexpected structure: " + url);
            }

            JsonNode ratingNode = response.path("rating");
            if (!ratingNode.isNull() && !ratingNode.isNumber()) {
                throw new IllegalStateException("Habr profile rating has an unexpected type: " + url);
            }

            JsonNode followStats = response.path("followStats");
            JsonNode followersCountNode = null;
            if (followStats.isObject()) {
                if (!followStats.has("followersCount")) {
                    throw new IllegalStateException("Habr profile followStats has no followersCount: " + url);
                }
                followersCountNode = followStats.path("followersCount");
                if (!followersCountNode.isNull()
                        && (!followersCountNode.isIntegralNumber() || !followersCountNode.canConvertToInt())) {
                    throw new IllegalStateException("Habr profile followersCount is not a valid integer: " + url);
                }
            } else if (!followStats.isNull()) {
                throw new IllegalStateException("Habr profile followStats has an unexpected structure: " + url);
            }

            BigDecimal rating = nullableDecimal(ratingNode);
            Integer followersCount = nullableInteger(followersCountNode);
            return Optional.of(new AuthorProfile(rating, followersCount));
        } catch (IllegalStateException exception) {
            if (Thread.currentThread().isInterrupted()) {
                throw exception;
            }
            log.warn("Cannot load Habr profile for author {}: {}", nickname, exception.getMessage());
            return Optional.empty();
        }
    }

    private static BigDecimal nullableDecimal(JsonNode value) {
        return value != null && value.isNumber() ? value.decimalValue() : null;
    }

    private static Integer nullableInteger(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToInt()
                ? value.intValue()
                : null;
    }

    private record AuthorProfile(BigDecimal rating, Integer followersCount) {
    }

    private CommentLoadResult loadFirstLevelComments(String articleId) {
        JsonNode response;
        try {
            response = getJson(apiUrl + "/" + articleId + "/comments/");
        } catch (IllegalStateException exception) {
            if (Thread.currentThread().isInterrupted()) {
                throw exception;
            }
            log.warn("Cannot load comments for Habr article {}: {}", articleId, exception.getMessage());
            return CommentLoadResult.notLoaded();
        }
        JsonNode comments = response.path("comments");
        JsonNode threads = response.path("threads");
        if (!comments.isObject() || !threads.isArray()) {
            log.warn("Habr comments response for article {} has an unexpected structure", articleId);
            return CommentLoadResult.notLoaded();
        }

        List<ParsedPublicationDto.ParsedCommentDto> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode threadId : threads) {
            String id = threadId.asText();
            if (!seen.add(id)) {
                continue;
            }
            JsonNode comment = comments.path(id);
            if (comment.isMissingNode() || comment.isNull()) {
                log.warn("Habr comments response for article {} misses thread {}", articleId, id);
                return CommentLoadResult.notLoaded();
            }
            int level = comment.path("level").asInt(0);
            String parentId = nullableText(comment, "parentId");
            if (level > 1 || parentId != null) {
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
        return new CommentLoadResult(true, List.copyOf(result));
    }

    private record CommentLoadResult(
            boolean loaded,
            List<ParsedPublicationDto.ParsedCommentDto> comments
    ) {
        private static CommentLoadResult notLoaded() {
            return new CommentLoadResult(false, List.of());
        }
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
            return OffsetDateTime.parse(value).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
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
