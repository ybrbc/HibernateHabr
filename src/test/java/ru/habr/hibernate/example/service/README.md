# Unit-тесты сервисного слоя

Запуск:

```bash
mvn -Dtest=HabrSyncServiceTest test
```

Mockito подменяет `SessionFactory`, `Session`, `Transaction` и все репозитории. Реальная база не создаётся.

Сценарии:

1. `savesNewEntitiesAndCommitsTransaction` — автор, категория и публикация отсутствуют; проверяется сохранение новых сущностей и commit.
2. `updatesExistingArticleWithoutCreatingDuplicates` — сущности уже найдены; проверяется обновление публикации без повторных вызовов `save` и успешный commit.
3. `rollsBackAndSkipsArticleWhenPersistenceFails` — репозиторий выбрасывает исключение; проверяется rollback и отсутствие commit. Ошибка не прерывает обработку остальных статей пачки.
