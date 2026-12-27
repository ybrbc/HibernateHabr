# Тесты планировщика

Запуск:

```bash
mvn -Dtest=HabrSyncSchedulerTest test
```

Тесты используют короткий интервал и настоящий `ScheduledExecutorService`.

Сценарии:

1. `runsTaskMoreThanOnceAtFixedDelay` — подтверждает несколько периодических запусков.
2. `continuesSchedulingAfterTaskThrows` — первый вызов завершается исключением; последующие вызовы должны выполниться.
