# Scheduler tests

`HabrSyncJobTest` verifies the one-cycle orchestration: parser output is passed to the synchronization service, including an empty result.

`HabrSyncSchedulerTest` verifies fixed-delay execution, continuation after a task exception, duplicate-start rejection, delay validation, safe close-before-start, idempotent close, and that a closed scheduler cannot be started again.

Run with `mvn -Dtest='HabrSyncJobTest,HabrSyncSchedulerTest' test`.
