package com.blacklotos0.pixelstarships.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CrewPart {
    private final String id;
    private final String name;
    private final String type;
    private final String standardSpriteId;
    private final String actionSpriteId;
    private final Map<String, String> sourceFields;

    public CrewPart(String id, String name, String type, String standardSpriteId, String actionSpriteId) {
        this(id, name, type, standardSpriteId, actionSpriteId, Collections.emptyMap());
    }

    public CrewPart(String id, String name, String type, String standardSpriteId, String actionSpriteId,
                    Map<String, String> sourceFields) {
        this.id = require(id, "part id");
        this.name = require(name, "part name");
        this.type = require(type, "part type");
        this.standardSpriteId = standardSpriteId == null || standardSpriteId.trim().isEmpty() ? "0" : standardSpriteId.trim();
        this.actionSpriteId = actionSpriteId == null || actionSpriteId.trim().isEmpty() ? "0" : actionSpriteId.trim();
        this.sourceFields = Collections.unmodifiableMap(new LinkedHashMap<>(sourceFields == null ? Collections.emptyMap() : sourceFields));
    }

    private static String require(String value, String label) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(label + " cannot be empty");
        return value.trim();
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getType() { return type; }
    public String getStandardSpriteId() { return standardSpriteId; }
    public String getActionSpriteId() { return actionSpriteId; }
    public String getSourceField(String key) { return sourceFields.get(key); }
    public Map<String, String> getSourceFields() { return sourceFields; }
}
