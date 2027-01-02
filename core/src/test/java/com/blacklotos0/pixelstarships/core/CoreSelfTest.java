package com.blacklotos0.pixelstarships.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

public final class CoreSelfTest {
    public static void main(String[] args) throws Exception {
        parsesVerifiedRoomDimensions();
        validatesShipPlacementGeometry();
        ShipHullGridTest.main(args);
        TrainingOutboxPolicyTest.main(args);
        AiSchedulePreviewTest.main(args);
        BattleSimulatorPerfTest.main(args);
        AiVariantOptimizerTest.main(args);
        AiObjectiveEstimatorTest.main(args);
        AiConditionCoverageTest.main(args);
        AiScenarioMatrixTest.main(args);
        CrossRoomAiAuditTest.main(args);
        ConfirmedBattleEvidenceTest.main(args);
        AiEvolutionSearchTest.main(args);
        ResearchLabTest.main(args);
        ShipBattleMetricsTest.main(args);
        calculatesOnlyVerifiedEnergyLevels();
        analyzesCatalogCodesWithoutNumericIds();
        gatesAiExecutionOnVerifiedSemantics();
        checksResearchAvailabilityAgainstProfile();
        detectsRepeatedAndConflictingConditions();
        diagnosesStaticRisksWithoutClaimingRuntime();
        countsWinsAndLossesForExactScenario();
        diagnosesNamedScenarioByPersistedKey();
        separatesNamedScenarioCommandVersions();
        keepsLegacyNamedScenarioBattlesAsUnknownVersion();
        matchesProfilelessLegacyBattlesConsistently();
        validatesVersionedBattleContext();
        ranksCrewCandidatesDeterministically();
        runsCrewExperimentsInIsolatedContexts();
        simulatesOnlyExplicitCrewPairs();
        usesSharedScenarioRandomnessAndWilsonIntervals();
        usesAdaptiveTrialBatches();
        appliesBayesianPosteriorAndCredibleInterval();
        decaysOldBattleEvidenceByThirtyDayHalfLife();
        learnsParticipantEffectsIndividually();
        calibrationWaitsForTwentyContextualBattles();
        learnsFromPersonalCrewFeedback();
        keepsRecommendationRatingSeparateFromWinProbability();
        aggregatesIndividualCrewParticipationSeparately();
        acceptsPlayedCrewPairOutsideCurrentCandidates();
        rejectsInvalidRatings();
        runsDeterministicTwoShipBattleTicks();
        refusesDamageWithoutExactCombatStats();
        executesVerifiedAiRowsInsideBattleTicks();
        keepsKnownEnergyDiagnosticsWhenRoomPowerIsUnknown();
        reportsUnknownEnergyPriorityWithoutBlockingKnownDiagnostics();
        allocatesEnergyByPriorityAndBlocksAmbiguousTies();
        executesUniqueEnemyRoomTargetAction();
        evaluatesShieldPercentageAiConditions();
        preservesAndReallocatesPartialEnergyAcrossTicks();
        resolvesDirectHullDamageAndWinner();
        activeCloakMakesIncomingProjectileMiss();
        destroyedTargetDoesNotCancelInFlightHullDamage();
        appliesCommunityArmorFormulaOnlyWhenEnabled();
        distinguishesCloakRoomPresenceFromActiveCloak();
        evaluatesCurrentAndTargetRoomHpConditions();
        passiveArmorDoesNotBlockEnergyAllocation();
        evaluatesCooldownAndReloadConditionsPerTick();
        absorbsDamageWithShieldAndSupportsBypass();
        blocksDamageWhenActiveShieldHpIsUnknown();
        appliesApDamageThroughArmor();
        System.out.println("Core self-tests passed.");
    }

    private static void parsesVerifiedRoomDimensions() {
        int[] ascii = RoomDimensions.parse("Уровень=1; Размер = 3 x 2; Энергия=3");
        require(ascii[0] == 3 && ascii[1] == 2, "ASCII room dimensions must parse");
        int[] unicode = RoomDimensions.parse("Размер=5×2");
        require(unicode[0] == 5 && unicode[1] == 2, "multiplication-sign room dimensions must parse");
        int[] unknown = RoomDimensions.parse("Уровень=1; Энергия=3");
        require(unknown[0] == 0 && unknown[1] == 0, "unknown room dimensions must not default to 1x1");
    }

    private static void validatesShipPlacementGeometry() {
        String mask = "111111"; // 3 columns x 2 rows
        require(ShipPlacementValidator.isValidMask(mask, 3, 2), "valid hull mask must be accepted");
        require(ShipPlacementValidator.fitsMask(0, 0, 2, 2, 3, mask), "room inside hull mask must fit");
        require(!ShipPlacementValidator.fitsMask(-1, 0, 1, 1, 3, mask), "negative placement must be rejected");
        require(!ShipPlacementValidator.fitsMask(2, 0, 2, 1, 3, mask), "placement beyond hull bounds must be rejected");
        require(!ShipPlacementValidator.fitsMask(0, 0, 1, 1, 3, "11x111"), "malformed hull mask must be rejected");
        List<ShipPlacementValidator.Placement> rooms = Arrays.asList(
                new ShipPlacementValidator.Placement(0, 0, 2, 1),
                new ShipPlacementValidator.Placement(4, 1, 0, 0));
        require(ShipPlacementValidator.overlaps(rooms, 1, 0, 1, 1, -1), "known room overlap must be detected");
        require(!ShipPlacementValidator.overlaps(rooms, 3, 0, 1, 1, -1), "non-overlapping room must be allowed");
        require(ShipPlacementValidator.overlaps(rooms, 4, 1, 1, 1, -1), "unknown legacy anchor must remain occupied");
        require(!ShipPlacementValidator.overlaps(rooms, 5, 1, 1, 1, -1), "unknown legacy size must not block unrelated cells");
        require(!ShipPlacementValidator.overlaps(rooms, 1, 0, 1, 1, 0), "moving room must ignore its own old placement");
    }

    private static void calculatesOnlyVerifiedEnergyLevels() {
        List<EnergyBalanceCalculator.InstalledRoom> installed = Arrays.asList(
                new EnergyBalanceCalculator.InstalledRoom("Small Reactor", 9),
                new EnergyBalanceCalculator.InstalledRoom("Hangar", 5),
                new EnergyBalanceCalculator.InstalledRoom("Engine", 1));
        List<EnergyBalanceCalculator.EnergyRecord> snapshot = Arrays.asList(
                new EnergyBalanceCalculator.EnergyRecord("Small Reactor", 10, new int[]{9}, true, "user"),
                new EnergyBalanceCalculator.EnergyRecord("Hangar", 5, new int[]{1, 2, 5, 6}, false, "catalog"),
                new EnergyBalanceCalculator.EnergyRecord("Engine", 2, new int[]{1}, false, "catalog"));
        EnergyBalanceCalculator.Result result = EnergyBalanceCalculator.calculate(installed, snapshot);
        require(result.isComplete(), "exact room levels should produce a complete balance");
        require(result.generation == 10, "reactor generation must be summed separately");
        require(result.consumption == 7, "room consumption must be summed separately");
        require(result.knownDifference() == 3, "known balance must be generation minus consumption");

        List<EnergyBalanceCalculator.InstalledRoom> unknownLevel = Arrays.asList(
                new EnergyBalanceCalculator.InstalledRoom("Hangar", 0));
        EnergyBalanceCalculator.Result incomplete = EnergyBalanceCalculator.calculate(unknownLevel, snapshot);
        require(!incomplete.isComplete(), "missing room level must block complete balance");
        require(incomplete.unknownRooms.size() == 1, "unknown level must be reported");

        List<EnergyBalanceCalculator.InstalledRoom> unsupported = Arrays.asList(
                new EnergyBalanceCalculator.InstalledRoom("Hangar", 4));
        EnergyBalanceCalculator.Result noInterpolation = EnergyBalanceCalculator.calculate(unsupported, snapshot);
        require(!noInterpolation.isComplete(), "unlisted intermediate level must not be interpolated");
    }

    private static AiRuleCatalog catalog() {
        return new AiRuleCatalog(Arrays.asList(
                new AiRuleCatalog.Entry("C033", "condition", "Friendly Room HP < 100%", "Прочность отсека < 100%", "Python 2.0"),
                new AiRuleCatalog.Entry("C053", "condition", "Current HP <= 50%", "Текущая прочность <= 50%", "Квантовое программирование"),
                new AiRuleCatalog.Entry("A006", "action", "Target Enemy Shield Room", "Цель: щиты противника", "Python 3.x"),
                new AiRuleCatalog.Entry("A034", "action", "Use Special Power", "Использовать особую способность", "-")
        ));
    }

    private static void analyzesCatalogCodesWithoutNumericIds() {
        AiRuleCatalog catalog = catalog();
        require(catalog.condition("C033") != null, "expected C-prefixed condition lookup");
        require(catalog.action("A006") != null, "expected A-prefixed action lookup");
        require(catalog.condition("33") == null, "numeric IDs must not be accepted");
        require(catalog.conditionCount() == 2 && catalog.actionCount() == 2, "catalog counts must come from entries");
        require("Python 2.0".equals(catalog.condition("C033").getRequiredResearchRu()), "research label must be preserved verbatim");
    }

    private static void gatesAiExecutionOnVerifiedSemantics() {
        AiScriptAudit.Result unknown = AiScriptAudit.analyze(Arrays.asList(
                new AiScriptAudit.Row("C001", "A001", "Shield", false, false, true)));
        require(unknown.executableRows == 0, "unverified AI semantics must never execute");
        require(contains(unknown.findings, "исполнение заблокировано"), "unverified row must explain the block");
        AiScriptAudit.Result verified = AiScriptAudit.analyze(Arrays.asList(
                new AiScriptAudit.Row("C033", "A006", "Shield", true, true, true)));
        require(verified.executableRows == 1, "verified row with research and room context may execute");
        AiScriptAudit.Result missingRoom = AiScriptAudit.analyze(Arrays.asList(
                new AiScriptAudit.Row("C033", "A006", "Shield", true, true, true, false)));
        require(missingRoom.executableRows == 0, "AI row must not execute for a room absent from the active ship");
        require(contains(missingRoom.findings, "отсутствует в активном макете"), "missing room must be reported");
        AiScriptAudit.Result overLimit = AiScriptAudit.analyze(Collections.nCopies(51,
                new AiScriptAudit.Row("C033", "A006", "Shield", true, true, true)));
        require(contains(overLimit.findings, "51/50"), "AI row limit must be enforced");
    }

    private static void checksResearchAvailabilityAgainstProfile() {
        java.util.Set<String> completed = new java.util.HashSet<>(Arrays.asList("Python 2.0", "Quantum Programming"));
        require(AiScriptAudit.researchAvailable("Python 2.0", completed),
                "research listed in the active profile must be available");
        require(AiScriptAudit.researchAvailable("  python 2.0  ", completed),
                "research matching must ignore case and surrounding whitespace");
        require(!AiScriptAudit.researchAvailable("Python 3.x", completed),
                "required research absent from the active profile must remain unavailable");
        require(AiScriptAudit.researchAvailable("-", completed),
                "a command with no research requirement must be available");
        require(AiScriptAudit.researchAvailable("", completed),
                "an empty research requirement must be available");
        require(!AiScriptAudit.researchAvailable("Python 2.0", null),
                "missing profile research data must not be assumed available");
    }

    private static void detectsRepeatedAndConflictingConditions() {
        StrategyAnalyzer analyzer = new StrategyAnalyzer(catalog());
        List<StrategyAnalyzer.Rule> rules = Arrays.asList(
                new StrategyAnalyzer.Rule("C033", "Room HP", "A006", "Target shield"),
                new StrategyAnalyzer.Rule("C033", "Room HP", "A034", "Special power"),
                new StrategyAnalyzer.Rule("C033", "Room HP", "A034", "Special power")
        );
        List<String> findings = analyzer.analyze(rules, Collections.emptyList()).getFindings();
        require(contains(findings, "конфликт действий"), "expected different actions for repeated condition");
        require(contains(findings, "точная пара"), "expected exact duplicate pair detection");
    }

    private static void diagnosesStaticRisksWithoutClaimingRuntime() {
        AiRuleCatalog catalogue = new AiRuleCatalog(Arrays.asList(
                new AiRuleCatalog.Entry("C001","condition","None","","-"),
                new AiRuleCatalog.Entry("C002","condition","Target Room Destroyed","","-"),
                new AiRuleCatalog.Entry("A001","action","Set Maximum Power","","-"),
                new AiRuleCatalog.Entry("A002","action","Decrease Power By 1","","-"),
                new AiRuleCatalog.Entry("A003","action","Target Another Room","","-")));
        List<StrategyAnalyzer.Rule> rows=Arrays.asList(
                new StrategyAnalyzer.Rule("C001","None","A001","Set Maximum Power"),
                new StrategyAnalyzer.Rule("C002","Target Room Destroyed","A002","Decrease Power By 1"),
                new StrategyAnalyzer.Rule("C002","Target Room Destroyed","A003","Target Another Room"));
        List<StrategyAnalyzer.Diagnostic> findings=new StrategyAnalyzer(catalogue).analyze(catalogue,rows,0,0);
        for (String code:Arrays.asList("UNCONDITIONAL_POWER_RISK","MULTIPLE_POWER_SETTERS","SAME_CATEGORY_RETARGET_RISK","TARGET_CONTEXT_UNSPECIFIED"))
            require(findings.stream().anyMatch(d->code.equals(d.getCode())&&d.getSeverity()!=StrategyAnalyzer.Severity.ERROR),"Expected conservative static risk "+code);
        require(findings.stream().noneMatch(d->d.getSeverity()==StrategyAnalyzer.Severity.ERROR),"Known structural risk incorrectly invalidated script");
    }

    private static void countsWinsAndLossesForExactScenario() {
        List<StrategyAnalyzer.Rule> rules = Arrays.asList(
                new StrategyAnalyzer.Rule("C033", "Room HP", "A006", "Target shield"));
        String key = StrategyAnalyzer.scenarioKey(rules);
        List<StrategyAnalyzer.BattleRecord> history = Arrays.asList(
                new StrategyAnalyzer.BattleRecord(key, true),
                new StrategyAnalyzer.BattleRecord(key, false),
                new StrategyAnalyzer.BattleRecord(key, false),
                new StrategyAnalyzer.BattleRecord("other scenario", false),
                new StrategyAnalyzer.BattleRecord(key, false),
                new StrategyAnalyzer.BattleRecord(key, false));
        StrategyAnalyzer.AnalysisResult result = new StrategyAnalyzer(catalog()).analyze(rules, history);
        require(result.getWins() == 1 && result.getLosses() == 4, "statistics must be scoped to the exact scenario");
        require(contains(result.getFindings(), "больше поражений"), "expected scenario loss warning");
    }

    private static void diagnosesNamedScenarioByPersistedKey() {
        List<StrategyAnalyzer.Rule> rules = Collections.singletonList(
                new StrategyAnalyzer.Rule("C033", "Room HP", "A006", "Target shield"));
        String namedScenarioKey = StrategyAnalyzer.namedScenarioKey("My profile", "scenario-123", rules);
        String contentKey = StrategyAnalyzer.scenarioKey(rules);
        List<StrategyAnalyzer.BattleRecord> history = Arrays.asList(
                new StrategyAnalyzer.BattleRecord(namedScenarioKey, true),
                new StrategyAnalyzer.BattleRecord(namedScenarioKey, false),
                new StrategyAnalyzer.BattleRecord(contentKey, false));
        StrategyAnalyzer.AnalysisResult result = new StrategyAnalyzer(catalog())
                .analyze(rules, history, namedScenarioKey);
        require(result.getWins() == 1 && result.getLosses() == 1,
                "named scenario diagnostics must use the exact persisted scenario key");
    }

    private static void separatesNamedScenarioCommandVersions() {
        List<StrategyAnalyzer.Rule> original = Collections.singletonList(
                new StrategyAnalyzer.Rule("C033", "Room HP", "A006", "Target shield"));
        List<StrategyAnalyzer.Rule> edited = Collections.singletonList(
                new StrategyAnalyzer.Rule("C033", "Room HP", "A034", "Special power"));
        String originalKey = StrategyAnalyzer.namedScenarioKey("Profile", "scenario-1", original);
        String editedKey = StrategyAnalyzer.namedScenarioKey("Profile", "scenario-1", edited);
        require(!originalKey.equals(editedKey),
                "editing named scenario commands must create a distinct battle-history key");
        require(originalKey.equals(StrategyAnalyzer.namedScenarioKey("Profile", "scenario-1", original)),
                "unchanged named scenario commands must retain the same history key");
    }

    private static void keepsLegacyNamedScenarioBattlesAsUnknownVersion() {
        List<StrategyAnalyzer.Rule> original = Collections.singletonList(
                new StrategyAnalyzer.Rule("C033", "Room HP", "A006", "Target shield"));
        List<StrategyAnalyzer.Rule> edited = Collections.singletonList(
                new StrategyAnalyzer.Rule("C033", "Room HP", "A034", "Special power"));
        String currentKey = StrategyAnalyzer.namedScenarioKey("Profile", "scenario-1", edited);
        String legacyKey = StrategyAnalyzer.legacyNamedScenarioKey("Profile", "scenario-1");
        List<StrategyAnalyzer.BattleRecord> history = Arrays.asList(
                new StrategyAnalyzer.BattleRecord(legacyKey, true),
                new StrategyAnalyzer.BattleRecord(legacyKey, false),
                new StrategyAnalyzer.BattleRecord(currentKey, true),
                new StrategyAnalyzer.BattleRecord(StrategyAnalyzer.namedScenarioKey("Profile", "scenario-1", original), false));
        StrategyAnalyzer.AnalysisResult result = new StrategyAnalyzer(catalog())
                .analyze(edited, history, currentKey, legacyKey);
        require(result.getWins() == 1 && result.getLosses() == 0,
                "current-version totals must exclude legacy and previous-version battles");
        require(result.getUnknownVersionWins() == 1 && result.getUnknownVersionLosses() == 1,
                "legacy named-scenario battles must remain visible in a separate unknown-version bucket");
        require(contains(result.getFindings(), "версия неизвестна"),
                "diagnostics must label legacy battle totals as unknown version");
    }

    private static void matchesProfilelessLegacyBattlesConsistently() {
        require(BattleHistoryProfileMatcher.belongsToProfile("", "Active"),
                "profile-less legacy battles must be included for the active profile");
        require(BattleHistoryProfileMatcher.belongsToProfile(null, "Active"),
                "null legacy profile must be treated as profile-less");
        require(BattleHistoryProfileMatcher.belongsToProfile("Active", "Active"),
                "matching named profile must be included");
        require(!BattleHistoryProfileMatcher.belongsToProfile("Other", "Active"),
                "battles from another named profile must remain excluded");
        require(!BattleHistoryProfileMatcher.belongsToProfile("", ""),
                "empty active profile must not absorb legacy battles");
    }
    private static void validatesVersionedBattleContext() {
        BattleContext context = new BattleContext(65, 60, 55, 50, 0.625);
        require(BattleContext.SCHEMA_VERSION == 2, "battle context schema must be versioned as v2");
        require(context.getYourAttack() == 65 && context.getYourDefense() == 60,
                "own model inputs must be retained exactly");
        require(context.getEnemyAttack() == 55 && context.getEnemyDefense() == 50,
                "opponent model inputs must be retained exactly");
        require(context.getModelWinProbability() == 0.625,
                "model probability must be retained without converting it to a crew rating");
        Map<String,Integer> ratings = new HashMap<>(); ratings.put("A", 70); ratings.put("B", 85);
        BattleContext v2 = new BattleContext(65, 60, 55, 50, 0.60, 0.64, ratings);
        require(v2.getBaseModelWinProbability() == 0.60 && v2.getModelWinProbability() == 0.64,
                "context v2 must retain p0 and participant-adjusted p1 separately");
        require(v2.getCrewRatings().get("A") == 70 && v2.getCrewRatings().get("B") == 85,
                "context v2 must retain both participant ratings");
        try {
            new BattleContext(101, 60, 55, 50, 0.5);
            throw new AssertionError("invalid context rating must be rejected");
        } catch (IllegalArgumentException expected) { }
        try {
            new BattleContext(65, 60, 55, 50, 1.01);
            throw new AssertionError("invalid model probability must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    private static void ranksCrewCandidatesDeterministically() {
        BattleSimulator simulator = new BattleSimulator();
        List<SimulationResult> first = simulator.compareCrew(
                Arrays.asList(new CrewCandidate("A", 30), new CrewCandidate("B", 80), new CrewCandidate("C", 60)),
                70, 60, 55, 45);
        List<SimulationResult> second = simulator.compareCrew(
                Arrays.asList(new CrewCandidate("A", 30), new CrewCandidate("B", 80), new CrewCandidate("C", 60)),
                70, 60, 55, 45);
        require(first.size() == 3, "expected every two-person crew pair");
        require(first.get(0).getEstimatedWinRate() >= first.get(1).getEstimatedWinRate(), "results must be ordered by estimated win rate");
        require(first.get(0).getEstimatedWinRate() == second.get(0).getEstimatedWinRate(), "simulations must be repeatable");
    }

    private static void runsCrewExperimentsInIsolatedContexts() {
        List<CrewCandidate> crew = Arrays.asList(
                new CrewCandidate("Medic", 72), new CrewCandidate("Gunner", 80),
                new CrewCandidate("Engineer", 75));
        BattleContext firstContext = new BattleContext(65, 60, 55, 50, 0.61);
        BattleContext secondContext = new BattleContext(40, 85, 90, 30, 0.27);
        List<CrewExperimentRunner.ExperimentResult> results = new CrewExperimentRunner().run(Arrays.asList(
                new CrewExperimentRunner.Experiment(firstContext, crew),
                new CrewExperimentRunner.Experiment(secondContext, crew)));
        require(results.size() == 2, "each hypothesis must produce a separate result");
        require(results.get(0).getContext() == firstContext && results.get(1).getContext() == secondContext,
                "results must retain their exact source contexts and order");
        require(results.get(0).getCrewResults().size() == 3 && results.get(1).getCrewResults().size() == 3,
                "each context must compare all candidate pairs independently");
        require(results.get(0).getModelBaselineProbability() == 0.61
                        && results.get(1).getModelBaselineProbability() == 0.27,
                "model baseline must remain separate from simulated crew estimates");
        try {
            results.get(0).getCrewResults().clear();
            throw new AssertionError("experiment results must be immutable");
        } catch (UnsupportedOperationException expected) { }
        try {
            new CrewExperimentRunner().run(Collections.emptyList());
            throw new AssertionError("empty experiment batches must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    private static void simulatesOnlyExplicitCrewPairs() {
        BattleSimulator simulator = new BattleSimulator();
        CrewCandidate a = new CrewCandidate("A", 45);
        CrewCandidate b = new CrewCandidate("B", 65);
        CrewCandidate c = new CrewCandidate("C", 85);
        List<SimulationResult> results = simulator.compareCrewPairs(Arrays.asList(
                new BattleSimulator.CrewPair(a, b),
                new BattleSimulator.CrewPair(a, c),
                new BattleSimulator.CrewPair(a, b)), 60, 55, 50, 45);
        require(results.size() == 2, "explicit pair simulation must not add unrequested cross-pairs and must deduplicate repeats");
        require(results.stream().anyMatch(result -> result.getCrew().equals("A + B")), "first requested pair must be present");
        require(results.stream().anyMatch(result -> result.getCrew().equals("A + C")), "second requested pair must be present");
        try {
            simulator.compareCrewPairs(Collections.emptyList(), 60, 55, 50, 45);
            throw new AssertionError("empty explicit pair list must be rejected");
        } catch (IllegalArgumentException expected) { }
        try {
            new BattleSimulator.CrewPair(a, a);
            throw new AssertionError("same crew member cannot form a pair with itself");
        } catch (IllegalArgumentException expected) { }
    }

    private static void usesSharedScenarioRandomnessAndWilsonIntervals() {
        double low = BattleSimulator.wilsonLowerBound(250, 500);
        double high = BattleSimulator.wilsonUpperBound(250, 500);
        require(low < 0.5 && high > 0.5, "Wilson interval must contain the observed 50% rate");
        require(low > 0.45 && high < 0.55, "500 trials should produce a plausible narrow 95% interval near 50%");
        require(BattleSimulator.wilsonLowerBound(0, 500) >= 0.0, "lower interval must stay in probability bounds");
        require(BattleSimulator.wilsonUpperBound(500, 500) <= 1.0, "upper interval must stay in probability bounds");

        BattleSimulator simulator = new BattleSimulator();
        List<SimulationResult> first = simulator.compareCrew(
                Arrays.asList(new CrewCandidate("A", 40), new CrewCandidate("B", 60), new CrewCandidate("C", 80)),
                65, 60, 55, 50);
        List<SimulationResult> reordered = simulator.compareCrew(
                Arrays.asList(new CrewCandidate("C", 80), new CrewCandidate("B", 60), new CrewCandidate("A", 40)),
                65, 60, 55, 50);
        for (SimulationResult a : first) {
            for (SimulationResult b : reordered) {
                if (BattleSimulator.crewKey(a.getCrew().split(" \\+ ")[0], a.getCrew().split(" \\+ ")[1])
                        .equals(BattleSimulator.crewKey(b.getCrew().split(" \\+ ")[0], b.getCrew().split(" \\+ ")[1]))) {
                    require(a.getPosteriorLowerBound() == b.getPosteriorLowerBound()
                                    && a.getPosteriorUpperBound() == b.getPosteriorUpperBound(),
                            "same pair must receive same posterior interval regardless of candidate order");
                    require(a.getMonteCarloLowerBound() == b.getMonteCarloLowerBound()
                                    && a.getMonteCarloUpperBound() == b.getMonteCarloUpperBound(),
                            "same pair must receive same Monte Carlo interval regardless of candidate order");
                    require(a.getMonteCarloLowerBound() <= a.getModelWinRate()
                                    && a.getMonteCarloUpperBound() >= a.getModelWinRate(),
                            "Monte Carlo interval must contain the observed model win rate");
                }
            }
        }
    }

    private static void usesAdaptiveTrialBatches() {
        SimulationResult result = new BattleSimulator().compareCrew(
                Arrays.asList(new CrewCandidate("Adaptive A", 50), new CrewCandidate("Adaptive B", 50)),
                50, 50, 50, 50).get(0);
        require(result.getTrials() >= 250 && result.getTrials() <= 2000,
                "adaptive simulation must use between 250 and 2000 trials");
        require(result.getTrials() % 250 == 0, "adaptive simulation must stop only at a 250-trial batch boundary");
        require(result.getPosteriorIntervalHalfWidth() >= 0, "posterior interval half-width must be non-negative");
        require(result.getMonteCarloIntervalHalfWidth() <= 2.0 + 1e-9 || result.getTrials() == 2000,
                "Monte Carlo interval must reach 2 percentage points or stop at 2000 trials");
        require(result.getMonteCarloLowerBound() > result.getPosteriorLowerBound()
                        || result.getMonteCarloUpperBound() < result.getPosteriorUpperBound(),
                "Monte Carlo and Bayesian posterior intervals must remain distinct");
        SimulationResult renamed = new BattleSimulator().compareCrew(
                Arrays.asList(new CrewCandidate("Other X", 50), new CrewCandidate("Other Y", 50)),
                50, 50, 50, 50).get(0);
        require(result.getModelWinRate() == renamed.getModelWinRate() && result.getTrials() == renamed.getTrials(),
                "equal ratings must produce equal model probabilities regardless of crew names");
    }

    private static void appliesBayesianPosteriorAndCredibleInterval() {
        require(Math.abs(BetaDistribution.lower95(1.0, 1.0) - 0.025) < 1e-8
                        && Math.abs(BetaDistribution.upper95(1.0, 1.0) - 0.975) < 1e-8,
                "Beta quantile must return the exact 95% interval for a uniform prior");
        CrewFeedback noHistory = new CrewFeedback(0, 0, 3.0, 0.0, 0.0);
        require(Math.abs(noHistory.posteriorWinRate(0.6) - 0.6) < 1e-9,
                "without personal battles posterior mean must equal the model forecast");
        CrewFeedback feedback = new CrewFeedback(10, 3, 3.0, 10.0, 3.0);
        double posterior = feedback.posteriorWinRate(0.6);
        require(Math.abs(posterior - (8.0 * 0.6 + 3.0) / 18.0) < 1e-9,
                "Beta prior weight k=8 must be combined with personal wins and battles");
        require(feedback.posteriorLower95(0.6) < posterior && feedback.posteriorUpper95(0.6) > posterior,
                "95% Beta credible interval must contain posterior mean");
    }

    private static void decaysOldBattleEvidenceByThirtyDayHalfLife() {
        long now = 90L * 24L * 60L * 60L * 1000L;
        long sixtyDaysAgo = now - 60L * 24L * 60L * 60L * 1000L;
        require(Math.abs(CrewLearningModel.decayWeight(sixtyDaysAgo, now) - 0.25) < 1e-9,
                "a battle 60 days old must have 0.25 weight with a 30-day half-life");
        require(Math.abs(CrewLearningModel.decayWeight(now, now) - 1.0) < 1e-9,
                "a current battle must have full weight");
        Map<String, CrewFeedback> decayed = CrewFeedbackAggregator.aggregate(
                Collections.singletonList(new CrewFeedbackAggregator.BattleRecord("rules", "profile", "A + B", true, 5, sixtyDaysAgo)),
                "rules", "profile", Long.MIN_VALUE, now);
        require(Math.abs(decayed.get(BattleSimulator.crewKey("A", "B")).getWeightedBattles() - 0.25) < 1e-9,
                "pair Bayesian evidence must use the same 30-day decay");
    }

    private static void learnsParticipantEffectsIndividually() {
        List<CrewLearningModel.Record> records = new ArrayList<>();
        long now = 100L * 24L * 60L * 60L * 1000L;
        for (int i = 0; i < 40; i++) {
            records.add(new CrewLearningModel.Record("rules", "profile", "A + C", true, now, false, 0.5));
            records.add(new CrewLearningModel.Record("rules", "profile", "B + C", false, now, false, 0.5));
        }
        CrewLearningModel model = CrewLearningModel.train(records, "rules", "profile", now);
        require(model.getParticipantEffect("A") > 0, "consistently winning participant should learn a positive effect");
        require(model.getParticipantEffect("B") < 0, "consistently losing participant should learn a negative effect");
        require(model.adjust(0.5, "A", "C") > model.adjust(0.5, "B", "C"),
                "pair prediction must include individual participant effects");
        List<CrewLearningModel.Record> oneBattle = Collections.singletonList(
                new CrewLearningModel.Record("rules", "profile", "Solo A + Solo B", true, now, false, 0.5));
        CrewLearningModel small = CrewLearningModel.train(oneBattle, "rules", "profile", now);
        require(Math.abs(small.getParticipantEffect("Solo A")) < 0.5,
                "L2 regularization must keep one-battle participant effect near zero");
        CrewLearningModel legacy = CrewLearningModel.train(Collections.singletonList(
                new CrewLearningModel.Record("rules", "profile", "Legacy A + Legacy B", true, 0L, false, 0.99)),
                "rules", "profile", now);
        require(legacy.getContextualBattles() == 0 && !legacy.hasCalibrationQuality(),
                "legacy v1 records without ctx must not count toward calibration");
        require(legacy.adjust(0.5, "Legacy A", "Legacy B") > 0.5,
                "legacy v1 records must still train participant effects from neutral logit zero");
    }

    private static void calibrationWaitsForTwentyContextualBattles() {
        long now = 100L * 24L * 60L * 60L * 1000L;
        List<CrewLearningModel.Record> records = new ArrayList<>();
        for (int i = 0; i < 19; i++) records.add(new CrewLearningModel.Record("rules", "profile", "A + B",
                i % 2 == 0, now, true, 0.5));
        CrewLearningModel before = CrewLearningModel.train(records, "rules", "profile", now);
        require(!before.hasCalibrationQuality(), "calibration quality must be hidden before 20 contextual battles");
        require(before.getIntercept() == 0.0 && before.getSlope() == 1.0,
                "calibration coefficients must remain fixed before 20 contextual battles");
        records.add(new CrewLearningModel.Record("rules", "profile", "A + B", false, now, true, 0.5));
        CrewLearningModel after = CrewLearningModel.train(records, "rules", "profile", now);
        require(after.hasCalibrationQuality(), "calibration quality must become available at 20 contextual battles");
        require(Math.abs(after.getCalibrationAccuracy() - 0.5) < 1e-9,
                "balanced 50% forecasts must report 50% accuracy");
        require(Math.abs(after.getBrierScore() - 0.25) < 1e-9,
                "constant 50% forecasts must report Brier score 0.25");
        List<CrewLearningModel.Record> forecasts = new ArrayList<>();
        for (int i = 0; i < 20; i++) forecasts.add(new CrewLearningModel.Record("rules", "profile", "A + B",
                i % 2 == 0, now, true, 0.7, 0.5));
        CrewLearningModel forecastQuality = CrewLearningModel.train(forecasts, "rules", "profile", now);
        require(Math.abs(forecastQuality.getBrierScore() - 0.29) < 1e-9,
                "Brier score must use saved predicted field rather than base p0");

        List<CrewLearningModel.Record> withMissingPrediction = new ArrayList<>();
        for (int i = 0; i < 19; i++) withMissingPrediction.add(new CrewLearningModel.Record(
                "rules", "profile", "A + B", i % 2 == 0, now, true, true, 0.7, 0.5));
        withMissingPrediction.add(new CrewLearningModel.Record(
                "rules", "profile", "A + B", true, now, true, false, 0.5, 0.5));
        CrewLearningModel incomplete = CrewLearningModel.train(withMissingPrediction, "rules", "profile", now);
        require(incomplete.getContextualBattles() == 19 && !incomplete.hasCalibrationQuality(),
                "context without saved prediction must not count toward calibration threshold");
        withMissingPrediction.add(new CrewLearningModel.Record(
                "rules", "profile", "A + B", false, now, true, true, 0.7, 0.5));
        CrewLearningModel complete = CrewLearningModel.train(withMissingPrediction, "rules", "profile", now);
        require(complete.getContextualBattles() == 20 && complete.hasCalibrationQuality(),
                "only 20 valid saved predictions may enable calibration quality");
    }

    private static void learnsFromPersonalCrewFeedback() {
        BattleSimulator simulator = new BattleSimulator();
        List<CrewCandidate> crew = Arrays.asList(new CrewCandidate("A", 60), new CrewCandidate("B", 60));
        double modelOnly = simulator.compareCrew(crew, 60, 60, 60, 60).get(0).getEstimatedWinRate();
        CrewFeedback feedback = new CrewFeedback(20, 0, 1);
        SimulationResult learned = simulator.compareCrew(crew, 60, 60, 60, 60,
                Collections.singletonMap(BattleSimulator.crewKey("B", "A"), feedback)).get(0);
        require(learned.getEstimatedWinRate() < modelOnly, "losses and low ratings must lower crew estimate");
        require(learned.getPersonalBattles() == 20, "result must expose amount of personal evidence");
    }

    private static void keepsRecommendationRatingSeparateFromWinProbability() {
        double prior = 0.65;
        CrewFeedback lowRating = new CrewFeedback(10, 7, 1.0);
        CrewFeedback highRating = new CrewFeedback(10, 7, 5.0);
        require(Math.abs(lowRating.posteriorWinRate(prior) - highRating.posteriorWinRate(prior)) < 1e-12,
                "recommendation rating must not change posterior win probability");
        require(lowRating.getRecommendationQuality() == 0.0
                        && highRating.getRecommendationQuality() == 1.0,
                "recommendation quality must remain a separate normalized signal");
        double posterior = lowRating.posteriorWinRate(prior);
        require(Math.abs(posterior - ((8.0 * prior + 7.0) / 18.0)) < 1e-12,
                "posterior must use eight model-prior pseudo-battles and actual wins");
        require(new CrewFeedback(20, 0, 5.0).posteriorWinRate(prior)
                        < new CrewFeedback(20, 0, 1.0).posteriorWinRate(prior) + 1e-12,
                "loss-only evidence must lower the posterior regardless of rating");
    }

    private static void aggregatesIndividualCrewParticipationSeparately() {
        List<CrewFeedbackAggregator.BattleRecord> records = Arrays.asList(
                new CrewFeedbackAggregator.BattleRecord("rules", "Profile", "Alice + Bob", true, 5),
                new CrewFeedbackAggregator.BattleRecord("rules", "Profile", "Alice + Carol", false, 3),
                new CrewFeedbackAggregator.BattleRecord("rules", "Other", "Alice + Dan", true, 4),
                new CrewFeedbackAggregator.BattleRecord("old-rules", "Profile", "Bob + Dan", true, 5));
        java.util.Map<String, CrewMemberFeedback> stats =
                CrewFeedbackAggregator.aggregateByMember(records, "rules", "Profile");
        CrewMemberFeedback alice = stats.get("Alice");
        CrewMemberFeedback bob = stats.get("Bob");
        require(alice != null && alice.getBattles() == 2 && alice.getWins() == 1,
                "member totals must include each matching battle once");
        require(Math.abs(alice.getObservedWinRate() - 0.5) < 1e-12
                        && Math.abs(alice.getAverageRating() - 4.0) < 1e-12,
                "member stats must report observed outcomes and average battle rating");
        require(bob != null && bob.getBattles() == 1 && bob.getWins() == 1,
                "the second participant must receive participation stats");
        require(!stats.containsKey("Dan"), "other profiles and rules must be excluded");
    }

    private static void acceptsPlayedCrewPairOutsideCurrentCandidates() {
        String key = PlayedCrewPair.key("A + C");
        require(key.equals(BattleSimulator.crewKey("A", "C")),
                "a played pair must be accepted even when it is not in the current candidate list");
        require(key.equals(PlayedCrewPair.key(" C+A ")),
                "played pair key must be independent of spacing and order");
        try {
            PlayedCrewPair.key("A + A");
            throw new AssertionError("the same crew member cannot occupy both pair slots");
        } catch (IllegalArgumentException expected) { }
    }

    private static void rejectsInvalidRatings() {
        try { new CrewCandidate("Invalid", 101); throw new AssertionError("expected invalid rating rejection"); }
        catch (IllegalArgumentException expected) { require(expected.getMessage().contains("between 0 and 100"), "unexpected validation message"); }
    }

    private static boolean contains(List<String> values, String fragment) {
        return values.stream().anyMatch(value -> value.contains(fragment));
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static void runsDeterministicTwoShipBattleTicks() {
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(
                new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1, -1, 1, 10, null, "", null),
                new BattleShipModel.Room("gun", "Bolter", "Weapon", 5, 1, 0, 1, 1, 1, 1, null, null, "target", new BattleShipModel.Weapon(2, 0, 2.0, 0, 1.0, "kinetic", 2))));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Arrays.asList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1, -1, 1, 10, 10, -1, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList())),
                new BattleShipModel.BattleFlags(null, false, false, false, false));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 3, 50);
        long shots = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.WEAPON_FIRED).count();
        long damage = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED).count();
        require(shots == 1 && damage == 1, "weapon must fire once after exact reload ticks and apply exact damage");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED && e.message.contains("target HP 8.0")),
                "exact target HP must be decremented by exact weapon damage");
    }

    private static void refusesDamageWithoutExactCombatStats() {
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(
                new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1, -1, 1, 10, null, "", null),
                new BattleShipModel.Room("gun", "Gamma Beam Emitter", "Weapon", 14, 1, 0, 1, 1, 1, 1, null, null, "target", new BattleShipModel.Weapon(260, 20, null, "unknown"))));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Arrays.asList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1, -1, 1, 10, null, "", null)));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 300, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.UNSUPPORTED_MECHANIC),
                "missing damage/HP must be reported as unsupported, never guessed");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED),
                "unknown weapon damage or target HP must not produce calculated damage");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.WEAPON_FIRED),
                "unknown initial reload state must not assume the weapon is ready");
    }

    private static void executesVerifiedAiRowsInsideBattleTicks() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, -1, "", null, Collections.<BattleShipModel.AiRow>emptyList());
        BattleShipModel.Room weapon = new BattleShipModel.Room("weapon", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 3, "target", new BattleShipModel.Weapon(20, 0, null, "unknown"), Arrays.asList(
                new BattleShipModel.AiRow(0, 5, "C001", "A038"),
                new BattleShipModel.AiRow(1, 5, "C001", "A036")));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, weapon));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, -1, "", null, Collections.<BattleShipModel.AiRow>emptyList())));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        long aiActions = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_EXECUTED).count();
        require(aiActions == 2, "each room must execute one AI row per tick in cyclic order");
        require(result.events.get(0).message.contains("Power 1 → 2"), "first AI row must set exact requested power");
        require(result.events.stream().anyMatch(e -> e.message.contains("Power 2 → 0")), "second AI row must power down the room");
    }

    private static void keepsKnownEnergyDiagnosticsWhenRoomPowerIsUnknown() {
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(
                new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null),
                new BattleShipModel.Room("gun", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                        1, 1, null, null, 3, "target", new BattleShipModel.Weapon(1, 0, 1.0, 0, 1.0, "kinetic", 1)),
                new BattleShipModel.Room("unknown", "Unknown Room", "", 1, 2, 0, 1, 1,
                        -1, 2, null, null, "", null)));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, 10, "", null)));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 5, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.UNSUPPORTED_MECHANIC
                        && e.roomId.equals("unknown") && e.message.contains("Power unknown")
                        && !e.message.contains("Priority unknown")),
                "unknown Power with known Priority must be reported precisely");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_UNCERTAIN
                        && e.roomId.equals("gun") && e.message.contains("Known-only diagnostic allocation increased to 1")),
                "known consumer must receive a clearly labelled uncertain diagnostic allocation");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_ALLOCATED
                        && e.roomId.equals("gun")),
                "partial diagnostic allocation must not be presented as confirmed actual allocation");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_ALLOCATED
                        && e.roomId.equals("unknown")),
                "unresolved consumer must never receive an invented allocation");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_UNCERTAIN
                        && e.message.contains("Partial known-only energy allocation")),
                "known-only allocation must be clearly labelled as partial and uncertain");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.WEAPON_FIRED),
                "weapon must not fire when an unresolved consumer can change actual energy allocation");
    }

    private static void reportsUnknownEnergyPriorityWithoutBlockingKnownDiagnostics() {
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(
                new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null),
                new BattleShipModel.Room("gun", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                        1, 1, null, null, 3, "target", new BattleShipModel.Weapon(1, 0, 1.0, 0, 1.0, "kinetic", 1)),
                new BattleShipModel.Room("unknown-priority", "Unknown Priority Room", "Support", 1, 2, 0, 1, 1,
                        2, 0, null, null, 3, "", null)));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, 10, "", null)));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.UNSUPPORTED_MECHANIC
                        && e.roomId.equals("unknown-priority") && e.message.contains("Priority unknown")
                        && !e.message.contains("Power unknown")),
                "known Power with unknown Priority must be reported precisely");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_UNCERTAIN
                        && e.roomId.equals("gun") && e.message.contains("Known-only diagnostic allocation")),
                "known-priority consumer must be included in partial diagnostics without claiming certainty");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.WEAPON_FIRED),
                "unknown Priority must keep weapon firing blocked");
    }

    private static void allocatesEnergyByPriorityAndBlocksAmbiguousTies() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 3, null, "", null);
        BattleShipModel.Room high = new BattleShipModel.Room("high", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                2, 1, null, null, 2, "target", new BattleShipModel.Weapon(1, 0, null, "unknown"));
        BattleShipModel.Room low = new BattleShipModel.Room("low", "Railgun", "Weapon", 1, 2, 0, 1, 1,
                2, 2, null, null, 2, "target", new BattleShipModel.Weapon(1, 0, null, "unknown"));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, high, low));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, 10, "", null)));
        ShipBattleEngine.Result priorityResult = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(priorityResult.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_ALLOCATED && e.roomId.equals("high")),
                "highest priority room must receive power first");
        require(priorityResult.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.POWER_STARVED && e.roomId.equals("low")),
                "lower priority room must be starved when energy is insufficient");

        BattleShipModel.Room tieA = new BattleShipModel.Room("tieA", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                2, 1, null, null, 2, "target", new BattleShipModel.Weapon(1, 0, null, "unknown"));
        BattleShipModel.Room tieB = new BattleShipModel.Room("tieB", "Railgun", "Weapon", 1, 2, 0, 1, 1,
                2, 1, null, null, 2, "target", new BattleShipModel.Weapon(1, 0, null, "unknown"));
        BattleShipModel tiedAttacker = new BattleShipModel("C", "Tied", Arrays.asList(reactor, tieA, tieB));
        ShipBattleEngine.Result tieResult = new ShipBattleEngine().simulate(tiedAttacker, defender, 1, 50);
        require(tieResult.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_UNCERTAIN
                        && e.message.contains("equal Priority")),
                "undersupplied equal-priority group must be marked ambiguous");
        require(tieResult.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_ALLOCATED),
                "no arbitrary order may be assigned within an undersupplied equal-priority group");
    }

    private static void executesUniqueEnemyRoomTargetAction() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room weapon = new BattleShipModel.Room("weapon", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 2, "", new BattleShipModel.Weapon(1, 0, 1.0, 0, 1.0, "kinetic", 1),
                Collections.singletonList(new BattleShipModel.AiRow(0, 5, "C001", "A093")));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, weapon));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("shield", "Shield Generator", "Defence", 14, 0, 0, 1, 1,
                        -1, 1, 10, 10, -1, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList())),
                new BattleShipModel.BattleFlags(null, false, false, false, false));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.AI_ROW_EXECUTED
                        && e.message.contains("target set to unique enemy shield room")),
                "A093 must select the only exact enemy shield room");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED
                        && e.targetRoomId.equals("shield")),
                "weapon must fire at the target selected by AI");
    }

    private static void evaluatesShieldPercentageAiConditions() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room weapon = new BattleShipModel.Room("weapon", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 3, "", null, Arrays.asList(
                new BattleShipModel.AiRow(0, 5, "C328", "A036"),
                new BattleShipModel.AiRow(1, 5, "C329", "A037"),
                new BattleShipModel.AiRow(2, 5, "C606", "A037"),
                new BattleShipModel.AiRow(3, 5, "C603", "A036")));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, weapon),
                new BattleShipModel.BattleFlags(null, true, null, true, null, 20.0, 60.0));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null)));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 4, 50);
        long executed = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_EXECUTED).count();
        long skipped = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_SKIPPED).count();
        require(executed == 2 && skipped == 2, "shield percentage conditions must evaluate exact threshold comparisons");
    }

    private static void preservesAndReallocatesPartialEnergyAcrossTicks() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 3, null, "", null);
        BattleShipModel.Room high = new BattleShipModel.Room("high", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                2, 1, null, null, 2, "", null, Arrays.asList(
                new BattleShipModel.AiRow(0, 5, "C001", "A004"),
                new BattleShipModel.AiRow(1, 5, "C001", "A036")));
        BattleShipModel.Room low = new BattleShipModel.Room("low", "Railgun", "Weapon", 1, 2, 0, 1, 1,
                2, 2, null, null, 2, "", null);
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, high, low));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null)));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_ALLOCATED
                        && e.roomId.equals("low") && e.message.contains("Partial Power allocation 1/2")),
                "single lower-priority room must receive remaining partial power");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_ALLOCATED
                        && e.roomId.equals("low") && e.message.contains("increased to 2")),
                "released power must fill the existing partial allocation without resetting other rooms");
    }

    private static void resolvesDirectHullDamageAndWinner() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room launcher = new BattleShipModel.Room("launcher", "Rocket Artillery Launcher", "Weapon", 1, 1, 0, 1, 1,
                1, 1, null, null, 2, "target", new BattleShipModel.Weapon(1, 0, null, 0, 1.0, "rocket", 1, 2.0));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, launcher),
                BattleShipModel.BattleFlags.unknown(), 10.0);
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null)), new BattleShipModel.BattleFlags(null, false, false, false, false), 2.0);
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(result.winnerShipId.equals("A") && !result.durationExpired,
                "known direct hull damage must end battle when defender Hull HP reaches zero");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED
                        && e.message.contains("Direct hull damage 2.0")),
                "direct hull damage must be tracked separately from room system damage");
    }

    private static void activeCloakMakesIncomingProjectileMiss() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room launcher = new BattleShipModel.Room("launcher", "Rocket Artillery Launcher", "Weapon", 1, 1, 0, 1, 1,
                1, 1, null, null, 2, "target", new BattleShipModel.Weapon(1, 0, null, 0, 1.0, "rocket", 1, 2.0));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, launcher),
                BattleShipModel.BattleFlags.unknown(), 10.0);
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null)),
                new BattleShipModel.BattleFlags(null, null, true, null, null), 2.0);
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.PROJECTILE_MISSED
                        && e.message.contains("Cloak")),
                "active ship Cloak must cause incoming projectile to miss");
        require(result.winnerShipId == null && result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED),
                "cloaked defender must not receive direct hull damage from the projectile");
    }

    private static void destroyedTargetDoesNotCancelInFlightHullDamage() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room gun1 = new BattleShipModel.Room("gun1", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, 1.0, 1, 1.0, "kinetic", 1));
        BattleShipModel.Room gun2 = new BattleShipModel.Room("gun2", "Railgun", "Weapon", 1, 2, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, null, 1, 1.0, "kinetic", 1, 1.0));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, gun1, gun2),
                BattleShipModel.BattleFlags.unknown(), 10.0);
        BattleShipModel defender = new BattleShipModel("B", "Defender", Arrays.asList(
                new BattleShipModel.Room("reactorB", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null),
                new BattleShipModel.Room("target", "Weapon Room", "Weapon", 1, 1, 0, 1, 1,
                        0, 1, null, 1, 1, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList())),
                new BattleShipModel.BattleFlags(null, false, false, false, false), 1.0);
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 3, 50);
        require(result.winnerShipId.equals("A"),
                "in-flight direct hull damage must still land after target room was destroyed");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ROOM_DESTROYED)
                        && result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED
                        && e.message.contains("Direct hull damage 1.0")),
                "room destruction must not cancel a projectile already in flight");
    }

    private static void appliesCommunityArmorFormulaOnlyWhenEnabled() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room gun = new BattleShipModel.Room("gun", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, 10.0, 0, 1.0, "system", 1));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, gun));
        BattleShipModel.Room target = new BattleShipModel.Room("target", "Shield Generator", "Defence", 14, 0, 0, 1, 1,
                0, 1, null, 100, 1, 2, 22.0, "", null, Collections.<BattleShipModel.AiRow>emptyList());
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(target),
                new BattleShipModel.BattleFlags(null, false, false, false, false, null, null, true), 10.0);
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED
                        && e.message.contains("Community armor approximation applied (A=44.0)")),
                "two Armor Lv16 blocks must use A=44 only when community formula is enabled");

        BattleShipModel noOptInDefender = new BattleShipModel("C", "NoOptIn", Collections.singletonList(target),
                new BattleShipModel.BattleFlags(null, false, false, false, false), 10.0);
        ShipBattleEngine.Result noOptIn = new ShipBattleEngine().simulate(attacker, noOptInDefender, 2, 50);
        require(noOptIn.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.UNSUPPORTED_MECHANIC
                        && e.message.contains("community formula opt-in")),
                "armor formula must not be silently assumed when opt-in is disabled");
        require(noOptIn.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED),
                "system damage against armored target must not use an unselected formula");
    }

    private static void distinguishesCloakRoomPresenceFromActiveCloak() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room room = new BattleShipModel.Room("weapon", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 3, "", null, Arrays.asList(
                new BattleShipModel.AiRow(0, 5, "C261", "A036"),
                new BattleShipModel.AiRow(1, 5, "C262", "A037"),
                new BattleShipModel.AiRow(2, 5, "C545", "A036"),
                new BattleShipModel.AiRow(3, 5, "C546", "A037")));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, room),
                new BattleShipModel.BattleFlags(null, false, false, false, false, null, null, false, true, false));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, null, "", null)));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 4, 50);
        long executed = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_EXECUTED).count();
        long skipped = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_SKIPPED).count();
        require(executed == 2 && skipped == 2,
                "cloak presence conditions must be independent from active cloak state");
    }

    private static void evaluatesCurrentAndTargetRoomHpConditions() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room weapon = new BattleShipModel.Room("weapon", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, 20, 100, 3, 0, 0.0, "target", null, Arrays.asList(
                new BattleShipModel.AiRow(0, 5, "C159", "A036"),
                new BattleShipModel.AiRow(1, 5, "C160", "A037"),
                new BattleShipModel.AiRow(2, 5, "C106", "A036"),
                new BattleShipModel.AiRow(3, 5, "C107", "A037")));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, weapon));
        BattleShipModel.Room target = new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                0, 1, null, 80, 100, 1, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList());
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(target));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 4, 50);
        long executed = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_EXECUTED).count();
        long skipped = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_SKIPPED).count();
        require(executed == 2 && skipped == 2,
                "current and target room HP percentage conditions must use exact current/max HP");
    }

    private static void passiveArmorDoesNotBlockEnergyAllocation() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 2, null, "", null);
        BattleShipModel.Room armor = new BattleShipModel.Room("armor", "Armor", "Armor", 16, 1, 0, 1, 1,
                0, 50, null, null, 0, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList());
        BattleShipModel.Room weapon = new BattleShipModel.Room("weapon", "Bolter", "Weapon", 5, 2, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, null, "unknown"));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, armor, weapon));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 2, null, "", null)));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 1, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.ENERGY_ALLOCATED && e.roomId.equals("weapon")),
                "passive Armor geometry must not prevent known weapon power allocation");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.UNSUPPORTED_MECHANIC
                        && e.message.contains("Energy allocation stopped")),
                "passive Armor placements must not make ship energy state incomplete");
    }

    private static void evaluatesCooldownAndReloadConditionsPerTick() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room weapon = new BattleShipModel.Room("weapon", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, 10, 10, 1, 0, 0.0, "target",
                new BattleShipModel.Weapon(2, 2, 1.0, 0, 1.0, "system", 0), Arrays.asList(
                new BattleShipModel.AiRow(0, 5, "C181", "A004"),
                new BattleShipModel.AiRow(1, 5, "C143", "A036"),
                new BattleShipModel.AiRow(2, 5, "C180", "A004")));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, weapon));
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(
                new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                        -1, 1, 10, 10, -1, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList())),
                new BattleShipModel.BattleFlags(null, false, false, false, false));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 3, 50);
        long executed = result.events.stream().filter(e -> e.type == ShipBattleEngine.EventType.AI_ROW_EXECUTED).count();
        require(executed == 3, "reload/cooldown conditions must read the room state at the start of each tick");
    }

    private static void absorbsDamageWithShieldAndSupportsBypass() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room gun = new BattleShipModel.Room("gun", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, 3.0, 0, 1.0, "system", 1, null, 2.0, false));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, gun));
        BattleShipModel.Room target = new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, 10, -1, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList());
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(target),
                new BattleShipModel.BattleFlags(null, true, false, false, false), 10.0,
                new BattleShipModel.ShieldState(5.0));
        require(gun.weapon.shieldDamage != null && gun.weapon.shieldDamage == 2.0, "shield damage fixture must retain exact value");
        require(defender.shield.currentHp == 5.0, "shield HP fixture must retain exact current value");
        ShipBattleEngine.Result absorbed = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        StringBuilder eventDump = new StringBuilder();
        for (ShipBattleEngine.Event event : absorbed.events) eventDump.append(event.type).append(": ").append(event.message).append(" | ");
        require(absorbed.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.SHIELD_DAMAGE
                        && e.message.contains("shield HP 3.0")),
                "active shield must absorb exact supplied shield damage. Events: " + eventDump);
        require(absorbed.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED
                        && e.message.contains("System damage")),
                "system damage must not pass through a still-active shield");

        BattleShipModel.Room bypassGun = new BattleShipModel.Room("bypass", "Kamikaze", "Drone", 1, 1, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, 3.0, 0, 1.0, "kamikaze", 1, null, null, true));
        BattleShipModel bypassAttacker = new BattleShipModel("C", "Bypass", Arrays.asList(reactor, bypassGun));
        ShipBattleEngine.Result bypass = new ShipBattleEngine().simulate(bypassAttacker, defender, 2, 50);
        require(bypass.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED
                        && e.message.contains("System damage 3.0")),
                "explicit bypassShield must allow damage through active shields");
    }

    private static void blocksDamageWhenActiveShieldHpIsUnknown() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room gun = new BattleShipModel.Room("gun", "Bolter", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, 3.0, 0, 1.0, "system", 1, null, 2.0, false));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, gun));
        BattleShipModel.Room target = new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, 10, -1, 0, 0.0, "", null, Collections.<BattleShipModel.AiRow>emptyList());
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(target),
                new BattleShipModel.BattleFlags(null, true, false, false, false));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.UNSUPPORTED_MECHANIC
                        && e.message.contains("exact current shield HP")),
                "active shield with unknown HP must not be treated as absent");
        require(result.events.stream().noneMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED),
                "damage must remain unresolved until shield HP is supplied");
    }

    private static void appliesApDamageThroughArmor() {
        BattleShipModel.Room reactor = new BattleShipModel.Room("reactor", "Small Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, null, "", null);
        BattleShipModel.Room gun = new BattleShipModel.Room("gun", "Penetrator", "Weapon", 5, 1, 0, 1, 1,
                1, 1, null, null, 1, "target", new BattleShipModel.Weapon(1, 0, null, 0, 1.0, "AP", 1,
                null, null, false, 5.0));
        BattleShipModel attacker = new BattleShipModel("A", "Attacker", Arrays.asList(reactor, gun));
        BattleShipModel.Room target = new BattleShipModel.Room("target", "Reactor", "Reactor", 9, 0, 0, 1, 1,
                -1, 1, 10, 100, 100, -1, 2, 22.0, "", null, Collections.<BattleShipModel.AiRow>emptyList());
        BattleShipModel defender = new BattleShipModel("B", "Defender", Collections.singletonList(target),
                new BattleShipModel.BattleFlags(null, false, false, false, false));
        ShipBattleEngine.Result result = new ShipBattleEngine().simulate(attacker, defender, 2, 50);
        ShipBattleEngine.Result limited = new ShipBattleEngine().simulate(attacker, defender, 2, 50, 1);
        require(limited.events.size()==1 && limited.totalEvents==result.events.size()
                        && limited.ticksRun==result.ticksRun
                        && java.util.Objects.equals(limited.winnerShipId,result.winnerShipId),
                "Bounded log preserves simulation outcome/count");
        boolean cancelled = false;
        try {
            Thread.currentThread().interrupt();
            new ShipBattleEngine().simulate(attacker, defender, 2, 50, 1);
        } catch (java.util.concurrent.CancellationException expected) { cancelled = true; }
        finally { Thread.interrupted(); }
        require(cancelled, "Interrupted simulation should cancel");
        require(result.events.stream().anyMatch(e -> e.type == ShipBattleEngine.EventType.DAMAGE_APPLIED
                        && e.message.contains("AP damage 5.0") && e.message.contains("target HP 95.0")),
                "AP damage must bypass adjacent armor without applying System Damage reduction");
    }

}
