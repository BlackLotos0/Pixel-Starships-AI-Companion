package com.blacklotos0.pixelstarships.core;

/** Focused contract checks for the BattleContext schema policy. */
public final class BattleContextContractTest {
    public static void main(String[] args) {
        require(BattleContext.isSupportedSchemaVersion(2), "current context schema must be supported");
        require(!BattleContext.isSupportedSchemaVersion(1), "legacy context schema must not be treated as current");
        require(BattleContext.isMigratableSchemaVersion(1), "v1 must be recognized as a migration source");
        require(BattleContext.isMigratableSchemaVersion(2), "v2 must remain readable");
        require(!BattleContext.isMigratableSchemaVersion(3), "future context schemas must remain unsupported");
        require(!BattleContext.isMigratableSchemaVersion(0), "invalid context schema versions must remain unsupported");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
