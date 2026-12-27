# Тесты маппера

Запуск:

```bash
mvn -Dtest=PublicationMapperTest test
```

Сценарии:

1. `toPublicationEntityCreatesBothSidesOfRelationships` — проверяет преобразование DTO в публикацию, заполнение `Info`, автора, рубрик и комментариев, а также двусторонние ссылки с обеих сторон связей.
2. `updatePublicationEntityPreservesIdAndUpdatesFields` — проверяет изменение данных существующей публикации без потери первичного ключа и с заменой набора рубрик.

Это unit-тесты: Hibernate, БД и сеть не запускаются.
