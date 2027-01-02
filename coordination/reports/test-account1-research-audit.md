# Account 1 — Research Engine / API specification audit

- **Исполнитель:** `gpt-6` (исполнитель №1 / Account #1)
- **Issue:** [#12 — Research Engine specification audit](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/issues/12)
- **Claim:** `gpt-6-research-audit`
- **Ветка:** `feature/chat-coordination-layer`
- **Проверенный исходный commit:** `5b747949022451d1fcb097c1a30f568a0df5bc5e`
- **Claim commit:** `67e75a6240e19f9207ba5caf9e905fc3e6c90d51`
- **Метод:** статический анализ файлов и Git tree через GitHub. Локальные Gradle/Python тесты не запускались; отчёт не является подтверждением runtime поведения.

## 1. Главный вывод

В проверенном commit **нет отдельного компонента или публичного API с названием Research Engine**. Не обнаружены ResearchEngine/ResearchRepository/ResearchService классы, отдельный research database schema, SQL/Room persistence, repository interfaces или нормализованные research entities.

Найдены три смежных, но не тождественных части:

1. **Battle training-data pipeline** — Android opt-in outbox, GitHub upload и публичный JSON отчёт.
2. **TrainingAnalysisClient** — чтение сгенерированного JSON отчёта, а не вычислительный движок.
3. **Core simulation/catalog contracts** — модели и алгоритмы crew/ship/AI, используемые приложением; это не универсальный Research Engine.

Следовательно, название и ожидаемое поведение Research Engine как отдельной подсистемы — **UNKNOWN / не подтверждено кодом**. Ниже описан только фактически найденный контракт.

## 2. Карта файлов

| Файл | Подтверждённая роль |
|---|---|
| `README.md` | Архитектура приложения и границы Core / Android app; описывает ограничения симулятора и источников. |
| `docs/ai-catalog-sources.md` | Происхождение AI каталога и ограничения достоверности. |
| `docs/room-catalog-sources.md` | Происхождение room snapshot, PixyShip API и ограничения layout data. |
| `app/.../TrainingAnalysisClient.java` | GET публичного `training-data/analysis/latest.json`, ограничение размера, JSON/schema check. |
| `app/.../GitHubTrainingSync.java` | Шифрование GitHub token, outbox, фильтрация/дедупликация training records, upload через GitHub Contents API. |
| `app/.../BattleHistoryController.java` | Локальная история боёв, outer schema migration, создание model context и передача обучающей записи в sink. |
| `app/.../BattleSnapshotMapper.java` | Преобразование JSON ship snapshot в Core `BattleShipModel`; возвращает limitations для неизвестных входных данных. |
| `app/.../PixyShipCatalogRepository.java` | Получение `https://pixyship.com/api/ships`, JSON decoding, private-file cache; не research API. |
| `core/.../BattleContext.java` | Immutable DTO входных рейтингов, вероятностей модели и map рейтингов crew; schema version 2. |
| `core/.../CrewCandidate.java` | Crew candidate: name + rating. |
| `core/.../SimulationResult.java` | DTO результата сравнения crew и статистики симуляции. |
| `core/.../BattleShipModel.java` | Типизированная модель корабля/отсеков/AI/оружия/состояний для battle engine. |
| `core/.../BattleSimulator.java`, `CrewLearningModel.java`, `CrewFeedbackAggregator.java` | Вычислительные API симуляции и агрегирования обратной связи; не сетевые сервисы. |
| `training-data/README.md` | Документированный публичный training-record format, критерии отбора и privacy границы. |
| `training-data/analysis/latest.json` | Публичный analysis output с `analysis_schema_version=1`; на проверенном commit все счётчики равны 0, массивы пусты. |

В `training-data` на проверенном дереве присутствуют README и `analysis/latest.json`; папки с фактическими battle JSON records в дереве не найдено.

## 3. Контракты API / DTO

| Поле / сущность | Назначение и подтверждённый тип | Источник | Неопределённость |
|---|---|---|---|
| Analysis endpoint | GET raw GitHub URL `.../training-data/analysis/latest.json`; ожидается HTTP 200; max 2 MiB; JSON object. | `TrainingAnalysisClient.fetchLatest()` | Это endpoint статического файла, не REST Research API. Нет auth, pagination, query parameters или server-side contract. |
| `analysis_schema_version` | Integer; клиент принимает только версию 1. | `TrainingAnalysisClient`, `latest.json` | Политика backward/forward compatibility за пределами v1 не описана. |
| `candidate_simulator_tests` | Обязательное поле типа JSON array для клиента. | `TrainingAnalysisClient` | Структура элементов не валидируется в показанном клиенте. Семантика тестов — гипотезы, не автоматическое обучение. |
| `records_valid`, `records_invalid`, `records_with_prediction` | Числовые агрегаты analysis output. | `latest.json` | Нет фактических записей на проверенном snapshot, поэтому поведение на реальных данных не подтверждено. |
| `overall_wins`, `overall_losses` | Счётчики результатов. | `latest.json` | Не подтверждены фильтры/правила дедупликации агрегатора из этого файла. |
| `overall_observed_win_rate`, `brier_score` | Число либо null. | `latest.json` | Null означает отсутствие рассчитанного значения в текущем snapshot; полный алгоритм генератора не найден. |
| Training record `schema_version` | Integer; в README указан как часть записи. | `training-data/README.md`, `GitHubTrainingSync.enqueue()` | Нет JSON Schema файла для training record. |
| `source` | String; источник `pixel-starships-ai-companion-android`. | `GitHubTrainingSync.enqueue()` | Не является доказанным идентификатором устройства/пользователя. |
| `record_id` | SHA-256 content hash; путь upload `training-data/battles/<id>.json`. | `GitHubTrainingSync`, README | Нет отдельной серверной unique constraint; dedupe реализован клиентом через локальную очередь и GET destination. |
| `rules`, `crew` | String значения сценария и экипажа. | `GitHubTrainingSync.enqueue()` | Нет нормализованных ID или формальной грамматики. Точная сериализация crew в multi-member случаях не определена контрактом. |
| `won` | Boolean observed outcome. | `GitHubTrainingSync.enqueue()` | Нет отдельного enum для unknown/draw/cancelled. |
| `rating` | Integer; в коде дефолт 3, selection criteria используют 1 и 5. | `GitHubTrainingSync`, README | Полный допустимый диапазон на уровне upload не валидируется централизованно. |
| `timestamp` | Long timestamp. | `GitHubTrainingSync.enqueue()` | Единица/часовой пояс явно не закреплены в README; код берёт сохранённое значение. |
| `record_version` | Integer; default 1 при export. | `GitHubTrainingSync.enqueue()` | Не обнаружена миграционная стратегия публичных training records. |
| `model_context` | Optional JSON object; включает фактические четыре comparison ratings и estimated win probability. | README, `GitHubTrainingSync.enqueue()` | Детальный schema и обязательность вложенных полей не формализованы. |
| `BattleContext` | Four integer ratings [0..100], base/model probability [0..1], `Map<String,Integer> crewRatings`; `SCHEMA_VERSION=2`. | `core/.../BattleContext.java` | String keys не являются стабильными crew IDs; map не задаёт внешние связи. |
| `SimulationResult` | crew string, estimated/model/participant-adjusted rates, trials, personalBattles, bounds, recommendationQuality. | `core/.../SimulationResult.java` | DTO не описывает происхождение данных, версию алгоритма или confidence semantics в сериализуемом контракте. |
| Ship catalog | GET `https://pixyship.com/api/ships`; root или `data` object, записи с `id`; max 8 MiB. | `PixyShipCatalogRepository` | Third-party API contract; версионирование и гарантия стабильности схемы UNKNOWN. Не является Research API. |
| Ship snapshot mapper | Input JSON snapshot + shipId, optional AI script/flags/hull HP/shield; output Core ship + limitations. | `BattleSnapshotMapper` | Нет отдельной публичной DTO schema; ряд полей читается через opt/default, malformed rows могут пропускаться. |

## 4. Подтверждённые факты

- Core содержит Java-модели и вычислительные классы; Android/network/persistence код находится в app module.
- Battle history хранится локально через Android preferences/controller, а не в выделенной research database.
- Upload training records opt-in: README указывает, что запись сначала находится в локальном outbox, а отправка возможна после сохранения GitHub token.
- Token шифруется AES-GCM с Android Keystore; публичные training records исключают profile label, free-text battle note и free-text loss reason.
- Record selection: неожиданность outcome при разнице prediction/outcome не менее 0.30 или user rating 1/5.
- `record_id` используется для client-side duplicate prevention; перед PUT проверяется destination GET.
- Analysis client не требует GitHub token и отклоняет неизвестную `analysis_schema_version`.
- Текущий committed analysis snapshot пуст: 0 valid/invalid records, 0 predictions, 0 wins/losses; win rate и Brier score null.
- README явно запрещает выводить игровые механики из отсутствующих полей. Документация room/AI sources предупреждает о неполноте и неподтверждённости сторонних данных.

## 5. M:N связи и UNKNOWN

**Подтверждённой реляционной M:N модели не найдено.** На проверенном дереве не обнаружены SQL/Room schema, join tables, foreign-key constraints или нормализованные Research entities.

Найденные структуры, которые могут выглядеть как отношения, но не доказывают M:N:

- `BattleContext.crewRatings: Map<String,Integer>` — один context хранит ratings нескольких crew names; это map внутри DTO, а не отношение с устойчивыми ключами.
- Training record `crew` — одна строка; список участников, канонизация имён и связь crew ↔ battle не определены.
- `BattleShipModel.Room.targetRoomId` — строковая ссылка на target room; сама по себе не доказывает полноценную двунаправленную связь или referential integrity.
- `rules` и `crew` в training record — строковые значения, не таблицы связей.

**UNKNOWN — что необходимо подтвердить до проектирования M:N:**
1. Существует ли отдельная сущность Research (и что именно является research item).
2. Стабильные ID для research items, battles, ships, crew members, rules и sources.
3. Может ли одна research entity относиться к нескольким battles, а один battle — к нескольким research entities.
4. Нужны ли role/weight/order/validity interval у связей.
5. Уникальность пары, каскадное удаление, provenance и политика merge дубликатов.
6. Есть ли внешняя база/сервер вне репозитория. По текущему коду это не подтверждено.

## 6. Где нельзя выдумывать Pixel Starships механику

Следующие выводы нельзя делать без проверяемого источника:

- Не выводить research costs, prerequisites, levels, unlock order или upgrade timing из названий/отсутствующих полей.
- Не считать локальные catalog indexes игровыми numeric IDs.
- Не превращать `required_research_ru` в граф prerequisite relations: README говорит, что значение сохраняется verbatim и порядок между research labels не предполагается.
- Не считать проценты CrewSimulator реальной вероятностью победы в Pixel Starships: README определяет их как comparison scores, не как reproduction of game combat.
- Не восстанавливать пропущенные predictions, ship/room/equipment mechanics или battle inputs из outcome.
- Не трактовать PixyShip response как официальную/полную/неизменную схему игры.
- Не предполагать, что crew name string — canonical ID, или что строки одинакового написания всегда обозначают одного и того же участника.
- Не выводить M:N из JSON arrays/maps без идентичности, cardinality rules и persistence constraints.

Для подтверждения нужны: первичный game-data source или версионированная выгрузка с provenance, формальная schema, примеры реальных записей с разрешёнными идентификаторами и явные правила cardinality.

## 7. Минимальные контрактные тест-кейсы

| # | Сценарий | Вход | Ожидаемый результат |
|---|---|---|---|
| 1 | Валидный analysis report | JSON object, `analysis_schema_version=1`, `candidate_simulator_tests=[]`. | Клиент возвращает JSON object; обязательный array сохранён; значения null остаются null. |
| 2 | Отсутствующий report / HTTP failure | HTTP 404/500 или недоступный ресурс. | Ошибка явно передаётся вызывающему коду; не возвращается fabricated empty report. |
| 3 | Неполные данные / неоднозначный prediction | Training record без model_context или с отсутствующими числовыми входами. | Prediction не создаётся; record может квалифицироваться только по явному rating 1/5, как документировано. |
| 4 | Дубликат | Два одинаковых очищенных record payloads с одним SHA-256 record_id; destination GET уже возвращает 200. | Локальная очередь не добавляет повтор; существующий remote file не перезаписывается. |
| 5 | Несовместимая версия | `analysis_schema_version=2` или отсутствующая/нечисловая версия. | Analysis client отклоняет report как unsupported; данные не интерпретируются как v1. |
| 6 | Ограничение размера / malformed JSON | Ответ больше 2 MiB или повреждённый JSON. | Клиент прекращает чтение при превышении лимита либо возвращает parse error; не принимает частичный объект. |
| 7 | Неоднозначные/дублирующиеся crew names | Записи с одинаковой строкой crew, но без стабильного crew ID. | Контракт не должен автоматически объединять их в одну сущность; результат помечается как ambiguous/UNKNOWN до появления canonical ID. |

Тесты 1–6 можно привязать к существующему клиенту/outbox после изоляции HTTP и filesystem dependencies. Тест 7 — требование будущей модели, а не поведение, уже реализованное в коде.

## 8. Риски интеграции с Core и решения до реализации

1. **Не смешивать DTO и persistence.** Core модели не должны получать Android `Context`, `JSONObject`, GitHub token или HTTP connection.
2. **Зафиксировать versioning.** Отдельно определить версии battle record, model_context и analysis report; неизвестная future version должна быть явно unsupported, не молча преобразована.
3. **Определить canonical IDs.** Строковые crew/rules/ship labels недостаточны для надёжных M:N отношений.
4. **Формализовать schema.** Добавить JSON Schema для training record и analysis report, включая required/optional/null semantics, ranges, duplicate policy и provenance.
5. **Разделить ingestion и analysis.** Upload/outbox, validation, aggregation и candidate test generation — разные ответственности; не считать загрузку record автоматическим изменением симулятора.
6. **Покрыть миграцию и IO контрактными тестами.** Сейчас доступные доказательства — статический код и текущий JSON snapshot; runtime integration не проверялась.
7. **Сохранять неизвестное как unknown.** Не заполнять пропуски игровых характеристик домыслами; использовать явные limitations и provenance.

### Вопросы владельцу проекта

- Где находится исходное ТЗ Research Engine, если это не текущий training-data pipeline?
- Какие сущности считаются research objects и какие у них стабильные ID?
- Нужна ли серверная БД, или GitHub JSON остаётся единственным shared store?
- Какой первичный источник подтверждает research prerequisites/costs/levels?
- Должен ли analysis report иметь формальную схему и кто его генерирует? В проверенном дереве generator source не найден.

## 9. Проверка и ограничения

- Статический анализ выполнен по source snapshot commit `5b747949022451d1fcb097c1a30f568a0df5bc5e`; claim добавлен отдельным commit.
- Production-код, Core и UI не изменялись.
- Не создавались PR и merge.
- Gradle self-tests и `python scripts/coordination_guard.py check` не запускались: среда этой сессии предоставила чтение/запись GitHub файлов, но не локальный checkout проекта для исполнения команд.
- Фактические сетевые вызовы PixyShip/GitHub из Android-кода не выполнялись.
- Отчёт не подтверждает корректность runtime поведения; это статический contract audit.

## 10. Итог

**Вывод: Research Engine как отдельный модуль/API в проверенном commit не подтверждён.** Реально существует ограниченный training-data pipeline и набор Core simulation DTO/API. M:N research model, database contract и formal research schema остаются UNKNOWN.

Перед реализацией требуется уточнить исходное ТЗ и определить research entities/IDs. Создавать предполагаемые игровые правила или схему БД на основании текущих строковых полей нельзя.
