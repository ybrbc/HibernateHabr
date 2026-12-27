package ru.habr.hibernate.example.app;

import lombok.extern.slf4j.Slf4j;
import org.h2.tools.Server;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.parser.MockHabrParser;
import ru.habr.hibernate.example.repository.AuthorRepository;
import ru.habr.hibernate.example.repository.CategoryRepository;
import ru.habr.hibernate.example.repository.PublicationRepository;
import ru.habr.hibernate.example.scheduler.HabrSyncJob;
import ru.habr.hibernate.example.scheduler.HabrSyncScheduler;
import ru.habr.hibernate.example.service.HabrSyncService;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.sql.SQLException;

@Slf4j
public class HabrApplication {

    private HabrApplication() {
    }

    public static void main(String[] args) throws InterruptedException, SQLException {
        Server h2Console = Server.createWebServer("-web", "-webPort", "8082").start();
        log.info("H2 console is available at {}", h2Console.getURL());

        String configurationFile = System.getProperty("hibernate.config", "hibernate.cfg.xml");
        SessionFactory sessionFactory;
        try {
            sessionFactory = new Configuration()
                    .configure(configurationFile)
                    .buildSessionFactory();
        } catch (RuntimeException exception) {
            h2Console.stop();
            throw exception;
        }

        AuthorRepository authorRepository = new AuthorRepository(sessionFactory);
        CategoryRepository categoryRepository = new CategoryRepository(sessionFactory);
        PublicationRepository publicationRepository = new PublicationRepository(sessionFactory);
        PublicationMapper mapper = new PublicationMapper();

        HabrSyncService syncService = new HabrSyncService(
                sessionFactory,
                authorRepository,
                categoryRepository,
                publicationRepository,
                mapper
        );

        HabrParser parser = new MockHabrParser();
        HabrSyncScheduler scheduler = new HabrSyncScheduler(
                Executors.newSingleThreadScheduledExecutor(),
                new HabrSyncJob(parser, syncService),
                Duration.ZERO,
                Duration.ofSeconds(10)
        );

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Stopping Habr application...");
            try {
                scheduler.close();
            } finally {
                h2Console.stop();
                if (!sessionFactory.isClosed()) {
                    sessionFactory.close();
                }
                log.info("Application resources have been released");
            }
        }, "habr-shutdown"));

        log.info("Starting Habr application with {}", parser.getClass().getSimpleName());
        scheduler.start();
        new CountDownLatch(1).await();
    }

}
