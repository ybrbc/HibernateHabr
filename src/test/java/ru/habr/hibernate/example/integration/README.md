# Интеграционные тесты Hibernate + H2

Запуск:

```bash
mvn -Dtest=HabrSyncIntegrationTest test
```

Используется реальная H2 In-Memory DB, настроенная в `src/test/resources/hibernate-test.cfg.xml`. Схема создаётся перед тестами и удаляется после них.

Сценарии:

1. `insertStoresArticlesWithoutDuplicatingAuthorsAndCategories` — две публикации с одним автором и одной рубрикой; проверяются количества строк в основных таблицах.
2. `repeatedSynchronizationUpdatesExistingArticleInsteadOfInsertingDuplicates` — повторная синхронизация обновляет просмотры, заголовок, автора, рубрику и комментарий без дубликатов.
3. `rollbackDoesNotLeavePartiallyInsertedEntities` — ошибка после начала транзакции; проверяется отсутствие частично сохранённых записей.
4. `publicationRemainsInHashSetAfterGeneratedIdIsAssigned` — проверяется, что изменение ID после `persist` не нарушает поиск объекта в `HashSet`.

Интеграционные тесты не используют парсер и не обращаются к сети.
