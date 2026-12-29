package com.blacklotos0.pixelstarships.core;

public final class CrewSprite {
    private final String id;
    private final String imageFileId;
    private final String spriteKey;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final String imageUrl;

    public CrewSprite(String id, String imageFileId, String spriteKey, int x, int y,
                      int width, int height, String imageUrl) {
        this.id = require(id, "sprite id");
        this.imageFileId = require(imageFileId, "image file id");
        this.spriteKey = spriteKey == null ? "" : spriteKey;
        if (x < 0 || y < 0 || width < 1 || height < 1) throw new IllegalArgumentException("Invalid sprite crop rectangle");
        this.x = x; this.y = y; this.width = width; this.height = height;
        if (imageUrl == null || !imageUrl.startsWith("https://pixelstarships.s3.amazonaws.com/")) {
            throw new IllegalArgumentException("Sprite URL must use the official HTTPS asset host");
        }
        this.imageUrl = imageUrl;
    }

    private static String require(String value, String label) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(label + " cannot be empty");
        return value.trim();
    }

    public String getId() { return id; }
    public String getImageFileId() { return imageFileId; }
    public String getSpriteKey() { return spriteKey; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public String getImageUrl() { return imageUrl; }
}
