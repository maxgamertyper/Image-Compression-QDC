package com.maxgamertyper1.compressor;

// this will be more robust later, i just need to disable corners to i can make this work and then make corners work!

public record CompressionConfig(
        boolean cornersEnabled,
        int minRectangleArea,
        int minShapeSize
) {
    public static final CompressionConfig DEFAULT = new CompressionConfig(false, 8, 8); // arbitrary

    public static final CompressionConfig OLD = new CompressionConfig(true, 8, 8); // arbitrary

    public CompressionConfig {  // compact constructor: validate once
        if (minRectangleArea < 1) throw new IllegalArgumentException("minRectangleArea must be >= 1");
    }
}