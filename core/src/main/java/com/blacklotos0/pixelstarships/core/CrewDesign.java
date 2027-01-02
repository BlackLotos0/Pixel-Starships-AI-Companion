package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CrewDesign {
    private final String id;
    private final String nameEn;
    private final String nameRu;
    private final String descriptionEn;
    private final String descriptionRu;
    private final String rarity;
    private final String gender;
    private final String race;
    private final String collectionId;
    private final String ability;
    private final String abilityArgument;
    private final String abilityFinalArgument;
    private final String profileSpriteId;
    private final int minShipLevel;
    private final int maxLevel;
    private final Map<String, Double> baseStats;
    private final Map<String, Double> finalStats;
    private final List<CrewPart> parts;
    private final Map<String, String> sourceFields;

    public CrewDesign(String id, String nameEn, String nameRu, String descriptionEn, String descriptionRu,
                      String rarity, String gender, String race, String collectionId, String ability,
                      String abilityArgument, String abilityFinalArgument, String profileSpriteId,
                      int minShipLevel, int maxLevel, Map<String, Double> baseStats,
                      Map<String, Double> finalStats, List<CrewPart> parts) {
        this(id, nameEn, nameRu, descriptionEn, descriptionRu, rarity, gender, race, collectionId,
                ability, abilityArgument, abilityFinalArgument, profileSpriteId, minShipLevel, maxLevel,
                baseStats, finalStats, parts, Collections.emptyMap());
    }

    public CrewDesign(String id, String nameEn, String nameRu, String descriptionEn, String descriptionRu,
                      String rarity, String gender, String race, String collectionId, String ability,
                      String abilityArgument, String abilityFinalArgument, String profileSpriteId,
                      int minShipLevel, int maxLevel, Map<String, Double> baseStats,
                      Map<String, Double> finalStats, List<CrewPart> parts, Map<String, String> sourceFields) {
        this.id = require(id, "character design id");
        this.nameEn = require(nameEn, "English name");
        this.nameRu = nameRu == null ? "" : nameRu.trim();
        this.descriptionEn = descriptionEn == null ? "" : descriptionEn;
        this.descriptionRu = descriptionRu == null ? "" : descriptionRu;
        this.rarity = rarity == null ? "" : rarity;
        this.gender = gender == null ? "" : gender;
        this.race = race == null ? "" : race;
        this.collectionId = collectionId == null || collectionId.trim().isEmpty() ? "0" : collectionId.trim();
        this.ability = ability == null ? "" : ability;
        this.abilityArgument = abilityArgument == null ? "" : abilityArgument;
        this.abilityFinalArgument = abilityFinalArgument == null ? "" : abilityFinalArgument;
        this.profileSpriteId = profileSpriteId == null || profileSpriteId.trim().isEmpty() ? "0" : profileSpriteId.trim();
        if (minShipLevel < 0 || maxLevel < 1) throw new IllegalArgumentException("Invalid crew level metadata");
        this.minShipLevel = minShipLevel;
        this.maxLevel = maxLevel;
        this.baseStats = immutableStats(baseStats);
        this.finalStats = immutableStats(finalStats);
        this.parts = Collections.unmodifiableList(new ArrayList<>(parts == null ? Collections.emptyList() : parts));
        this.sourceFields = Collections.unmodifiableMap(new LinkedHashMap<>(sourceFields == null ? Collections.emptyMap() : sourceFields));
    }

    private static String require(String value, String label) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(label + " cannot be empty");
        return value.trim();
    }

    private static Map<String, Double> immutableStats(Map<String, Double> values) {
        Map<String, Double> copy = new LinkedHashMap<>();
        if (values != null) copy.putAll(values);
        for (CrewStat stat : CrewStat.values()) {
            Double value = copy.get(stat.getApiKey());
            if (value == null || !Double.isFinite(value) || value < 0) {
                throw new IllegalArgumentException("Missing or invalid crew stat: " + stat.getApiKey());
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    public String getId() { return id; }
    public String getNameEn() { return nameEn; }
    public String getNameRu() { return nameRu; }
    public String getDisplayName() { return nameRu.isEmpty() ? nameEn : nameRu; }
    public String getDescriptionEn() { return descriptionEn; }
    public String getDescriptionRu() { return descriptionRu; }
    public String getDisplayDescription() { return descriptionRu.isEmpty() ? descriptionEn : descriptionRu; }
    public String getRarity() { return rarity; }
    public String getGender() { return gender; }
    public String getRace() { return race; }
    public String getCollectionId() { return collectionId; }
    public String getAbility() { return ability; }
    public String getAbilityArgument() { return abilityArgument; }
    public String getAbilityFinalArgument() { return abilityFinalArgument; }
    public String getProfileSpriteId() { return profileSpriteId; }
    public int getMinShipLevel() { return minShipLevel; }
    public int getMaxLevel() { return maxLevel; }
    public List<CrewPart> getParts() { return parts; }
    public double getBaseStat(CrewStat stat) { return getStat(baseStats, stat); }
    public double getFinalStat(CrewStat stat) { return getStat(finalStats, stat); }
    public Map<String, Double> getBaseStats() { return baseStats; }
    public Map<String, Double> getFinalStats() { return finalStats; }
    public String getSourceField(String key) { return sourceFields.get(key); }
    public Map<String, String> getSourceFields() { return sourceFields; }

    private static double getStat(Map<String, Double> values, CrewStat stat) {
        if (stat == null) throw new IllegalArgumentException("Crew stat is required");
        return values.get(stat.getApiKey());
    }
}
