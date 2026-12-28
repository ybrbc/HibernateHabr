package ru.habr.hibernate.example.scheduler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.service.HabrSyncService;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HabrSyncJobTest {

    @Mock
    private HabrParser parser;

    @Mock
    private HabrSyncService syncService;

    @Test
    void parsesAndSendsPublicationsToSynchronizationService() {
        List<ParsedPublicationDto> publications = List.of(samplePublication());
        when(parser.parseArticles()).thenReturn(publications);

        new HabrSyncJob(parser, syncService).run();

        verify(parser).parseArticles();
        verify(syncService).saveOrUpdateArticles(publications);
    }

    @Test
    void passesEmptyParserResultToService() {
        when(parser.parseArticles()).thenReturn(List.of());

        new HabrSyncJob(parser, syncService).run();

        verify(syncService).saveOrUpdateArticles(List.of());
    }

    private static ParsedPublicationDto samplePublication() {
        return new ParsedPublicationDto(
                "Article",
                LocalDateTime.of(2026, 12, 29, 10, 0),
                5,
                100,
                "Preview",
                null,
                "https://habr.com/ru/articles/1/",
                new ParsedPublicationDto.ParsedAuthorDto("author", "Author", null, null),
                List.of(),
                List.of()
        );
    }
}
