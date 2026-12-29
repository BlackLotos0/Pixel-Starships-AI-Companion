package com.blacklotos0.pixelstarships.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class CoreSelfTest {
    public static void main(String[] args) {
        analyzesCatalogIndexesWithoutTreatingThemAsGameIds();
        detectsUnknownCodesAndResearchWithoutInventingNumericLevels();
        distinguishesExactDuplicatesFromRepeatedConditions();
        detectsCatalogAndSavedNameProblems();
        reportsScriptLimitAndBattleHistory();
        rejectsInvalidBattleCounts();
        handlesLargeBattleCountsWithoutIntegerOverflow();
        isolatesBattleHistoryByProfileAndScript();
        exposesStructuredAnalyzerDiagnostics();
        detectsPotentialSkipNextInteractionWithoutClaimingExecution();
        ranksOfficialCrewByVerifiedStats();
        comparesOfficialCrewStatTotalsWithoutSimulatingGameEffects();
        rejectsBrokenOfficialCrewReferences();
        System.out.println("Core self-tests passed.");
    }

    private static AiRuleCatalog sampleCatalog() {
        return new AiRuleCatalog(
                Arrays.asList(
                        entry("C001", "None", "Нет", "-", true),
                        entry("C033", "Friendly Room HP < 100%", "Прочность дружественного отсека < 100%",
                                "Python 2.0", false)
                ),
                Arrays.asList(
                        entry("A001", "Set No Target", "Не устанавливать цель", "-", false),
                        entry("A006", "Target Enemy Shield Room", "Цель: отсек щита противника", "Python 3.x", false)
                )
        );
    }

    private static AiRuleCatalog.Entry entry(String id, String en, String ru, String research, boolean verified) {
        return new AiRuleCatalog.Entry(id, en, ru, research, "", verified,
                "test fixture", "", "");
    }

    private static void analyzesCatalogIndexesWithoutTreatingThemAsGameIds() {
        AiRuleCatalog catalog = sampleCatalog();
        List<String> findings = new StrategyAnalyzer().diagnose(catalog,
                Collections.singletonList(new StrategyAnalyzer.Rule("C033", "A006",
                        "Friendly Room HP < 100%", "Target Enemy Shield Room")), 0, 0);
        require(catalog.conditionCount() == 2 && catalog.actionCount() == 2,
                "catalog counts must reflect supplied entries");
        require(contains(findings, "C/A — индексы справочника, не игровые ID"),
                "catalog codes must be identified as local indexes");
        require(contains(findings, "Прочность дружественного отсека"),
                "catalog Russian label must be used");
        require(contains(findings, "Семантика"), "unverified semantics must be disclosed");
    }

    private static void detectsUnknownCodesAndResearchWithoutInventingNumericLevels() {
        List<String> findings = new StrategyAnalyzer().diagnose(sampleCatalog(),
                Collections.singletonList(new StrategyAnalyzer.Rule("C999", "A006", "", "")), 0, 0);
        require(contains(findings, "условие C999 отсутствует"), "unknown condition code must be reported");
        require(contains(findings, "Python 3.x"), "research label must be retained as text");
        require(contains(findings, "Наличие исследования у игрока не проверено"),
                "analyzer must not invent a numeric research-level comparison");
        require(!contains(findings, "уровня 213"), "old hard-coded research-level assumptions must be absent");
    }

    private static void distinguishesExactDuplicatesFromRepeatedConditions() {
        List<String> findings = new StrategyAnalyzer().diagnose(sampleCatalog(), Arrays.asList(
                new StrategyAnalyzer.Rule("C033", "A001", "", ""),
                new StrategyAnalyzer.Rule("C033", "A001", "", ""),
                new StrategyAnalyzer.Rule("C033", "A006", "", "")
        ), 0, 0);
        require(contains(findings, "точная пара условия и действия уже встречалась"),
                "exact duplicate pair must be distinguished");
        require(contains(findings, "Порядок строк сохранён"),
                "same condition with another action must preserve order and avoid a false hard error");
    }

    private static void detectsCatalogAndSavedNameProblems() {
        List<String> findings = new StrategyAnalyzer().diagnose(sampleCatalog(),
                Collections.singletonList(new StrategyAnalyzer.Rule("C033", "A001", "Old label", "Set No Target")), 0, 0);
        require(contains(findings, "сохранённое название условия отличается"),
                "stale saved labels must be detected using the stable local code");
        try {
            new AiRuleCatalog(Arrays.asList(entry("C001", "One", "One", "-", true),
                    entry("C001", "Duplicate", "Duplicate", "-", true)),
                    Collections.singletonList(entry("A001", "Action", "Action", "-", true)));
            throw new AssertionError("duplicate catalogue codes must be rejected");
        } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("Duplicate"), "unexpected duplicate-code error");
        }
    }


    private static void reportsScriptLimitAndBattleHistory() {
        List<String> findings = new StrategyAnalyzer().diagnose(sampleCatalog(),
                Collections.nCopies(51, (StrategyAnalyzer.Rule) null), 1, 5);
        require(contains(findings, "превышает известный лимит 50 команд"),
                "scripts over the known 50-row limit must be flagged");
        require(contains(findings, "поражений больше"),
                "battle history must be summarized without claiming causation");
    }

    private static void rejectsInvalidBattleCounts() {
        try {
            new StrategyAnalyzer().diagnose(sampleCatalog(), Collections.emptyList(), -1, 0);
            throw new AssertionError("negative battle counts must be rejected");
        } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("negative"), "unexpected battle-count validation message");
        }
    }


    private static void handlesLargeBattleCountsWithoutIntegerOverflow() {
        List<String> findings = new StrategyAnalyzer().diagnose(sampleCatalog(),
                Collections.emptyList(), 1, Integer.MAX_VALUE);
        require(contains(findings, "поражений больше"),
                "large battle counts must not overflow and suppress the history finding");
    }

    private static void isolatesBattleHistoryByProfileAndScript() {
        List<BattleHistoryStats.Record> records = Arrays.asList(
                new BattleHistoryStats.Record("Main ship", "C001->A001\n", Arrays.asList("1", "2"), true),
                new BattleHistoryStats.Record("main ship", "C001->A001\n", Arrays.asList("2", "1"), false),
                new BattleHistoryStats.Record("Main ship", "C001->A001\n", Arrays.asList("3", "4"), true),
                new BattleHistoryStats.Record("Alt ship", "C001->A001\n", Arrays.asList("1", "2"), true),
                new BattleHistoryStats.Record("Main ship", "C001->A006\n", Arrays.asList("1", "2"), true),
                new BattleHistoryStats.Record("", "C001->A001\n", Arrays.asList("1", "2"), true),
                new BattleHistoryStats.Record("Main ship", "C001->A001\n", Collections.emptyList(), true),
                new BattleHistoryStats.Record("Main ship", "C001->A001\n", Arrays.asList("1", "2"), null)
        );
        BattleHistoryStats.Summary summary = new BattleHistoryStats().summarize(
                records, "Main ship", "C001->A001\n", Arrays.asList("1", "2"));
        require(summary.getWins() == 1 && summary.getLosses() == 1,
                "battle history must be scoped to profile, exact ordered script and selected crew pair");
        require(summary.getUnscopedLegacyRecords() == 1,
                "legacy records without a profile must be reported separately, not assigned by guess");
        require(summary.getUnscopedCrewRecords() == 1,
                "records without official crew IDs must not be assigned to a pair");
        require(summary.getInvalidOutcomeRecords() == 1,
                "missing or malformed outcomes must not be counted as losses");
        BattleHistoryStats.Summary aggregate = new BattleHistoryStats().summarize(
                records, "Main ship", "C001->A001\n", Collections.emptyList());
        require(aggregate.getWins() == 2 && aggregate.getLosses() == 1
                        && aggregate.getDistinctCrewPairCount() == 2,
                "unfiltered history must report distinct crew-pair count without mixing unknown pairs");
    }

    private static void exposesStructuredAnalyzerDiagnostics() {
        StrategyAnalyzer analyzer = new StrategyAnalyzer();
        List<StrategyAnalyzer.Diagnostic> diagnostics = analyzer.analyze(sampleCatalog(),
                Collections.singletonList(new StrategyAnalyzer.Rule("C999", "A001", "Old name", "Action")),
                0, 0);
        StrategyAnalyzer.Diagnostic unknown = null;
        for (StrategyAnalyzer.Diagnostic diagnostic : diagnostics) {
            if ("UNKNOWN_CONDITION".equals(diagnostic.getCode())) {
                unknown = diagnostic;
                break;
            }
        }
        require(unknown != null, "unknown condition must have a stable diagnostic code");
        require(unknown.getSeverity() == StrategyAnalyzer.Severity.ERROR,
                "unknown condition must be marked as an error");
        require(unknown.getLineNumber() == 1, "diagnostic must preserve the 1-based rule line");
        require(contains(analyzer.diagnose(sampleCatalog(),
                        Collections.singletonList(new StrategyAnalyzer.Rule("C999", "A001", "Old name", "Action")),
                        0, 0), unknown.getMessage()),
                "legacy message-only diagnostics must preserve structured diagnostic messages");
    }

    private static void detectsPotentialSkipNextInteractionWithoutClaimingExecution() {
        AiRuleCatalog catalog = new AiRuleCatalog(
                Collections.singletonList(entry("C001", "None", "Нет", "-", true)),
                Arrays.asList(
                        new AiRuleCatalog.Entry("A060", "Skip Next Ammo Action",
                                "Пропустить следующее действие с боеприпасами", "Квантовое программирование",
                                "", false, "DOCX row-order mapping", "THIRD_PARTY_CATALOGUE", ""),
                        entry("A001", "Set No Target", "Не устанавливать цель", "-", true)
                )
        );
        List<String> findings = new StrategyAnalyzer().diagnose(catalog, Arrays.asList(
                new StrategyAnalyzer.Rule("C001", "A060", "None", "Skip Next Ammo Action"),
                new StrategyAnalyzer.Rule("C001", "A001", "None", "Set No Target")
        ), 0, 0);
        require(contains(findings, "следующая строка 2 может быть связана"),
                "skip-next label should surface a potential adjacent-row interaction");
        require(contains(findings, "не доказательство фактического пропуска"),
                "an unverified skip-next label must not be treated as confirmed runtime behavior");
        require(contains(findings, "Циклы и переходы между строками не подтверждаются"),
                "the analyzer must state when cycle/control-flow semantics are unavailable");
    }

    private static Map<String, Double> crewStats(double pilot) {
        java.util.Map<String, Double> stats = new java.util.LinkedHashMap<>();
        for (CrewStat stat : CrewStat.values()) stats.put(stat.getApiKey(), stat == CrewStat.PILOT ? pilot : 1.0);
        return stats;
    }

    private static CrewDesign crewDesign(String id, String name, double pilot) {
        return new CrewDesign(id, name, name, "", "", "Special", "Unknown", "Unknown", "1",
                "None", "0", "0", "1", 1, 40, crewStats(pilot), crewStats(pilot),
                Collections.singletonList(new CrewPart("1", "Head", "Head", "1", "0")));
    }

    private static CrewCatalog sampleCrewCatalog() {
        CrewCollection collection = new CrewCollection("1", "Set", "Набор", "", "",
                Collections.singletonMap("enhancementType", "RefreshAbility"));
        CrewSprite sprite = new CrewSprite("1", "1", "head", 0, 0, 32, 48,
                "https://pixelstarships.s3.amazonaws.com/1.png");
        CrewFile file = new CrewFile("1", "1.png", "1.png", 1024);
        return new CrewCatalog(Collections.singletonMap("characterDesignVersion", "1377"),
                Arrays.asList(crewDesign("1", "Первый", 10), crewDesign("2", "Второй", 20)),
                Collections.singletonList(collection), Collections.singletonList(sprite), Collections.singletonList(file));
    }

    private static void ranksOfficialCrewByVerifiedStats() {
        CrewCatalog catalog = sampleCrewCatalog();
        List<CrewDesign> ranked = new CrewStatAnalyzer().rankByFinalStat(catalog.getCharacters(), CrewStat.PILOT);
        require(ranked.get(0).getId().equals("2"), "crew ranking must use official final stat values");
        require(ranked.get(0).getDisplayName().equals("Второй"), "Russian official name must be preferred for display");
    }

    private static void comparesOfficialCrewStatTotalsWithoutSimulatingGameEffects() {
        CrewCatalog catalog = sampleCrewCatalog();
        CrewStatAnalyzer.PairComparison comparison = new CrewStatAnalyzer().comparePair(
                catalog.getCharacter("1"), catalog.getCharacter("2"), CrewStat.PILOT);
        require(comparison.getFirstValue() == 10.0 && comparison.getSecondValue() == 20.0,
                "pair comparison must retain each official stat value");
        require(comparison.getSum() == 30.0, "pair comparison must report the transparent arithmetic sum");
    }

    private static void rejectsBrokenOfficialCrewReferences() {
        try {
            CrewDesign broken = new CrewDesign("9", "Broken", "Broken", "", "", "Special", "Unknown", "Unknown",
                    "99", "None", "0", "0", "1", 1, 40, crewStats(1), crewStats(1),
                    Collections.singletonList(new CrewPart("1", "Head", "Head", "1", "0")));
            CrewCatalog valid = sampleCrewCatalog();
            new CrewCatalog(Collections.emptyMap(), Collections.singletonList(broken), valid.getCollections(),
                    Collections.singletonList(new CrewSprite("1", "1", "head", 0, 0, 32, 48,
                            "https://pixelstarships.s3.amazonaws.com/1.png")),
                    Collections.singletonList(new CrewFile("1", "1.png", "1.png", 1024)));
            throw new AssertionError("catalog must reject an unknown collection reference");
        } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("missing collection"), "unexpected catalog reference error");
        }
    }

    private static boolean contains(List<String> values, String fragment) {
        return values.stream().anyMatch(value -> value.contains(fragment));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
