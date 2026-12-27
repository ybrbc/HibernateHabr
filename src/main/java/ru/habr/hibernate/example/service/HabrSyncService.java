package ru.habr.hibernate.example.service;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Publication;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.repository.AuthorRepository;
import ru.habr.hibernate.example.repository.CategoryRepository;
import ru.habr.hibernate.example.repository.PublicationRepository;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Coordinates the conversion and transactional persistence of parsed articles. */
@Slf4j
public class HabrSyncService {

    private final SessionFactory sessionFactory;
    private final AuthorRepository authorRepository;
    private final CategoryRepository categoryRepository;
    private final PublicationRepository publicationRepository;
    private final PublicationMapper publicationMapper;

    public HabrSyncService(
            SessionFactory sessionFactory,
            AuthorRepository authorRepository,
            CategoryRepository categoryRepository,
            PublicationRepository publicationRepository,
            PublicationMapper publicationMapper
    ) {
        this.sessionFactory = sessionFactory;
        this.authorRepository = authorRepository;
        this.categoryRepository = categoryRepository;
        this.publicationRepository = publicationRepository;
        this.publicationMapper = publicationMapper;
    }

    /** Each article is synchronized in its own transaction. */
    public void saveOrUpdateArticles(List<ParsedPublicationDto> articles) {
        if (articles == null) {
            throw new IllegalArgumentException("articles must not be null");
        }

        for (ParsedPublicationDto article : articles) {
            try {
                saveOrUpdateSingleArticle(article);
            } catch (ArticleSyncException exception) {
                String url = article == null ? "<null DTO>" : article.fullTextUrl();
                log.error("Skipping publication {} after synchronization failure", url, exception);
            }
        }
    }

    private void saveOrUpdateSingleArticle(ParsedPublicationDto dto) {
        if (dto == null) {
            throw new ArticleSyncException(
                    "Cannot synchronize a null publication DTO",
                    new IllegalArgumentException("DTO must not be null")
            );
        }
        if (dto.author() == null) {
            throw new ArticleSyncException(
                    "Cannot synchronize publication without an author: " + dto.fullTextUrl(),
                    new IllegalArgumentException("Author DTO must not be null")
            );
        }

        Transaction transaction = null;
        try {
            Session session = sessionFactory.getCurrentSession();
            transaction = session.beginTransaction();

            Author author = findOrCreateAuthor(dto.author());
            Set<Category> categories = findOrCreateCategories(dto.categories());
            saveOrUpdatePublication(dto, author, categories);

            transaction.commit();
            log.info("Synchronized publication: {}", dto.fullTextUrl());
        } catch (RuntimeException exception) {
            rollbackSafely(transaction, exception);
            throw new ArticleSyncException(
                    "Failed to synchronize publication: " + dto.fullTextUrl(),
                    exception
            );
        }
    }

    private void rollbackSafely(Transaction transaction, RuntimeException originalException) {
        if (transaction == null) {
            return;
        }

        try {
            if (transaction.isActive()) {
                transaction.rollback();
            }
        } catch (RuntimeException rollbackException) {
            originalException.addSuppressed(rollbackException);
        }
    }

    private Author findOrCreateAuthor(ParsedPublicationDto.ParsedAuthorDto dto) {
        return authorRepository.findByNickname(dto.nickname())
                .map(existingAuthor -> {
                    publicationMapper.updateAuthorEntity(existingAuthor, dto);
                    return existingAuthor;
                })
                .orElseGet(() -> authorRepository.save(publicationMapper.toAuthorEntity(dto)));
    }

    private Set<Category> findOrCreateCategories(List<ParsedPublicationDto.ParsedCategoryDto> dtos) {
        Set<Category> categories = new HashSet<>();
        for (ParsedPublicationDto.ParsedCategoryDto dto : dtos) {
            Category category = categoryRepository.findBySlug(dto.slug())
                    .map(existingCategory -> {
                        publicationMapper.updateCategoryEntity(existingCategory, dto);
                        return existingCategory;
                    })
                    .orElseGet(() -> categoryRepository.save(publicationMapper.toCategoryEntity(dto)));
            categories.add(category);
        }
        return categories;
    }

    private void saveOrUpdatePublication(
            ParsedPublicationDto dto,
            Author author,
            Set<Category> categories
    ) {
        publicationRepository.findByFullTextUrl(dto.fullTextUrl())
                .ifPresentOrElse(
                        existingPublication -> publicationMapper.updatePublicationEntity(
                                existingPublication, dto, author, categories
                        ),
                        () -> {
                            Publication publication = publicationMapper.toPublicationEntity(
                                    dto, author, categories
                            );
                            publicationRepository.save(publication);
                        }
                );
    }
}
