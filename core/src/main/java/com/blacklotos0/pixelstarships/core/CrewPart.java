package com.blacklotos0.pixelstarships.core;

public final class CrewPart {
    private final String id;
    private final String name;
    private final String type;
    private final String standardSpriteId;
    private final String actionSpriteId;

    public CrewPart(String id, String name, String type, String standardSpriteId, String actionSpriteId) {
        this.id = require(id, "part id");
        this.name = require(name, "part name");
        this.type = require(type, "part type");
        this.standardSpriteId = standardSpriteId == null || standardSpriteId.trim().isEmpty() ? "0" : standardSpriteId.trim();
        this.actionSpriteId = actionSpriteId == null || actionSpriteId.trim().isEmpty() ? "0" : actionSpriteId.trim();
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
}
