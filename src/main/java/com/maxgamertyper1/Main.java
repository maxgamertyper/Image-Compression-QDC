package com.maxgamertyper1;

import com.maxgamertyper1.CodecIO.Assembly.QDCDisassembler;
import com.maxgamertyper1.CodecIO.Decoding.QDCDecoder;
import com.maxgamertyper1.CodecIO.Encoding.EncodingManager;
import com.maxgamertyper1.CodecIO.Encoding.QDCEncoder;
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
import java.util.zip.DataFormatException;

//TIP To <b>Run</b> code, press <shortcut actionId="Run"/> or
// click the <icon src="AllIcons.Actions.Execute"/> icon in the gutter.
public class Main {

    public static void main(String[] args) throws IOException, DataFormatException {
        if (args.length == 0) {
            printHelp();
            System.exit(2);
        }
        boolean verbose = false;
        boolean overwrite = false;
        Path in = null, out = null;
        String mode = args[0];

        for (int i = 1; i < args.length; i++) {
            switch (args[i].toLowerCase()) {
                case "-quiet" -> Logger.setLevel(Logger.QUIET_LEVEL);
                case "-verbose" -> Logger.setLevel(Logger.VERBOSE_LEVEL);
                case "-dump" -> Logger.setLevel(Logger.DUMP_LEVEL);
                case "-in"  -> in  = resolvePath(valueAfter(args, i++));
                case "-out" -> out = resolvePath(valueAfter(args, i++));
                case "-overwrite" -> overwrite = true;
                case "-h", "--help" -> {
                    printHelp();
                    return;
                }
                default -> fail("Unknown option: " + args[i]);
            }
        }
        if (in == null) {fail("Missing -in <file>"); return;}

        Logger.verbose("Log level: " + Logger.getLevel());

        Logger.logTime();
        switch (mode) {
            case "encode"      -> encode(in, out, overwrite);
            case "decode"      -> decode(in, out, overwrite);
            case "disassemble" -> disassemble(in, out, overwrite);
            default            -> fail("Unknown command: " + mode);
        }
    }

    private static void checkConflictingPaths(Path inPath, Path outPath, boolean overwrite) throws IOException {
        if (Files.exists(inPath) && Files.exists(outPath) && Files.isSameFile(inPath, outPath))
            throw new IOException("Output must differ from input: " + outPath);
        if (Files.exists(outPath) && !overwrite)
            throw new IOException("Output already exists (use -overwrite): " + outPath);

        Files.createDirectories(outPath.getParent());
    }

    private static String valueAfter(String[] args, int i) {
        if (i + 1 >= args.length) fail(args[i] + " needs a value");
        return args[i + 1];
    }

    private static void fail(String message) {
        System.err.println(message);
        printHelp();
        System.exit(2);
    }

    private static Path resolvePath(String raw) {
        Path p = Path.of(raw.trim());
        return p.toAbsolutePath().normalize();
    }

    static Path defaultOutput(Path in, String newExtension) {
        String name = in.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return Path.of(base + newExtension).toAbsolutePath().normalize();
    }

    public static void encode(Path inFilePath, Path outFilePath, boolean overwrite) throws IOException {
        if (outFilePath == null) outFilePath = defaultOutput(inFilePath,"qdc");
        checkConflictingPaths(inFilePath, outFilePath, overwrite);

        EncodingManager manager = new EncodingManager(inFilePath, outFilePath);
        manager.encodeFile();
    }

    public static void disassemble(Path inFilePath, Path outFilePath, boolean overwrite) throws IOException {
        if (outFilePath == null) outFilePath = defaultOutput(inFilePath,".qdca");
        checkConflictingPaths(inFilePath, outFilePath, overwrite);
        try (QDCDisassembler ds = new QDCDisassembler(inFilePath, outFilePath)) {
            ds.dissassemble();
        }
    }

    public static void decode(Path inFilePath, Path outFilePath, boolean overwrite) throws IOException, DataFormatException {
        if (outFilePath == null) outFilePath = defaultOutput(inFilePath,".png");
        checkConflictingPaths(inFilePath, outFilePath, overwrite);

        Path potentialJPGPath = defaultOutput(inFilePath,".jpg");
        checkConflictingPaths(inFilePath, potentialJPGPath, overwrite);

        try (QDCDecoder dc = new QDCDecoder(inFilePath, outFilePath)) {
            dc.decode();
        }
    }

    public static void printHelp() {
        System.out.println("\n===== Quadralized Data Codec Help =====");
        System.out.println("Usage: java -jar qdc.jar [mode] -in <input-file> [flags]");

        System.out.println("\nModes:");
        System.out.println("  encode            Takes an image file (supports PNG and JPG, but test your luck) and encodes it into a QDC file");
        System.out.println("  decode            Takes a QDC file and outputs the original PNG or JPG (defaults to PNG if not defined)");
        System.out.println("  disassemble       " +
                "Takes a QDC file and outputs a QDCA file (just a text file, open it in notepad to get a detailed breakdown of the image)");
        System.out.println("\n==============================================================================");

        System.out.println("\nRequired Flags:");
        System.out.println("  -in <file>        Path to the input image file (e.g., test.png)");
        System.out.println("\n==============================================================================");

        System.out.println("\nOptional Options:");
        System.out.println("  -out <file>       Path to save the processed output file");
        System.out.println("  -overwrite        Overwrite the output file if it already exists");
        System.out.println("  -quiet            Disable progress reports (only print error messages)");
        System.out.println("  -verbose          Enable detailed progress and configuration logs");
        System.out.println("  -dump             Enable deep debug logging (includes raw pixel/filter data)");
        System.out.println("  -h, --help        Display this help menu and exit");
        System.out.println("\n==============================================================================");

        System.out.println("\nExample:");
        System.out.println("  java -jar qdc.jar encode -verbose -in test.png -out output.qdc\n");
        System.out.println("\n==============================================================================");
    }
}