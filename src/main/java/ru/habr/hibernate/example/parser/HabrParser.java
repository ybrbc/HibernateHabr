package ru.habr.hibernate.example.parser;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;

import java.util.List;

/** Contract shared by the real Habr API parser and the deterministic test parser. */
public interface HabrParser {

    List<ParsedPublicationDto> parseArticles();
}
