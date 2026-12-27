package ru.habr.hibernate.example.mapper;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Comment;
import ru.habr.hibernate.example.entity.Info;
import ru.habr.hibernate.example.entity.Publication;

import java.util.Set;

/** Converts parser DTOs into persistent entities and updates existing entities. */
public class PublicationMapper {

    public Author toAuthorEntity(ParsedPublicationDto.ParsedAuthorDto dto) {
        Author author = new Author();
        updateAuthorEntity(author, dto);
        return author;
    }

    public void updateAuthorEntity(Author author, ParsedPublicationDto.ParsedAuthorDto dto) {
        author.setNickname(dto.nickname());
        author.setName(dto.name());
        author.setRating(dto.rating());
        author.setFollowersCount(dto.followersCount());
    }

    public Category toCategoryEntity(ParsedPublicationDto.ParsedCategoryDto dto) {
        Category category = new Category();
        updateCategoryEntity(category, dto);
        return category;
    }

    public void updateCategoryEntity(Category category, ParsedPublicationDto.ParsedCategoryDto dto) {
        category.setSlug(dto.slug());
        category.setTitle(dto.title());
    }

    public Publication toPublicationEntity(
            ParsedPublicationDto dto,
            Author author,
            Set<Category> categories
    ) {
        Publication publication = new Publication();
        updatePublicationEntity(publication, dto, author, categories);
        return publication;
    }

    public void updatePublicationEntity(
            Publication publication,
            ParsedPublicationDto dto,
            Author author,
            Set<Category> categories
    ) {
        publication.setTitle(dto.title());
        publication.setPublishedAt(dto.publishedAt());
        publication.setReadingTime(dto.readingTime());
        publication.setViewsCount(dto.viewsCount());
        publication.setPreviewText(dto.previewText());
        publication.setAuthor(author);

        Info info = publication.getInfo();
        if (info == null) {
            info = new Info();
            publication.setInfo(info);
        }
        info.setImageUrl(dto.imageUrl());
        info.setFullTextUrl(dto.fullTextUrl());

        publication.clearCategories();
        if (categories != null) {
            categories.forEach(publication::addCategory);
        }

        publication.clearComments();
        for (ParsedPublicationDto.ParsedCommentDto commentDto : dto.comments()) {
            Comment comment = new Comment();
            comment.setExternalId(commentDto.externalId());
            comment.setAuthorName(commentDto.authorName());
            comment.setPublishedAt(commentDto.publishedAt());
            comment.setScore(commentDto.score());
            comment.setText(commentDto.text());
            publication.addComment(comment);
        }
    }
}
