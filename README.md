# HibernateHabr — лабораторная работа № 5

Проект объединяет лабораторную работу № 5 по Java и лабораторную работу № 5 по тестированию ПО.
- [Отчёт покрытия JaCoCo](https://ybrbc.github.io/HibernateHabr/)

Реализовано:

- Maven-проект под Java 25 с Hibernate ORM и Lombok;
- сущности `Publication`, `Info`, `Author`, `Category` и `Comment`;
- связи `OneToOne`, `ManyToOne`, `OneToMany` и `ManyToMany`;
- методы синхронизации двусторонних связей;
- `equals()` и `hashCode()` с учётом генерируемого БД идентификатора;
- базовый и специализированные репозитории;
- DTO и `PublicationMapper`;
- `HabrSyncService` с поиском и обновлением существующих записей и откатом транзакции при ошибке;
- контракт `HabrParser`, реальный `HabrApiParser` и `MockHabrParser` для локальной разработки;
- парсинг страниц Habr API, статей, авторов, хабов и комментариев первого уровня;
- fixture-тесты сетевого парсера на локальном HTTP-сервере без обращения к Habr;
- отдельный планировщик с защитой от остановки после ошибки одного цикла;
- модульные, интеграционные и scheduler-тесты;
- раздельные штатный и ошибочный логи (`logs/app.log`, `logs/error.log`);
- конфигурация H2 для приложения, H2 для тестов и заготовка конфигурации PostgreSQL.

Сетевой парсер подключён через Habr API. Он использует `HttpClient`, Jackson и Jsoup; модели ParseLib не протекают в сущности Hibernate. Помимо данных публикации парсер запрашивает карточку каждого автора по `https://habr.com/kek/v2/users/{alias}/card` и сохраняет `rating` и `followStats.followersCount`. Карточка кешируется в пределах одного прохода, поэтому для нескольких статей автора выполняется только один дополнительный запрос. Если запрос карточки временно недоступен, публикация обрабатывается дальше, а ранее сохранённые метрики не перезаписываются. Если карточка успешно загружена, но API явно вернул `null`, значение в БД очищается. Аналогично, старые комментарии заменяются только при успешном получении списка: ошибка API или отключённая загрузка комментариев не трактуются как пустой список.

## Структура проекта

```text
HibernateHabr/
├── pom.xml
├── README.md
├── .editorconfig
├── lombok.config
├── docker-compose.yml                 # PostgreSQL для задания 12
├── .github/
│   └── workflows/ci.yml               # Maven, H2/PostgreSQL tests, JaCoCo, Pages
└── src/
    ├── main/
    │   ├── java/ru/habr/hibernate/example/
    │   │   ├── app/                    # запуск и сборка зависимостей
    │   │   ├── dto/                    # результат парсинга
    │   │   ├── entity/                 # Hibernate-сущности
    │   │   ├── mapper/                 # DTO -> Entity
    │   │   ├── parser/                 # контракт и MockHabrParser
    │   │   ├── repository/             # CRUD и специализированные запросы
    │   │   ├── scheduler/              # один цикл и периодический запуск
    │   │   └── service/                # транзакционная синхронизация
    │   └── resources/
    │       ├── hibernate.cfg.xml       # H2 In-Memory для приложения
    │       ├── hibernate-postgresql.cfg.xml
    │       └── logback.xml
    └── test/
        ├── java/ru/habr/hibernate/example/
        │   ├── app/
        │   ├── dto/
        │   ├── entity/
        │   ├── mapper/
        │   ├── repository/
        │   ├── service/
        │   ├── integration/
        │   ├── parser/
        │   └── scheduler/
        └── resources/
            └── hibernate-test.cfg.xml  # отдельная H2 in-memory DB
```

## Требования и версии

- JDK 25.
- Apache Maven 3.10.3.
- Для интеграционных тестов отдельная установка СУБД не нужна: используется H2 In-Memory.
- Docker Engine + Docker Compose и PostgreSQL 17 нужны только для проверки задания 12.


Основные версии библиотек зафиксированы в `pom.xml`:

| Инструмент | Версия | Назначение |
|---|---:|---|
| Hibernate ORM | 7.4.18.Final | ORM, сессии, транзакции и связи сущностей |
| H2 | 2.5.252 | In-Memory БД приложения и тестов, веб-консоль |
| Lombok | 1.18.48 | Генерация boilerplate-кода |
| Jsoup | 1.24.1 | Разбор HTML Habr |
| Jackson Databind | 2.23.1 | Чтение JSON ответов Habr API |
| Logback | 1.6.10 | Логирование в консоль и файлы |
| JUnit Jupiter | 6.1.3 | Тестовый фреймворк Jupiter (аннотации `org.junit.jupiter.api`) |
| Mockito JUnit Jupiter | 5.25.0 | Mock/Spy и Mockito extension для unit-тестов |
| PostgreSQL JDBC | 42.7.15 | Драйвер для необязательного задания 12 |
| JaCoCo | 0.8.16 | Отчёт покрытия тестами |

Проверить окружение:

```bash
java -version
mvn -version
docker compose version
```

## Сборка и тесты

```bash
mvn clean test
```

Отдельные классы тестов описаны в README-файлах рядом с ними. Набор включает 52 тестовых метода: 51 сценарий выполняется локально с H2/локальным HTTP-сервером, ещё один условный integration test проверяет PostgreSQL при наличии `HABR_POSTGRES_URL`. Есть unit-тесты DTO и маппера, сервисные тесты с Mockito, интеграционные тесты Hibernate + H2, CRUD-тесты репозиториев, проверки Entity/двусторонних связей, парсера, bootstrap и планировщика. Результат последнего локального прогона и его ограничения приведены в `docs/test-report.md` (51 passed, 1 PostgreSQL skipped).

Полная проверка и формирование JaCoCo:

```bash
mvn clean verify
```

Сборка не пройдёт, если общее покрытие ниже 80% инструкций или 45% ветвлений. CI устанавливает Apache Maven 3.10.3, Microsoft OpenJDK 25 и поднимает PostgreSQL 17 для условного integration test. После успешного push в `main` HTML-отчёт JaCoCo публикуется в GitHub Pages.

Отчёт покрытия JaCoCo:

```bash
mvn clean verify
```

После выполнения отчёт будет находиться в `target/site/jacoco/index.html`.

Запуск с реальным Habr API-парсером (по умолчанию, первый цикл выполняется сразу, далее раз в 10 секунд):

```bash
mvn exec:java
```

Настройки парсера можно передать системными свойствами:

```bash
mvn exec:java -Dhabr.parser.start-page=1 -Dhabr.parser.end-page=2 -Dhabr.parser.per-page=20
```

`habr.parser.fetch-comments=true` включает получение комментариев первого уровня. Базовый URL карточек пользователя можно переопределить через `habr.users.api.url` (по умолчанию `https://habr.com/kek/v2/users`). Для повторяемого локального запуска без сети можно выбрать заглушку:

```bash
mvn exec:java -Dhabr.parser=mock
```

По умолчанию используется `src/main/resources/hibernate.cfg.xml`: H2 In-Memory база `habrdb` с `create-drop`. Веб-консоль H2 запускается локально на `http://localhost:8082` (логин/пароль `user`/`user`). Таблицы создаются при запуске и удаляются при корректном закрытии приложения. Консоль привязана к loopback-интерфейсу и не открывает доступ к БД по сети.

Для выбора конфигурации PostgreSQL:

```bash
mvn exec:java -Dhibernate.config=hibernate-postgresql.cfg.xml
```

H2 web-консоль запускается только при H2-конфигурации. Её можно отключить свойством `-Dhabr.h2-console.enabled=false`, порт изменить через `-Dhabr.h2-console.port=8083`.

Перед запуском PostgreSQL нужно поднять контейнер:

```bash
docker compose up -d
```

Остановить его:

```bash
docker compose down
```

## Принятые решения

1. `Publication.info` — обратная сторона `OneToOne`; внешний ключ хранится в `infos.publication_id`.
2. `Publication.author` владеет `ManyToOne`; `Author.publications` — обратная коллекция.
3. `Publication.categories` владеет `ManyToMany`; связующая таблица — `publication_categories`.
4. `Info.fullTextUrl` уникален и используется как стабильный ключ поиска статьи при повторной синхронизации.
5. Автор ищется по `nickname`, категория — по `slug`; поэтому общие авторы и категории не дублируются. Комментарии синхронизируются по `externalId`: совпавшие записи обновляются, новые добавляются, отсутствующие в успешно загруженном полном результате удаляются. Ошибка или отключение загрузки комментариев не трактуется как пустой список и не удаляет старые записи.
6. Одна статья обрабатывается в одной транзакции. Ошибка приводит к rollback только этой статьи; синхронизация переходит к следующей записи и логирует пропуск.
7. `equals()` сравнивает сущности по ненулевому ID, а `hashCode()` использует постоянное значение класса. Это позволяет не потерять объект в `HashSet`, когда Hibernate присваивает ему ID.
8. `HabrApiParser` читает страницы Habr API, преобразует данные в DTO приложения, загружает карточки авторов (рейтинг и число подписчиков) и комментарии первого уровня. Карточка пользователя запрашивается по его `alias` один раз за проход парсера. Флаги `profileLoaded` и `commentsLoaded` отличают успешно полученные данные (включая явные `null`/пустой список) от сбоя или отключённого запроса. `MockHabrParser` остаётся для локального воспроизводимого запуска; число просмотров меняется между циклами.
9. Планировщик использует `scheduleWithFixedDelay`: следующий цикл начинается через заданный интервал после завершения предыдущего. Исключение одного цикла логируется и не останавливает последующие запуски.
10. Для тестов используется отдельная БД `habr_test` с `create-drop`; тесты не обращаются к сети.
