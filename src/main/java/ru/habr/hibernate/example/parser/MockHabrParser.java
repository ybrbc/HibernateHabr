package ru.habr.hibernate.example.parser;

import lombok.extern.slf4j.Slf4j;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Deterministic parser substitute used until the real Habr parser is connected. */
@Slf4j
public class MockHabrParser implements HabrParser {

    private final AtomicInteger runNumber = new AtomicInteger();

    @Override
    public List<ParsedPublicationDto> parseArticles() {
        int run = runNumber.incrementAndGet();
        log.info("Using MockHabrParser, generated dataset for run {}", run);

        var author = new ParsedPublicationDto.ParsedAuthorDto(
                "habr_demo",
                "Habr Demo Author",
                BigDecimal.valueOf(4.50 + Math.min(run, 10) / 100.0),
                1250 + run
        );
        var javaCategory = new ParsedPublicationDto.ParsedCategoryDto("java", "Java");
        var backendCategory = new ParsedPublicationDto.ParsedCategoryDto("backend", "Backend");
        var databaseCategory = new ParsedPublicationDto.ParsedCategoryDto("databases", "Databases");

        return List.of(
                new ParsedPublicationDto(
                        "Hibernate on Java 25",
                        LocalDateTime.of(2026, 1, 10, 12, 0),
                        8,
                        1000 + run * 10,
                        "A demo article about Hibernate.",
                        "https://habr.com/images/hibernate.png",
                        "https://habr.com/ru/articles/demo-hibernate/",
                        author,
                        List.of(javaCategory, backendCategory),
                        List.of(new ParsedPublicationDto.ParsedCommentDto(
                                "demo-comment-1",
                                "Demo Reader",
                                LocalDateTime.of(2026, 1, 10, 13, 0),
                                1,
                                "Thanks for the example."
                        ))
                ),
                new ParsedPublicationDto(
                        "Testing Hibernate repositories",
                        LocalDateTime.of(2026, 1, 12, 9, 30),
                        6,
                        700 + run * 10,
                        "A second demo article with a shared author and category.",
                        null,
                        "https://habr.com/ru/articles/demo-repositories/",
                        author,
                        List.of(javaCategory, databaseCategory),
                        List.of()
                )
        );
    }
}
