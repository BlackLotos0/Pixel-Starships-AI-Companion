package com.blacklotos0.pixelstarships.core;

/** Legacy manual-rating model retained only for old self-tests; not an official crew record. */
@Deprecated
public final class CrewCandidate {
    private final String name;
    private final int rating;

    public CrewCandidate(String name, int rating) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Crew name cannot be empty.");
        }
        if (rating < 0 || rating > 100) {
            throw new IllegalArgumentException("Crew rating must be between 0 and 100.");
        }
        this.name = name.trim();
        this.rating = rating;
    }

    public String getName() {
        return name;
    }

    public int getRating() {
        return rating;
    }
}
