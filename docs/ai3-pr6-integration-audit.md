# ИИ №3 — аудит интеграции PR #3, #4, #6, #10, #23, #24, #25 и #33

Основа интеграции: `feature/chat-coordination-layer` (PR #6). Рабочая ветка: `integration/pr6-functional-port`.

## INT-01 — PR #3: подписи команд в редакторе
- **Доказательство:** исходный PR меняет формирование `display` в `MainActivity`; после рефакторинга редактор находится в `AiEditorController`.
- **Последствие:** перенос старого файла целиком затёр бы изменения PR #33 и crash recovery.
- **Решение:** перенесено точечно в `AiEditorController`: пользовательская подпись не содержит внутренний C/A код; список сценария показывает отсек, но скрывает технические коды.
- **Статус:** код перенесён; latest-head CI `52600509769` прошёл Gradle tests/build, schema contract, APK package verification и публикацию debug APK; emulator smoke test ещё выполняется.

## INT-02 — PR #3: диагностика повторяющихся условий и неподтверждённой семантики
- **Доказательство:** PR #3 различает повтор точной пары и повтор условия с другим действием, а также проверяет `condition_semantics_verified` и `action_semantics_verified`.
- **Последствие:** единое сообщение о повторении скрывает разницу между дублем и разными действиями; каталог сам по себе не подтверждает игровое поведение.
- **Решение:** структурированный `StrategyAnalyzer` выдаёт отдельные `DUPLICATE_RULE_PAIR`, `REPEATED_CONDITION`, `UNVERIFIED_CONDITION_SEMANTICS` и `UNVERIFIED_ACTION_SEMANTICS` с номером строки.
- **Статус:** перенесено; CI для последнего коммита ожидается.

## INT-03 — PR #4: официальный каталог экипажа
- **Доказательство:** добавлен `official-crew-catalog.json`; проверенная структура содержит 557 персонажей, 34 коллекции, локализации и ссылки на спрайты/файлы.
- **Последствие:** без снапшота каталог не работает офлайн; повреждённые ссылки на спрайты нарушают портреты.
- **Решение:** перенесены снапшот, модели, репозиторий, синхронизация, портреты и экран каталога. Валидатор `validate_official_crew_catalog.py` прошёл: 557 персонажей и 34 коллекции.
- **Статус:** проверка данных пройдена; Android CI и ручной просмотр экрана ещё нужны.

## INT-04 — PR #4: API каталога и анализатора несовместим с существующим редактором
- **Доказательство:** PR #4 заменяет `AiRuleCatalog(List<Entry>)` на двухсписковый конструктор и меняет `StrategyAnalyzer` с анализа истории на структурированные diagnostics; существующий редактор и crew-learning используют прежние методы.
- **Последствие:** прямое копирование PR #4 ломало бы сборку и историю сценариев.
- **Решение:** добавлена обратная совместимость в `AiRuleCatalog` и `StrategyAnalyzer`; новые `AiCatalogRepository`/`AiScriptAnalysisService` используют расширенный API. Для старой истории сервис принимает явный persisted history key.
- **Статус:** портировано. В первом CI выявлена ошибка вызова конструктора `StrategyAnalyzer()`; исправлено в `b4fad455c7128b9f4ecae638e8a4982616b45296`. На текущем head CI `52600509769` компиляция, self-tests, app unit tests и APK build прошли; emulator smoke test выполняется.

## INT-05 — PR #4: локальный OCR
- **Доказательство:** PR #4 требует `ScreenshotOcrController`, `LocalOcrService`, проверку размеров изображения, pinned eng/rus model URLs и SHA-256, а также лицензии.
- **Последствие:** старый OCR в Activity не выполнял точное сопоставление с каталогом и не давал отдельного JSON-предпросмотра.
- **Решение:** контроллер подключён к текущему экрану; raw OCR и JSON-подсказки разделены, поэтому импорт в симулятор продолжает получать обычный текст. JSON не применяется автоматически. Валидатор `validate_local_ocr_assets.py` прошёл.
- **Статус:** три статических валидатора прошли, 7 unit tests каталога экипажа прошли; текущий CI собрал APK и проверил его пакет. Реальный Android-устройство/ручная OCR проверка остаётся открытой.

## INT-06 — PR #4: удаление старой модели crew learning
- **Доказательство:** PR #4 удаляет `BattleSimulator`, `CrewCandidate`, `CrewFeedback` и `SimulationResult`; PR #33 использует эти типы в обучении и сравнении экипажа.
- **Последствие:** механическое принятие удалений ломает crew learning и историю прогнозов из PR #33.
- **Решение:** эти классы и их API сохранены; из PR #4 перенесены независимые каталог/ OCR/анализаторные компоненты.
- **Статус:** удаление намеренно не переносилось. Требуется сохранить совместимость обеих подсистем.

## INT-07 — PR #4: документация
- **Доказательство:** README PR #4 утверждает, что старая модель ручных рейтингов/Monte Carlo удалена; в интеграционной ветке она нужна crew-learning из PR #33.
- **Последствие:** копирование README целиком документировало бы несуществующее состояние приложения.
- **Решение:** README PR #4 не копировался. Нужен новый согласованный текст, описывающий одновременно crew learning и официальный каталог.
- **Статус:** открыто.

## INT-08 — PR #4: Gradle plugin version
- **Доказательство:** PR #4 меняет Android Gradle Plugin с 8.7.3 на 9.5.3; settings.gradle существенных изменений не содержит.
- **Последствие:** ненужное обновление build tool увеличивает поверхность интеграционного риска и не требуется для переноса каталога.
- **Решение:** сохранена версия PR #6; OpenMP OCR dependency выделена отдельно.
- **Статус:** намеренно не переносилось; повторно оценить только при реальной несовместимости зависимости.

## INT-09 — PR #23: проверка research prerequisite
- **Доказательство:** PR #23 добавляет `availableResearchSnapshot`, `AiScriptAudit.researchAvailable` и передачу списка исследований активного профиля в симулятор.
- **Последствие:** прежняя проверка только на пустое значение ошибочно считала любое указанное исследование доступным.
- **Решение:** перенесено в `AiEditorController`, `AiScriptAudit`, `SimulatorController` и `MainActivity`; отсутствующий список трактуется fail-closed.
- **Статус:** regression test перенесён; latest-head CI `52600509769` прошёл `:core:selfTest` и `:app:testDebugUnitTest`.

## INT-10 — PR #25: частичная диагностика энергии
- **Доказательство:** PR #25 меняет `ShipBattleEngine` и `CoreSelfTest`, чтобы известные поля продолжали анализироваться при неизвестной мощности отдельного отсека.
- **Последствие:** прежнее поведение блокировало весь энергетический вывод из-за одного неизвестного значения.
- **Решение:** перенесены `ENERGY_UNCERTAIN`, частичные диагностические результаты и соответствующие self-tests.
- **Статус:** regression tests перенесены; latest-head CI `52600509769` прошёл `:core:selfTest` и `:app:testDebugUnitTest`.

## INT-11 — PR #24/#33: схема истории и crew learning
- **Доказательство:** PR #33 основан на PR #24; изменения затрагивают `BattleContext`, `BattleHistoryController`, миграцию v1, `CrewLearningModel`, `BattleSimulator` и `SimulationResult`.
- **Последствие:** объединение веток целиком привязывало бы интеграцию к конфликтующей истории PR #24 и могло переписать старые записи.
- **Решение:** исходники и тесты перенесены на PR #6 как файлы; v1 остаётся legacy без переписывания, `predicted` отсутствующий не подменяется, calibration использует только валидные прогнозы.
- **Статус:** в CI на более раннем интеграционном коммите прошли core self-test, app unit tests, debug APK build и BattleContext contract check; emulator smoke test на момент последней проверки ещё выполнялся. Для актуального коммита требуется новый успешный run.

## INT-12 — PR #10: вторая система координации
- **Доказательство:** PR #23/#25 используют ветку PR #10 и его координационные файлы; PR #6 уже содержит отдельный координационный слой.
- **Последствие:** слияние обеих систем создаёт конкурирующие claim/lock/guard правила.
- **Решение:** PR #10 coordination metadata и guard не переносились. Переносится только прикладная функциональность PR #23/#25.
- **Статус:** выполнено; PR #6 остаётся единственной базой координации этой ветки.

## INT-13 — конфликт владения build-файлами
- **Доказательство:** активный claim `gpt-6-offline-catalog` на PR #6 включает `app/build.gradle` и `.github/workflows/android.yml`.
- **Последствие:** эти файлы пересекаются с интеграционными изменениями Android dependency/workflow; нельзя считать их бесконфликтными до согласования.
- **Решение:** дальнейшие изменения этих файлов остановлены. Текущие hunks должны быть сверены с владельцем claim; не вливать ветку до согласования.
- **Статус:** открыто, требуется координация владельца claim.

## INT-14 — Android CI constructor failure
- **Доказательство:** run `52599744581` на `eb959a64` упал в `:app:compileDebugJavaWithJavac`: `AiScriptAnalysisService` вызвал `new StrategyAnalyzer()` без обязательного `AiRuleCatalog`.
- **Последствие:** приложение не компилировалось; downstream APK/emulator шаги были пропущены.
- **Решение:** исправлен вызов на `new StrategyAnalyzer(catalog)` в `b4fad455c7128b9f4ecae638e8a4982616b45296`.
- **Статус:** исправление внесено; latest-head CI `52600509769` на `286499ebcdeb3f6aab1b386cbd3af7ef81cbb526` прошёл Gradle tests/build, schema contract и APK verification. Emulator smoke test ещё выполняется.

## Общий статус

- PR #6 используется как единственная координационная основа.
- PR #10 coordination layer не импортируется.
- Функциональность PR #23/#25 перенесена выборочно.
- Функциональность PR #24/#33 перенесена как исходники/тесты без merge их веток.
- PR #3 перенесён точечно в refactored editor/analyzer.
- PR #4 перенесён выборочно; удаления crew-learning не приняты.
- `main`, PR #24 и PR #33 не изменялись и не вливались.
- Интеграционная ветка пока не готова к merge: emulator smoke test и согласование build-файлов с активным claim ещё не завершены.


## INT-15 — Android emulator smoke-test fails after emulator boot
- **Evidence:** Android CI run `52600509769`, job `162764885652`, step 14 (`Install and launch APK on Android emulator`) ended with `failure` at `2026-12-29T19:58:38Z`. The log shows `Emulator booted.` after `adb shell getprop sys.boot_completed` returned `1`. The action then attempted `adb shell settings put global window_animation_scale 0.0` and received `cmd: Failure calling service settings: Failed transaction (2147483646)`. The step terminated with `adb` exit code 2.
- **Consequence:** APK compilation, core self-test, app unit tests, BattleContext contract verification, and APK metadata/signature verification passed, but the emulator install/launch smoke test did not complete. Runtime startup is therefore not yet validated by CI.
- **Proposed resolution:** Coordinate with the owner of `.github/workflows/android.yml` before changing the workflow. Investigate disabling the emulator action's automatic animation-setting step or adding a bounded ADB service-readiness/retry workaround; then rerun the Android CI and require the emulator step to pass. Do not treat emulator boot alone as a successful app launch.
- **Status:** Open — failure diagnosed; no workflow change made because `.github/workflows/android.yml` is covered by another active coordination claim.
