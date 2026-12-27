package ru.habr.hibernate.example.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "publications")
@Getter
@Setter
@NoArgsConstructor
public class Publication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", length = 255, nullable = false)
    private String title;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "reading_time")
    private Integer readingTime;

    @Column(name = "views_count")
    private Integer viewsCount;

    @Column(name = "preview_text", columnDefinition = "TEXT")
    private String previewText;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false)
    @Setter(AccessLevel.NONE)
    private Author author;

    @OneToOne(mappedBy = "publication", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Info info;

    @ManyToMany
    @JoinTable(
            name = "publication_categories",
            joinColumns = @JoinColumn(name = "publication_id"),
            inverseJoinColumns = @JoinColumn(name = "category_id")
    )
    @Setter(AccessLevel.NONE)
    private Set<Category> categories = new HashSet<>();

    @OneToMany(mappedBy = "publication", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private List<Comment> comments = new ArrayList<>();

    public void setAuthor(Author author) {
        if (this.author == author) {
            return;
        }

        Author previousAuthor = this.author;
        this.author = author;

        if (previousAuthor != null) {
            previousAuthor.removePublicationInternal(this);
        }
        if (author != null) {
            author.addPublicationInternal(this);
        }
    }

    public void setInfo(Info info) {
        if (this.info == info) {
            return;
        }

        if (this.info != null) {
            this.info.assignPublication(null);
        }

        this.info = info;
        if (info != null) {
            info.assignPublication(this);
        }
    }

    public void addCategory(Category category) {
        if (category != null && categories.add(category)) {
            category.addPublicationInternal(this);
        }
    }

    public void removeCategory(Category category) {
        if (category != null && categories.remove(category)) {
            category.removePublicationInternal(this);
        }
    }

    public void clearCategories() {
        for (Category category : Set.copyOf(categories)) {
            removeCategory(category);
        }
    }

    public void addComment(Comment comment) {
        if (comment != null && !comments.contains(comment)) {
            comments.add(comment);
            comment.assignPublication(this);
        }
    }

    public void removeComment(Comment comment) {
        if (comment != null && comments.remove(comment)) {
            comment.assignPublication(null);
        }
    }

    public void clearComments() {
        for (Comment comment : List.copyOf(comments)) {
            removeComment(comment);
        }
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof Publication other)) {
            return false;
        }
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return Publication.class.hashCode();
    }
}
