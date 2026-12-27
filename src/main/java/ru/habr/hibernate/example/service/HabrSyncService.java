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
            saveOrUpdateSingleArticle(article);
        }
    }

    private void saveOrUpdateSingleArticle(ParsedPublicationDto dto) {
        Session session = sessionFactory.getCurrentSession();
        Transaction transaction = session.beginTransaction();

        try {
            Author author = findOrCreateAuthor(dto.author());
            Set<Category> categories = findOrCreateCategories(dto.categories());
            saveOrUpdatePublication(dto, author, categories);

            transaction.commit();
            log.info("Synchronized publication: {}", dto.fullTextUrl());
        } catch (RuntimeException exception) {
            if (transaction.isActive()) {
                transaction.rollback();
            }
            log.error("Failed to synchronize publication: {}", dto.fullTextUrl(), exception);
            throw new ArticleSyncException(
                    "Failed to synchronize publication: " + dto.fullTextUrl(),
                    exception
            );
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
