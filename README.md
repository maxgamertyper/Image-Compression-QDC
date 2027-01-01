# Quadralized Data Codec (QDC)

A lossless image codec written in Java. It takes PNG or JPG images, encodes them
into a custom `.qdc` format, and decodes them back.

![How QDC encodes an image](docs/pipeline.gif)

Gray means the pixel matched Paeth's prediction exactly. White and black
mark positive and negative differences.

## Quick Links
- [How It Works](#how-it-works)
- [Get Started](#get-started)
- [Benchmarks](#benchmarks)
- [Challenges and Optimizations](#challenges-and-optimizations)
- [Disassembly](#disassembly)
- [Technical Documentation](#technical-documentation)
- [Future Improvements](#future-improvements)
- [Development Process](#development-process)
- [Why I Built This](#why-i-built-this)
- [License](#license)

## How It Works

1. Split the image into color channels.
2. Apply Paeth filtering to make pixel values easier to compress.
3. Group matching values into connected shapes.
4. Break larger shapes into rectangles and store the rest as isolated pixels.
5. Bit-pack the result into a `.qdc` file.

For more specifics, check out [docs/COMPRESSION.md](docs/COMPRESSION.md)

### System Architecture

```mermaid
flowchart TD
    A["Input Image (PNG / JPG)"]
    B["QDC Encoder"]
    C["QDC Binary File (.qdc)"]
    D["QDC Decoder"]
    E["Output Image"]
    F["QDC Disassembler"]
    G["QDCA Representation (.qdca)"]

    A --> B
    B --> C
    C --> D --> E
    C --> F --> G
```

## Get Started

Install the latest release version or clone the repository and build it using Gradle.

Then cd into the directory of the qdc jar file.

`cd jar/directory/location`

You can then encode, decode, or disassemble an image using the following commands.

```
java -jar qdc.jar encode -in input.png -out output.qdc
java -jar qdc.jar decode -in output.qdc -out decoded.png
java -jar qdc.jar disassemble -in output.qdc
```

Run with `-h` for all flags, or `-c` for configuration options.

## Benchmarks

|                      Image                       |    PNG Size     |    QDC Size     | QDC vs. PNG | Image Dimensions |
|:------------------------------------------------:|:---------------:|:---------------:|:-----------:|:----------------:|
|     [Yellow Square](docs/yellow_square.png)      |   `125 bytes`   |   `85 bytes`    |    -32%     |     20 x 20      |
|             [Hi Image](docs/hi.png)              |   `205 bytes`   |   `254 bytes`   |   +23.9%    |     20 x 20      |
|  [Screenshot of Code](docs/code_screenshot.png)  | `53,043 bytes`  | `77,626 bytes`  |   +46.3%    |    873 x 427     |
| [Cake Pixel Art](docs/pikura-cake-pixel-art.png) | `70,606 bytes`  | `59,136 bytes`  |   -17.2%    |   1920 x 1707    |
|         Lenna (omitted due to copyright)         | `473,831 bytes` | `531,295 bytes` |   +12.1%    |    512 x 512     |

*The cake pixel art is courtesy of [Pikurā on Pixabay](https://pixabay.com/illustrations/cake-dessert-food-pastry-delicious-9126296/)*

Decoded images were compared against their source images using pixel-wise subtraction to verify lossless reconstruction.

> Note: Yellow Square is a best case scenario for this kind of
> format so it should not be used as a good representation of the format overall.

A positive percentage in `QDC vs. PNG` means that the `QDC` representation of the 
image was larger than the `PNG` representation.

From these benchmarks, we can currently take away:
- QDC performs well on certain images with large regions of repeated color.
- It currently performs worse than PNG on the more complex examples tested.
- The results are preliminary and depend heavily on image characteristics.

## Challenges and Optimizations

There were three major challenges during development: 
slow compression, high memory usage, and Java's object-allocation overhead.

**Slow compression.** One screenshot (873 x 427) took about 10.8s to encode, mostly
in the rectangle search. I used VisualVM to analyze what was taking the most time
by using the CPU sampler. The bottleneck turned out to be rectangle calculation. While it
is a greedy algorithm, it was way longer than I expected. By caching the rectangles calculated for each cut corner, I 
reduced encoding time to 1.9s while maintaining identical output.

**Auto-boxing.** Java's `ArrayList<Integer>` wraps each `int` in an
object, which adds overhead to both space and time. As a result,
I wrote my own primitive `int` array list to store the values directly.

**RAM usage.** Memory use was high (as a result of large int[][]),
so I replaced them with bitsets (after adjusting the algorithm), 
which track true/false data using about one bit per entry.

## Disassembly

QDC includes a custom disassembler that converts binary `.qdc` files
into a human-readable, assembly-like `.qdca` representation.

The output organizes encoded data into sections for individual color channels and the file tail,
displaying instructions, operands, byte offsets, bit positions, and metadata.
This provides a more accessible view of the underlying binary format without needing to manually interpret individual bits.

The disassembler is useful for inspecting encoded images, debugging the codec, and understanding
how the compression algorithm represents image data.

```
; Example QDCA data
SECTION .channel_red  LOCATION  0x000012
SECTION .channel_red   INITIAL   33

 BYTE_S  |  BIT_S  |  V_LENGTH    OPERATION          VALUE
0x000012 | Bit: 00 | Length: 40  [CHANNEL_META] Payload Length: 25868; Trailing Bits: 5
0x000017 | Bit: 00 | Length: 24  [UNARY_TABLE]  Table Count: 5; Table: [2, 6, 8, 9, 10]
0x00001A | Bit: 00 | Length: 02  [SWITCH_OP]    [OP_RECT]      
0x00001A | Bit: 02 | Length: 34  [OP_RECT]      671x55 RECT: 0
0x00001E | Bit: 04 | Length: 07  [SWITCH_OP]    [OP_RAW]       
0x00001F | Bit: 03 | Length: 11  [OP_RAW]       Paeth Value: 33
0x000020 | Bit: 06 | Length: 11  [OP_RAW]       Paeth Value: -33
```

For a full example, see [docs/yellow_square_qdca.txt](docs/yellow_square_qdca.txt)

## Technical Documentation

Check out [docs/FORMAT.md](docs/FORMAT.md) for more specifics on the file format.

Check out [docs/DECODING.md](docs/DECODING.md) for more specifics on how decoding works.

## Future Improvements

- **Corner encoding:** finish the remaining shape type.
- **Hash checks:** verify each channel's hash to catch corrupted files.
- **Color swap map:** Develop a more compact way to encode color values, potentially using 
Huffman coding. Applying `zlib` to the existing encoded data achieved an 
additional 28% size reduction, suggesting that additional redundancy remains in the encoded data.

## Development Process

The project evolved through several iterations, with changes to the compression algorithm, data structures, 
and binary format. My development notes document the design decisions, experiments, and problems 
encountered throughout development.

All of my notes while developing are stored in [planningblog.txt](PlanningDirectory/PlanningBlog.txt).

For more visuals and connections to the blog check the [PlanningDirectory](PlanningDirectory)

## Why I Built This

This started as an attempt to turn images into equations, like z = x + y,
where z is the color and x and y are the pixel coordinates. I hadn't learned
Calculus 3 yet, so somewhere along the way I pivoted to data compression.
I wanted to experiment with bit-level operations and make image files smaller
where I could. What I learned most is that I really like low-level work, and
it has made me far more interested in computer engineering. The most enjoyable part
was watching the decoder take what looks like random
bits, basically just one huge number, and turn it back into an image.

Additionally, a push to trtansition to the codec was pixel art. I saw that they had
a relatively large file size for how simple some of them could be and felt that it could be made way smaller.
As a result I focused on spatial compression through rectangles and similar items.

## License

This project uses an [Apache 2.0 License](LICENSE)