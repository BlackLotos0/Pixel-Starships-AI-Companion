# Account 2 — Android Core contract audit

- **Исполнитель:** `openai_gpt6` (ИИ №2 / Account #2)
- **Issue:** [#13 — Android Core contract audit](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/issues/13)
- **Claim:** `openai-gpt6-core-audit`
- **Проверенная ветка:** `feature/chat-coordination-layer`
- **Проверенный commit:** `260c6f7f07c5b1dbdf998e08809acfb8e1e0013c`
- **Исходный код до регистрации claim:** `b2825598d8a77f084c94b42b84bcad38a10eca02`
- **Метод:** статический анализ файлов и существующих self-tests через GitHub; локальный запуск тестов не выполнен (см. ограничения).

## 1. Найденные контракты и границы модулей

### Core

В `core/` находится Java Library (Java 17), подключённая приложением через `implementation project(":core")`. В исходниках Core не обнаружены Android imports; модуль использует Java-типы и содержит вычислительную логику.

Основные типизированные модели и контракты:

- `BattleShipModel.java` — immutable-модель корабля, отсеков, AI-строк, оружия, флагов, Hull HP и Shield HP.
- `BattleContext.java` — immutable-контекст сравнения экипажа; `SCHEMA_VERSION = 2`.
- `SimulationResult.java` — результат симуляции и интервалы.
- `CrewCandidate.java`, `CrewFeedback.java`, `CrewMemberFeedback.java`, `PlayedCrewPair.java` — модели участников и обратной связи.
- `BattleSimulator.java`, `CrewExperimentRunner.java`, `CrewFeedbackAggregator.java`, `CrewLearningModel.java` — вычислительные API.
- `BattleHistoryProfileMatcher.java`, `EnergyBalanceCalculator.java`, `ShipPlacementValidator.java`, `AiRuleCatalog.java`, `AiScriptAudit.java`, `ShipBattleEngine.java` — правила и алгоритмы.

**Provider/repository interfaces в Core не обнаружены.** Нет отдельного Core persistence provider или сериализатора для snapshot/history. Граница хранения проходит в Android-модуле:
- `AppPreferencesStore.java` — конкретная обёртка над Android `SharedPreferences`, не интерфейс.
- `BattleHistoryController.java` — хранение и миграция истории через `AppPreferencesStore`, также связан с Android UI.
- `PixyShipCatalogRepository.java` — конкретный Android/network/cache класс; принимает `Activity`, `Spinner`, `TextView`.
- `BattleSnapshotMapper.java` — Android-side преобразование `JSONObject` в Core `BattleShipModel`.

Это означает, что Core сам по себе не зависит от UI, но persistence/provider contract не выделен в Core и не покрыт отдельными contract tests.

## 2. Контрактная проверка

| Сценарий | Поведение по реализации | Наличие теста | Вывод / пробел |
|---|---|---|---|
| Nullable / unknown fields | В `BattleShipModel` неизвестные числовые характеристики представлены nullable-значениями; null flags заменяются на `BattleFlags.unknown()`. `BattleContext` фильтрует null и недопустимые значения из ratings map. | Есть тесты валидации ratings/probability; отдельного теста nullable полей модели и очистки ratings map не найдено. | Основная семантика unknown реализована, но contract coverage неполный. |
| Отсутствующий snapshot / отсутствующие записи | `BattleSnapshotMapper.map(null,...)` возвращает null ship с limitation; отсутствующий `rooms` трактуется как пустой массив. `BattleShipModel` превращает null rooms в пустой immutable list. | Self-tests покрывают пустые списки в некоторых вычислительных API, но mapper и persistence read не тестируются. | Нет тестов для missing/null snapshot, отсутствующего массива rooms, null/не-объектных элементов и повреждённого JSON. |
| Неизвестная версия | `BattleContext.SCHEMA_VERSION=2`; `BattleHistoryController.getHistory()` повышает outer `schema` и `record_version`, если они меньше 2. | `CoreSelfTest.validatesVersionedBattleContext()` проверяет v2-константу и значения; теста реальной миграции нет. | Неизвестные будущие версии не отвергаются и не изолируются явно; inner `ctx.schema` не проверяется при чтении. |
| Пустые коллекции | Null/empty rooms превращаются в пустой список. `CrewExperimentRunner` и pair simulation отвергают пустой вход; некоторые другие API имеют свои правила. | Есть проверки пустого experiment batch и пустого explicit pair list. | Поведение различается по API, но тесты не проверяют общий DTO/read contract. |
| Дубликаты | `BattleShipModel` отвергает повторяющиеся room instance IDs. `BattleSimulator.compareCrewPairs` удаляет повторные пары по ключу. | Повтор пары покрыт; duplicate room IDs не обнаружен среди self-tests. | Нужен тест duplicate room IDs и сохранения исходных данных после отказа. |
| Конфликтующие / отсутствующие links | `Room.targetRoomId` сохраняется как строка; модель не проверяет, что target ID существует в целевом корабле. При стрельбе engine выдаёт unsupported event, если target отсутствует или уничтожен. | Есть тесты выбора уникальной цели AI; отдельного теста dangling/stale targetRoomId при создании модели не найдено. | Валидация ссылок отложена до runtime; это допустимо только если UI/reporting явно показывает unresolved link. Нет contract test для dangling link. |

## 3. Snapshot / migration v1 → v2

Найдены два связанных, но разных уровня версии:

1. `BattleContext.SCHEMA_VERSION = 2` в Core.
2. Поля `schema` и `record_version` у сохранённой записи истории боя в Android `BattleHistoryController`.

Новая запись истории создаётся с outer `schema=2` и `record_version=2`. Контекст `ctx` сохраняет `schema=BattleContext.SCHEMA_VERSION`, четыре входных рейтинга, `base_probability` и ratings участников.

В `BattleHistoryController.getHistory()` реализована миграция старого `model_context` в `ctx`:
- `your_attack/your_defense/enemy_attack/enemy_defense` копируются в новые имена;
- `model_win_probability` переносится в `base_probability`;
- `ratings` копируются или заменяются пустым объектом;
- старое значение записывается в `predicted`, если поле отсутствует;
- outer `schema` и `record_version` повышаются до 2.

### Пробелы миграции

- Миграция находится внутри UI/controller класса; нет отдельного pure-Java migrator, который можно было бы покрыть unit/contract tests.
- Если `ctx` уже существует, но имеет старую/неизвестную/повреждённую внутреннюю schema, legacy conversion не выполняется и inner schema не проверяется.
- Любая outer version ниже 2 (включая отсутствующую) маркируется как 2 без проверки полноты/валидности записи.
- Future versions (>2) не обрабатываются явно: код оставляет их без миграции, а downstream reader продолжает читать поля через `opt*` fallback.
- Не проверяется конфликт, когда одновременно присутствуют `ctx` и `model_context`; приоритет молча отдаётся `ctx`.
- Нет migration tests на повторный запуск, частичные поля, неверные типы, out-of-range probability, пустые ratings, смешанные версии и будущую версию.

**Оценка:** базовая миграция legacy `model_context` → `ctx` реализована, но доказательств безопасной обработки всех v1→v2 и неизвестных версий нет. В частности, тест `validatesVersionedBattleContext()` проверяет только Core object, а не сериализованную запись и её миграцию.

## 4. Тестовое покрытие и команды

Единственный Core test source — `core/src/test/java/com/blacklotos0/pixelstarships/core/CoreSelfTest.java`. Это ручной self-test runner с `main()`, а не набор JUnit contract tests. `core/build.gradle` объявляет задачу `selfTest` типа `JavaExec`, зависящую от `testClasses`.

В main() перечислены проверки геометрии, энергии, AI catalog/audit, scenario history, profile matching, BattleContext v2, crew learning, deterministic battle engine, shields, armor, reload/cooldown и др. Проверки охватывают много алгоритмических инвариантов, но не тестируют Android persistence/JSON migration и mapper.

**Команды, рекомендованные проектом для Core:**
- `./gradlew :core:selfTest` — основной Core self-test runner.
- `./gradlew :core:test` — стандартная Gradle test task; сама по себе не запускает `CoreSelfTest.main()`.

**Фактический запуск:** не выполнен. Попытка получить checkout для запуска завершилась ошибкой DNS: `Could not resolve host: github.com`. В доступной среде есть чтение файлов GitHub, но нет локального checkout Gradle-проекта. Поэтому нельзя заявлять, что тесты прошли или упали.

Также не выполнена команда `python scripts/coordination_guard.py check`: guard требует локальный checkout с актуальной доской claims; такой checkout в среде не доступен. Конфликт claims оценён по прочитанному board snapshot: существующая запись `coordinator-hardening` имеет terminal status `completed`; активный конфликт exclusive action не обнаружен.

## 5. Дефекты и рекомендации

### Medium — миграция и версия не имеют contract-test покрытия
Вынести преобразование history record в отдельный pure-Java migrator/codec (или минимально изолированный класс без Android UI) и добавить тесты v1→v2: корректная legacy запись, частичная запись, повреждённые типы, повторный запуск, одновременно присутствующие `ctx` и `model_context`, неизвестная future version.

### Medium — версия внутреннего `ctx` не проверяется
Перед чтением `ctx` проверять `ctx.schema`. Для версии выше поддерживаемой — сохранять запись без destructive rewrite и явно помечать её unsupported; не трактовать неизвестную схему как v2 по набору совпадающих полей.

### Low — отсутствует проверка dangling target links на уровне модели
Либо добавить явную проверку связей после сборки обоих ship models, либо документировать, что target ID может быть временно unresolved, и гарантировать диагностическое событие. Добавить тест на несуществующий target ID.

### Low — mapper silently skips / defaults malformed input
`BattleSnapshotMapper` пропускает не-объектные room rows, использует opt* defaults для ряда полей и глушит исключения при загрузке asset catalogs. Рекомендация: сохранить диагностические limitations для malformed row / failed catalog load и покрыть mapper тестами в Android test source.

## 6. Итог

- **Статический аудит:** выполнен по commit `260c6f7f07c5b1dbdf998e08809acfb8e1e0013c`.
- **Production/Core изменения:** не выполнялись.
- **Отчёт:** этот файл.
- **Тесты и guard:** не запускались по причине отсутствия локального checkout и недоступности DNS для GitHub clone.
- **Итоговая рекомендация:** **готово после исправлений** — базовые Core модели и алгоритмические self-tests существуют, но миграция history v1→v2 и persistence contract остаются без автоматического тестирования; обработку future/partial schemas следует укрепить.
