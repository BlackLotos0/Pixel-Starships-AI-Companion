package com.blacklotos0.pixelstarships.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CrewCollection {
    private final String id;
    private final String nameEn;
    private final String nameRu;
    private final String descriptionEn;
    private final String descriptionRu;
    private final Map<String, String> sourceFields;

    public CrewCollection(String id, String nameEn, String nameRu, String descriptionEn,
                          String descriptionRu, Map<String, String> sourceFields) {
        if (id == null || id.trim().isEmpty() || nameEn == null || nameEn.trim().isEmpty()) {
            throw new IllegalArgumentException("Collection id and English name are required");
        }
        this.id = id.trim();
        this.nameEn = nameEn.trim();
        this.nameRu = nameRu == null ? "" : nameRu.trim();
        this.descriptionEn = descriptionEn == null ? "" : descriptionEn;
        this.descriptionRu = descriptionRu == null ? "" : descriptionRu;
        this.sourceFields = Collections.unmodifiableMap(new LinkedHashMap<>(sourceFields == null ? Collections.emptyMap() : sourceFields));
    }

    public String getId() { return id; }
    public String getNameEn() { return nameEn; }
    public String getNameRu() { return nameRu; }
    public String getDisplayName() { return nameRu.isEmpty() ? nameEn : nameRu; }
    public String getDescriptionEn() { return descriptionEn; }
    public String getDescriptionRu() { return descriptionRu; }
    public String getDisplayDescription() { return descriptionRu.isEmpty() ? descriptionEn : descriptionRu; }
    public String getSourceField(String key) { return sourceFields.get(key); }
    public Map<String, String> getSourceFields() { return sourceFields; }
}
