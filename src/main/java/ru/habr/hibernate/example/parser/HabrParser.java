package ru.habr.hibernate.example.parser;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;

import java.util.List;

/** Contract for parsers. The network implementation will be added in the next stage. */
public interface HabrParser {

    List<ParsedPublicationDto> parseArticles();
}
