package ru.habr.hibernate.example.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class EntityRelationshipTest {

    @Test
    void authorAndPublicationKeepBothSidesInSyncWhenReassigned() {
        Author firstAuthor = new Author();
        Author secondAuthor = new Author();
        Publication publication = new Publication();

        firstAuthor.addPublication(publication);
        assertSame(firstAuthor, publication.getAuthor());
        assertEquals(1, firstAuthor.getPublications().size());

        publication.setAuthor(secondAuthor);
        assertEquals(0, firstAuthor.getPublications().size());
        assertSame(secondAuthor, publication.getAuthor());
        assertSame(publication, secondAuthor.getPublications().getFirst());

        secondAuthor.removePublication(publication);
        assertNull(publication.getAuthor());
        assertEquals(0, secondAuthor.getPublications().size());
    }

    @Test
    void publicationAndInfoKeepOneToOneAssociationInSync() {
        Publication publication = new Publication();
        Info firstInfo = new Info();
        Info secondInfo = new Info();

        publication.setInfo(firstInfo);
        assertSame(publication, firstInfo.getPublication());

        publication.setInfo(secondInfo);
        assertNull(firstInfo.getPublication());
        assertSame(publication, secondInfo.getPublication());

        publication.setInfo(null);
        assertNull(secondInfo.getPublication());
        assertNull(publication.getInfo());
    }

    @Test
    void publicationAndCategoryKeepManyToManyAssociationInSync() {
        Publication publication = new Publication();
        Category firstCategory = new Category();
        Category secondCategory = new Category();

        publication.addCategory(firstCategory);
        publication.addCategory(firstCategory);
        publication.addCategory(secondCategory);

        assertEquals(2, publication.getCategories().size());
        assertEquals(1, firstCategory.getPublications().size());
        assertSame(publication, firstCategory.getPublications().iterator().next());

        publication.removeCategory(firstCategory);
        assertEquals(1, publication.getCategories().size());
        assertEquals(0, firstCategory.getPublications().size());

        publication.clearCategories();
        assertEquals(0, publication.getCategories().size());
        assertEquals(0, secondCategory.getPublications().size());
    }

    @Test
    void publicationAndCommentsKeepOneToManyAssociationInSync() {
        Publication publication = new Publication();
        Comment firstComment = new Comment();
        Comment secondComment = new Comment();

        publication.addComment(firstComment);
        publication.addComment(firstComment);
        publication.addComment(secondComment);

        assertEquals(2, publication.getComments().size());
        assertSame(publication, firstComment.getPublication());

        publication.removeComment(firstComment);
        assertNull(firstComment.getPublication());
        assertEquals(1, publication.getComments().size());

        publication.clearComments();
        assertNull(secondComment.getPublication());
        assertEquals(0, publication.getComments().size());
    }
}
