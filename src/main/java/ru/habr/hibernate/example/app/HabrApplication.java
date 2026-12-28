package ru.habr.hibernate.example.app;

import lombok.extern.slf4j.Slf4j;
import org.h2.tools.Server;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.parser.HabrApiParser;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.parser.MockHabrParser;
import ru.habr.hibernate.example.repository.AuthorRepository;
import ru.habr.hibernate.example.repository.CategoryRepository;
import ru.habr.hibernate.example.repository.PublicationRepository;
import ru.habr.hibernate.example.scheduler.HabrSyncJob;
import ru.habr.hibernate.example.scheduler.HabrSyncScheduler;
import ru.habr.hibernate.example.service.HabrSyncService;

import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

@Slf4j
public class HabrApplication {

    private HabrApplication() {
    }

    public static void main(String[] args) throws InterruptedException, SQLException {
        HabrParser parser = createParser();
        String configurationFile = System.getProperty("hibernate.config", "hibernate.cfg.xml");
        Configuration configuration = new Configuration().configure(configurationFile);
        SessionFactory sessionFactory = configuration.buildSessionFactory();

        Server h2Console = null;
        Server h2TcpServer = null;
        try {
            boolean h2ConsoleEnabled = isH2Configuration(configuration)
                    && Boolean.parseBoolean(System.getProperty("habr.h2-console.enabled", "true"));
            if (h2ConsoleEnabled) {
                String port = System.getProperty("habr.h2-console.port", "8082");
                h2Console = Server.createWebServer("-web", "-webPort", port).start();
                log.info("H2 console is available at {}", h2Console.getURL());

                h2TcpServer = Server.createTcpServer("-tcp", "-tcpPort", "9092").start();
                log.info("H2 TCP server is available at {}", h2TcpServer.getURL());
            }
        } catch (SQLException | RuntimeException exception) {
            if (h2Console != null) {
                h2Console.stop();
            }
            try {
                sessionFactory.close();
            } catch (RuntimeException closeException) {
                exception.addSuppressed(closeException);
            }
            throw exception;
        }
        Server console = h2Console;
        Server tcpServer = h2TcpServer;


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
                try {
                    if (console != null) {
                        console.stop();
                    }
                } finally {
                    try {
                        if (tcpServer != null) {
                            tcpServer.stop();
                        }
                    } finally {
                        if (!sessionFactory.isClosed()) {
                            sessionFactory.close();
                        }
                        log.info("Application resources have been released");
                    }
                }
            }
        }, "habr-shutdown"));

        log.info("Starting Habr application with {}", parser.getClass().getSimpleName());
        scheduler.start();
        new CountDownLatch(1).await();
    }

    static HabrParser createParser() {
        return createParser(System.getProperty("habr.parser", "api"));
    }

    static HabrParser createParser(String parserType) {
        if (parserType == null) {
            throw new IllegalArgumentException("habr.parser must not be null");
        }
        if (parserType.equalsIgnoreCase("mock")) {
            return new MockHabrParser();
        }
        if (parserType.equalsIgnoreCase("api")) {
            return new HabrApiParser();
        }
        throw new IllegalArgumentException("Unknown habr.parser value: " + parserType);
    }

    static boolean isH2Configuration(Configuration configuration) {
        String driver = configuration.getProperties()
                .getProperty("hibernate.connection.driver_class", "");
        String url = configuration.getProperties()
                .getProperty("hibernate.connection.url", "");
        return driver.equals("org.h2.Driver") || url.startsWith("jdbc:h2:");
    }

}
