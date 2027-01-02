package com.blacklotos0.pixelstarships.core;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CrewCatalog {
    private final Map<String, String> metadata;
    private final List<CrewDesign> characters;
    private final List<CrewCollection> collections;
    private final Map<String, CrewDesign> charactersById;
    private final Map<String, CrewCollection> collectionsById;
    private final Map<String, CrewSprite> spritesById;
    private final Map<String, CrewFile> filesById;

    public CrewCatalog(Map<String, String> metadata, List<CrewDesign> characters,
                       List<CrewCollection> collections, List<CrewSprite> sprites, List<CrewFile> files) {
        this.metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata == null ? Collections.emptyMap() : metadata));
        this.characters = Collections.unmodifiableList(new ArrayList<>(characters == null ? Collections.emptyList() : characters));
        this.collections = Collections.unmodifiableList(new ArrayList<>(collections == null ? Collections.emptyList() : collections));
        this.charactersById = indexCharacters(this.characters);
        this.collectionsById = indexCollections(this.collections);
        this.spritesById = indexSprites(sprites);
        this.filesById = indexFiles(files);
        if (this.characters.isEmpty() || this.collections.isEmpty() || this.spritesById.isEmpty() || this.filesById.isEmpty()) {
            throw new IllegalArgumentException("Crew catalog is incomplete");
        }
        for (CrewSprite sprite : this.spritesById.values()) {
            CrewFile file = this.filesById.get(sprite.getImageFileId());
            if (file == null) throw new IllegalArgumentException("Sprite " + sprite.getId() + " references missing file " + sprite.getImageFileId());
            String encodedPath = sprite.getImageUrl().substring("https://pixelstarships.s3.amazonaws.com/".length());
            String decodedPath;
            try {
                decodedPath = URLDecoder.decode(encodedPath, StandardCharsets.UTF_8.name());
            } catch (java.io.UnsupportedEncodingException impossible) {
                throw new IllegalStateException("UTF-8 is unavailable", impossible);
            }
            if (!decodedPath.equals(file.getAwsFilename())) {
                throw new IllegalArgumentException("Sprite " + sprite.getId() + " URL does not match its official file record");
            }
        }
        for (CrewDesign character : this.characters) {
            if (!"0".equals(character.getCollectionId()) && !this.collectionsById.containsKey(character.getCollectionId())) {
                throw new IllegalArgumentException("Character " + character.getId() + " references missing collection " + character.getCollectionId());
            }
            if (!"0".equals(character.getProfileSpriteId()) && !this.spritesById.containsKey(character.getProfileSpriteId())) {
                throw new IllegalArgumentException("Character " + character.getId() + " references missing profile sprite " + character.getProfileSpriteId());
            }
            for (CrewPart part : character.getParts()) {
                String standard = part.getStandardSpriteId();
                String action = part.getActionSpriteId();
                if (!"0".equals(standard) && !this.spritesById.containsKey(standard)) {
                    throw new IllegalArgumentException("Character " + character.getId() + " references missing standard sprite " + standard);
                }
                if (!"0".equals(action) && !this.spritesById.containsKey(action)) {
                    throw new IllegalArgumentException("Character " + character.getId() + " references missing action sprite " + action);
                }
            }
        }
    }

    private static Map<String, CrewDesign> indexCharacters(List<CrewDesign> rows) {
        Map<String, CrewDesign> map = new LinkedHashMap<>();
        for (CrewDesign row : rows) if (map.put(row.getId(), row) != null) throw new IllegalArgumentException("Duplicate crew ID " + row.getId());
        return Collections.unmodifiableMap(map);
    }
    private static Map<String, CrewCollection> indexCollections(List<CrewCollection> rows) {
        Map<String, CrewCollection> map = new LinkedHashMap<>();
        for (CrewCollection row : rows) if (map.put(row.getId(), row) != null) throw new IllegalArgumentException("Duplicate collection ID " + row.getId());
        return Collections.unmodifiableMap(map);
    }
    private static Map<String, CrewSprite> indexSprites(List<CrewSprite> rows) {
        Map<String, CrewSprite> map = new LinkedHashMap<>();
        if (rows != null) for (CrewSprite row : rows) if (map.put(row.getId(), row) != null) throw new IllegalArgumentException("Duplicate sprite ID " + row.getId());
        return Collections.unmodifiableMap(map);
    }
    private static Map<String, CrewFile> indexFiles(List<CrewFile> rows) {
        Map<String, CrewFile> map = new LinkedHashMap<>();
        if (rows != null) for (CrewFile row : rows) if (map.put(row.getId(), row) != null) throw new IllegalArgumentException("Duplicate file ID " + row.getId());
        return Collections.unmodifiableMap(map);
    }

    public Map<String, String> getMetadata() { return metadata; }
    public List<CrewDesign> getCharacters() { return characters; }
    public List<CrewCollection> getCollections() { return collections; }
    public CrewDesign getCharacter(String id) { return charactersById.get(id); }
    public CrewCollection getCollection(String id) { return collectionsById.get(id); }
    public CrewSprite getSprite(String id) { return spritesById.get(id); }
    public CrewFile getFile(String id) { return filesById.get(id); }
    public int getCharacterCount() { return characters.size(); }
    public int getCollectionCount() { return collections.size(); }
}
