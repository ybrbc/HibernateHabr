# Repository integration tests

Run:

```bash
mvn -Dtest=BaseRepositoryIntegrationTest test
```

Tests use Hibernate + H2 and verify `save`, `update` for a detached entity, `findById`, `findAll`, and `delete` for both managed and detached entities. Repository methods are called inside an explicit transaction, matching the application service layer.
