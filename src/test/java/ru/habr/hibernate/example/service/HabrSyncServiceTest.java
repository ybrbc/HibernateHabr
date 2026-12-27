package ru.habr.hibernate.example.service;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Publication;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.repository.AuthorRepository;
import ru.habr.hibernate.example.repository.CategoryRepository;
import ru.habr.hibernate.example.repository.PublicationRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HabrSyncServiceTest {

    @Mock
    private SessionFactory sessionFactory;
    @Mock
    private Session session;
    @Mock
    private Transaction transaction;
    @Mock
    private AuthorRepository authorRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private PublicationRepository publicationRepository;
    @Spy
    private PublicationMapper publicationMapper = new PublicationMapper();

    private HabrSyncService syncService;

    @BeforeEach
    void setUp() {
        when(sessionFactory.getCurrentSession()).thenReturn(session);
        when(session.beginTransaction()).thenReturn(transaction);

        syncService = new HabrSyncService(
                sessionFactory,
                authorRepository,
                categoryRepository,
                publicationRepository,
                publicationMapper
        );
    }

    @Test
    void savesNewEntitiesAndCommitsTransaction() {
        ParsedPublicationDto dto = sampleArticle("New title", 100);
        when(authorRepository.findByNickname("author")).thenReturn(Optional.empty());
        when(authorRepository.save(any(Author.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(categoryRepository.findBySlug("java")).thenReturn(Optional.empty());
        when(categoryRepository.save(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(publicationRepository.findByFullTextUrl(dto.fullTextUrl())).thenReturn(Optional.empty());
        when(publicationRepository.save(any(Publication.class))).thenAnswer(invocation -> invocation.getArgument(0));

        syncService.saveOrUpdateArticles(List.of(dto));

        verify(authorRepository).save(any(Author.class));
        verify(categoryRepository).save(any(Category.class));
        verify(publicationRepository).save(any(Publication.class));
        verify(transaction).commit();
        verify(transaction, never()).rollback();
    }

    @Test
    void updatesExistingArticleWithoutCreatingDuplicates() {
        ParsedPublicationDto dto = sampleArticle("Updated title", 900);
        Author author = new Author();
        author.setNickname("author");
        Category category = new Category();
        category.setSlug("java");
        Publication publication = new Publication();

        when(authorRepository.findByNickname("author")).thenReturn(Optional.of(author));
        when(categoryRepository.findBySlug("java")).thenReturn(Optional.of(category));
        when(publicationRepository.findByFullTextUrl(dto.fullTextUrl())).thenReturn(Optional.of(publication));

        syncService.saveOrUpdateArticles(List.of(dto));

        assertEquals("Updated title", publication.getTitle());
        assertEquals(900, publication.getViewsCount());
        verify(authorRepository, never()).save(any(Author.class));
        verify(categoryRepository, never()).save(any(Category.class));
        verify(publicationRepository, never()).save(any(Publication.class));
        verify(transaction).commit();
    }

    @Test
    void rollsBackTransactionWhenPersistenceFails() {
        ParsedPublicationDto dto = sampleArticle("Broken article", 100);
        when(authorRepository.findByNickname("author")).thenReturn(Optional.empty());
        when(authorRepository.save(any(Author.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(categoryRepository.findBySlug("java")).thenThrow(new IllegalStateException("Database failure"));
        when(transaction.isActive()).thenReturn(true);

        assertThrows(ArticleSyncException.class, () -> syncService.saveOrUpdateArticles(List.of(dto)));

        verify(transaction).rollback();
        verify(transaction, never()).commit();
        verify(publicationRepository, never()).save(any(Publication.class));
    }

    private static ParsedPublicationDto sampleArticle(String title, int views) {
        return new ParsedPublicationDto(
                title,
                LocalDateTime.of(2026, 1, 10, 12, 0),
                5,
                views,
                "Preview",
                null,
                "https://habr.com/articles/123/",
                new ParsedPublicationDto.ParsedAuthorDto("author", "Author", new BigDecimal("4.5"), 100),
                List.of(new ParsedPublicationDto.ParsedCategoryDto("java", "Java")),
                List.of()
        );
    }
}
