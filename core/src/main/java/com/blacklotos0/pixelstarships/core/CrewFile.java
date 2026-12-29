package com.blacklotos0.pixelstarships.core;

public final class CrewFile {
    private final String id;
    private final String awsFilename;
    private final String filename;
    private final long size;

    public CrewFile(String id, String awsFilename, String filename, long size) {
        this.id = require(id, "file id");
        this.awsFilename = require(awsFilename, "AWS filename");
        this.filename = require(filename, "filename");
        if (size < 0) throw new IllegalArgumentException("File size cannot be negative");
        this.size = size;
    }

    private static String require(String value, String label) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(label + " cannot be empty");
        return value.trim();
    }

    public String getId() { return id; }
    public String getAwsFilename() { return awsFilename; }
    public String getFilename() { return filename; }
    public long getSize() { return size; }
}
