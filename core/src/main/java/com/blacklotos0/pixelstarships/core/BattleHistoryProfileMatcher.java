package com.blacklotos0.pixelstarships.core;

public final class BattleHistoryProfileMatcher {
    private BattleHistoryProfileMatcher() { }

    public static boolean belongsToProfile(String savedProfile, String activeProfile) {
        if (activeProfile == null || activeProfile.isEmpty()) return false;
        return savedProfile == null || savedProfile.isEmpty() || activeProfile.equals(savedProfile);
    }
}
