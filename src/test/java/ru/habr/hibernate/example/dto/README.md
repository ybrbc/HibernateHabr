# DTO tests

Run:

```bash
mvn -Dtest=ParsedPublicationDtoTest test
```

Checks that absent parser collections are normalized to immutable empty lists and that the compatibility constructor treats explicitly supplied comment lists as a complete snapshot.
