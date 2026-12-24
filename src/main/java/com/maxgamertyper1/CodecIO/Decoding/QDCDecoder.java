package com.maxgamertyper1.CodecIO.Decoding;

import com.maxgamertyper1.Logger;
import com.maxgamertyper1.compressor.PaethProcessor;
import com.maxgamertyper1.datatypes.ChannelColorTypes;
import com.maxgamertyper1.imagereading.ImageMeta;
import com.maxgamertyper1.imagereading.OriginalFileType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.DataFormatException;

public class QDCDecoder implements AutoCloseable {
    private static final Version DECODER_VERSION = new Version(0,3);

    private final Path outFilePath;
    private File outFile;
    private final Parser QDCParser;

    private int[] initialPixels;
    private int[] imagePixels;
    private ImageMeta metaData;
    private int channelCount;

    public QDCDecoder(Path inFilePath, Path outFileName) throws IOException {
        this.outFilePath = outFileName;
        QDCParser = new Parser(inFilePath);
        boolean isQDCFile = QDCParser.checkFile();

        if (!isQDCFile) throw new IOException("File is not a valid QDC file. File may be corrupt or missing");
    }

    public void decode() throws DataFormatException, IOException {
        Logger.info("Starting to decode file!");
        Logger.setTime();

        metaData = getMetaData();
        if (!checkMetaDataHash())
            throw new DataFormatException("File metadata hash did not match calculated hash, abandoning");

        Logger.verbose("Read metadata: " + metaData.width() + "x" + metaData.height()
                + ", " + channelCount + " channels");

        imagePixels = new int[metaData.flatsize()];
        if (metaData.opaque()) {
            Arrays.fill(imagePixels, 0xFF000000);   // fill alpha channel with 255
        }

        Logger.logTime();
        Logger.info("Finished decoding metadata!");

        for (int i = 0; i < channelCount; i++) {
            ChannelColorTypes channelColor = ChannelColorTypes.getChannelColor(metaData.grayscale(),metaData.opaque(),i);
            Logger.verbose("Decoding channel: " + channelColor);

            ChannelDecoder channelManager = new ChannelDecoder(metaData, QDCParser); // trying to make it easy to thread later
            channelManager.processChannelMeta();
            channelManager.processChannelData();
            channelManager.processChannelTail();

            int[] pixelData = channelManager.getChannelColorData();
            PaethProcessor.paethDecode(pixelData,initialPixels[i], metaData.width()); // in-place

            concatenateChannelData(pixelData, channelColor);
        }
        Logger.info("Finished decoding channels");
        Logger.logTime();

        processTail();
        Logger.info("Finished decoding tail!");
        Logger.logTime();

        finalizeImageFile();
        Logger.info("Finished writing file!");
        Logger.logTime();
        Logger.wholeTime();
    }

    private ImageMeta getMetaData() throws IOException {
        Version compressionVersion = QDCParser.readCompressionVersion();
        if (!DECODER_VERSION.matches(compressionVersion)) throw new IOException(
                "Compression version is not supported; Decoding Version: " +
                        DECODER_VERSION.major() + "." + DECODER_VERSION.minor()
                        + " Received: " + compressionVersion.major() + "." + compressionVersion.minor()
        );

        Dimensions canvas = QDCParser.readCanvasDimensions();
        HeaderFlags flags = QDCParser.readFlag();
        channelCount = QDCParser.getTotalChannels(); // auto calculates it

        OriginalFileType fileType = OriginalFileType.values()[flags.originalType()];
        if (fileType==OriginalFileType.Unknown) fileType = OriginalFileType.PNG; // default to png

        String fileName = outFilePath.getFileName().toString();
        int dotIndex = fileName.lastIndexOf('.');
        fileName = (dotIndex > 0) ? fileName.substring(0, dotIndex) : fileName;
        Path extensionLess = (outFilePath.getParent() != null)
                ? outFilePath.getParent().resolve(fileName)
                : Path.of(fileName);

        outFile = new File(extensionLess +"."+fileType.name().toLowerCase()); // concatenate to XYZ.png / .jpg

        initialPixels = QDCParser.readInitialColors();


        return new ImageMeta(
                canvas.height(),
                canvas.width(),
                flags.isGrayscale(),
                flags.opaque(),
                fileType,
                outFilePath.getFileName().toString()
        );
    }

    private boolean checkMetaDataHash() throws IOException {
        int metaHash = QDCParser.readHash();

        System.out.println("HASH CHECKING NEEDS IMPLEMENTATION");
        return true;
    }

    private void processTail() throws IOException {
        System.out.println("TODO: tail processing should calculate seeks at the start and check the hash");
    }

    private void concatenateChannelData(int[] channelData, ChannelColorTypes channelColor) throws IOException {
        //ARGB
        if (channelColor==ChannelColorTypes.Gray) {
            concatenateGrayscaleData(channelData);
            return;
        }

        int bitShiftCount;

        switch (channelColor) {
            case Alpha -> bitShiftCount = 24;
            case Red -> bitShiftCount = 16;
            case Green -> bitShiftCount = 8;
            case Blue  -> bitShiftCount = 0;
            default -> throw new IllegalArgumentException("Unknown channel color: " + channelColor);
        }

        for (int i=0; i < imagePixels.length ; i++) {
            imagePixels[i] |= (channelData[i] & 0xFF) << bitShiftCount;
        }
    }

    private void concatenateGrayscaleData(int[] grayscaleData) throws IOException {
        for (int i=0; i < imagePixels.length ; i++) {
            imagePixels[i] |= (grayscaleData[i] & 0xFF) * 0x010101; // duplicates the byte over the first 3 aka RGB
        }
    }

    private void finalizeImageFile() throws IOException {
        int width = metaData.width();
        int height = metaData.height();

        int type = metaData.opaque() ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB;
        BufferedImage image = new BufferedImage(width, height, type);
        image.setRGB(0, 0, width, height, imagePixels, 0, width);

        String format = metaData.fileType().name().toLowerCase();
        if (!ImageIO.write(image, format, outFile)) {
            throw new IOException("No image writer for format: " + format);
        }
    }

    @Override
    public void close() {
        // this needs something maybe, im not sure what to put here
    }
}
