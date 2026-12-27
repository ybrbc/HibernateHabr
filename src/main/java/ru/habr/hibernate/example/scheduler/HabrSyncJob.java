package ru.habr.hibernate.example.scheduler;

import lombok.extern.slf4j.Slf4j;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.service.HabrSyncService;

/** One parser-to-database synchronization cycle. */
@Slf4j
public class HabrSyncJob implements Runnable {

    private final HabrParser parser;
    private final HabrSyncService syncService;

    public HabrSyncJob(HabrParser parser, HabrSyncService syncService) {
        this.parser = parser;
        this.syncService = syncService;
    }

    @Override
    public void run() {
        var articles = parser.parseArticles();
        syncService.saveOrUpdateArticles(articles);
        log.info("Synchronization cycle completed: {} article(s)", articles.size());
    }
}
