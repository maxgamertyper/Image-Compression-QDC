package com.maxgamertyper1.CodecIO.Encoding;

import com.maxgamertyper1.Logger;
import com.maxgamertyper1.compressor.ChunkProcessor;
import com.maxgamertyper1.compressor.CompressionConfig;
import com.maxgamertyper1.compressor.PaethProcessor;
import com.maxgamertyper1.compressor.SpatialCompressor;
import com.maxgamertyper1.datatypes.*;
import com.maxgamertyper1.datatypes.records.RectangleRepresentative;
import com.maxgamertyper1.imagereading.ImageMeta;
import com.maxgamertyper1.imagereading.ImageReader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;

public class EncodingManager {
    private final Path inFilePath;
    private final Path outFilePath;
    private final CompressionConfig config;

    public EncodingManager(Path inFilePath, Path outFilePath, CompressionConfig config) {
        this.inFilePath = inFilePath;
        this.outFilePath = outFilePath;
        this.config = config;
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB (%d bytes)", bytes / 1024.0, bytes);
        return String.format("%.2f MB (%d bytes)", bytes / (1024.0 * 1024), bytes);
    }

    public void encodeFile() throws IOException {
        File imageFile = inFilePath.toFile();
        ImageReader reader = new ImageReader(imageFile);

        Logger.info("Reading image file: " + imageFile.getAbsolutePath());
        Logger.setTime();

        ImageRepresentative image = reader.readImageFile();
        ImageMeta metaData = image.getMetaData();

        Logger.info("Finished reading image file!");
        Logger.info(
                "Detected Grayscale: " + metaData.grayscale() + '\n' +
                        "Opaque: " + metaData.opaque() + '\n' +
                        "Height: " + metaData.height() + '\n' +
                        "Width: " + metaData.width() + '\n' +
                        "Flatsize: " + metaData.flatsize() + '\n' +
                        "Original Name: " + metaData.metaImageName() + '\n' +
                        "Original Type: " + metaData.fileType() + '\n' +
                        "Original Size: " + Files.size(inFilePath) + " bytes"
        );

        ArrayList<String> channels = new ArrayList<String>();
        for (ColorChannel channel : image.getColorChannels()) {
            channels.add(channel.getChannelType().name());
        }

        Logger.verbose("Detected Color Channels (" + channels.size() + "): " + channels);

        for (ColorChannel channel : image.getColorChannels()) {
            Logger.dump("Channel: " + channel.getChannelType(),
                    () -> "Received Pixels:\n" + Arrays.toString(channel.getChannelData()) + "\n\n"
            );
        }

        //NOTE: will need to adjust the ImageRep instantiation
        Logger.setTime();
        ImageRepresentative paethImage = PaethProcessor.paethEncode(image);
        Logger.info("Finished Paeth Encoding image pixel data!");
        Logger.logTime();

        Logger.verbose("Paeth Encoding Output: ");
        for (ColorChannel channel : paethImage.getColorChannels()) {
            Logger.verbose("Channel: " + channel.getChannelType());
            Logger.verbose("Initial Value: " +
                    paethImage.getInitialPixels()[paethImage.getChannelIndex(channel.getChannelType())]);

            Logger.dump("Paeth Values:\n", () -> Arrays.toString(channel.getChannelData()));
        }
        //NOTE: had to adjust initial pixel length since it needs to be set before, related to above note

        Logger.setTime();
        ChunkProcessor chunkProcessor = new ChunkProcessor(paethImage);
        ChunkedImageRepresentative chunkedImage = chunkProcessor.chunkImage();
        chunkedImage.sequentiallyOrder();
        Logger.info("Finished chunking image file!");
        Logger.logTime();

        for (ChunkedColorChannel channel : chunkedImage.getChunkedChannels()) {
            Logger.verbose("Channel: " + channel.getChannelType());

            PixelChunk[] chunks = channel.getChannelChunks();
            Logger.verbose("Pixel Chunks: " + chunks.length);
            Logger.dump("Chunk Data:\n", () -> Arrays.toString(chunks));

            int[] isolatedPixels = channel.getChannelIsolatedIndexes();
            Logger.verbose("Isolated Pixels: " + isolatedPixels.length);
            Logger.dump("Pixel Indexes:\n", () -> Arrays.toString(isolatedPixels));

            int[] correspondingColors = channel.getChannelIsolatedCorrespondingColor();
            Logger.verbose("Corresponding Colors: " + correspondingColors.length);
            Logger.dump("Color Data:\n", () -> Arrays.toString(correspondingColors));
        }

        Logger.setTime();
        SpatialCompressor compressor = new SpatialCompressor(chunkedImage, config);
        CompressedImageRepresentative compressedImage = compressor.QuadralizedDataCompressed();
        compressedImage.sortChannelOrder();
        Logger.info("Finished compressing image file!");
        Logger.logTime();
        Logger.wholeTime();

        for (CompressedColorChannel channel : compressedImage.getCompressedChannels()) {
            Logger.verbose("Channel: " + channel.getChannelColorType());
            Logger.verbose("Initial Pixel: " + channel.getInitialPixel());

            RectangleRepresentative[] rects = channel.getBuiltRectangles();
            Logger.verbose("Rectangles: " + rects.length);
            Logger.dump("Rectangle Data:\n", () -> Arrays.toString(rects));
            Logger.dump("Pixels Covered by Rectangles: ", () -> {
                int coveredPixels = 0;
                for (RectangleRepresentative rect : rects) {
                    coveredPixels += rect.area();
                }
                return Integer.toString(coveredPixels);
            });

            int[] isolatedPixels = channel.getIsolatedIndexes();
            Logger.verbose("Isolated Pixels: " + isolatedPixels.length);
            Logger.dump("Pixel Indexes:\n", () -> Arrays.toString(isolatedPixels));

            int[] correspondingColors = channel.getCorrespondingIsolatedValues();
            Logger.verbose("Corresponding Colors: " + correspondingColors.length);
            Logger.dump("Color Data:\n", () -> Arrays.toString(correspondingColors));
        }

        Logger.info("Starting to encode file!");
        Logger.setTime();

        QDCEncoder encoder = new QDCEncoder(compressedImage, outFilePath, config);

        encoder.writeMetadata();
        Logger.verbose("Wrote file metadata!");
        for (int i = 0; i < compressedImage.getCompressedChannels().length; i++) {
            encoder.processChannel(i);
            Logger.verbose("Finished Processing channel: " + i);
        }
        encoder.finalizeFile();
        Logger.verbose("Finalized encoded file!");

        Logger.info("Finished encoding image file!");
        Logger.logTime();
        Logger.wholeTime();

        long outSize = Files.size(outFilePath);
        long originalSize = Files.size(inFilePath);
        long rawSize = (long) metaData.flatsize() * compressedImage.getCompressedChannels().length;

        Logger.info(String.format(
                "Output Size: %s%nRaw Pixel Size: %s%nOutput is %.1f%% of original file, %.1f%% of raw pixels",
                formatSize(outSize),
                formatSize(rawSize),
                100.0 * outSize / originalSize,
                100.0 * outSize / rawSize)
        );
    }
}
