# Quadralized Data Codec (QDC)

A lossless image codec written in Java. It takes PNG or JPG images, encodes them
into a custom `.qdc` format, and decodes them back.

![How QDC encodes an image](docs/pipeline.gif)

## How it works

1. Split the image into color channels.
2. Apply Paeth filtering to make pixel values easier to compress.
3. Group matching values into connected shapes.
4. Break larger shapes into rectangles and store the rest as isolated pixels.
5. Bit-pack the result into a `.qdc` file.

## Usage

```
java -jar qdc.jar encode -in input.png -out output.qdc
java -jar qdc.jar decode -in output.qdc -out decoded.png
java -jar qdc.jar disassemble -in output.qdc
```

Run with `-h` for all flags, or `-c` for configuration options.

## Status

A work in progress. It does very well on large areas of flat color, but PNG is
still smaller on the photo and screenshot I've tested. Corner encoding isn't
finished yet.

My development notes are in [planningblog.txt](planningblog.txt).