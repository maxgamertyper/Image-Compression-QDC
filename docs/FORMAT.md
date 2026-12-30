# The QDC Format

This document describes the binary structure of QDC files,
including file metadata, channel organization, instruction encoding, and file integrity information.
It is intended to serve as a technical reference for implementing QDC readers and writers.

If you would like to see the beginnings of the format, check out
[PlanningDirectory/fileSkeleton.txt](../PlanningDirectory/fileSkeleton.txt).

For more information on decoding structure, see [docs/DECODING.md](DECODING.md)

## General Architecture

```mermaid
flowchart TD
    A["QDC File"]
    B["File Header"]
    C["Channel Data"]
    D["File Tail"]

    A --> B
    A --> C
    A --> D

    C --> E["Red Channel"]
    C --> F["Green Channel"]
    C --> G["Blue Channel"]
    C --> H["Additional Channels"]

    E --> E1["Channel Metadata"]
    E --> E2["Channel Payload"]
    E --> E3["Channel Tail"]

    F --> F1["Channel Metadata"]
    F --> F2["Channel Payload"]
    F --> F3["Channel Tail"]

    G --> G1["Channel Metadata"]
    G --> G2["Channel Payload"]
    G --> G3["Channel Tail"]

    H --> H1["Channel Metadata"]
    H --> H2["Channel Payload"]
    H --> H3["Channel Tail"]

    D --> D1["Channel Seek Information"]
    D --> D2["File Integrity"]
    D --> D3["End Signature"]
```

A `qdc` file is split into multiple sections and subsections described in further detail below.

## General Conventions

Multibyte numeric values are stored in big-endian byte order (most significant byte first).

All color (paeth) values are encoded using zig-zag encoding to allow negative paeth values to be easily encoded.
This will help later information make sense, like why the escape code is labeled as 10 bits.

**Hash Information:**

| Hash     | Covers                              |
|----------|-------------------------------------|
| Metadata | First byte through Initial Colors   |
| Channel  | Prefix count through end of payload |
| File     | First byte through the seek table   |


## File Header

The file header is located at the beginning of every QDC file. It contains information about the file itself,
including its format version, image dimensions, channel configuration, and initial channel values.

Inside a `qdca` file, this can be seen at the very top of the file labeled as HEADER and the following data.

|      Property       |      Length      | Description                                                                              |
|:-------------------:|:----------------:|:-----------------------------------------------------------------------------------------|
|   File Signature    |     4 bytes      | Identifies the file as a QDC file.                                                       |
| Compression Version |     2 bytes      | Identifies the compression format version (one byte each for major and minor versions).  |
|  Image Dimensions   |     4 bytes      | Defines the image canvas dimensions (2 bytes each for height and width).                 |
|    Custom Flags     |      1 byte      | Specifies channel configuration and original image type (grayscale, alpha, PNG, or JPG). |
|   Initial Colors    | 1 byte - 4 bytes | Stores the initial value of each channel, one byte per channel.                          |
|    Metadata Hash    |     4 bytes      | Contains an Adler-32 checksum of the metadata.                                           |

> Note: The initial colors goes in the order RGBYA, where Y is the gray channel. Only applicable channels are stored.

Fields are ordered exactly the same as in the table above, there is no separator between fields.

```
; Example header
; Yellow Square image (20 × 20)

0x3C4D4158 -> <MAX (File Signature)
0x0003     -> Compression Version 0.3
0x00140014 -> Canvas Size: 20 × 20
0x60       -> Custom Flags: 0b01100000
               Bit 8: 0 -> Not Grayscale
               Bit 7: 1 -> No Alpha Channel
               Bits 6–5: 10 -> PNG
0xFFF200   -> Initial Colors: R=255, G=242, B=0
0x0E4102AD -> Metadata Adler-32 Checksum
```

## Channel Data

Channels follow the RGBYA ordering, where Y represents the grayscale channel. 
This ordering is consistent with the initial color values stored in the file header.
Only applicable channels are stored.

### Channel Metadata

To compress the channel payload into a bitstream, I decided on using a unary mapping to describe the values inside.

Inside the channel payload, there are prefixes and values. A prefix describes the length of the value.

---

#### Unary Mapping Explanation

The unary mapping associates each unary code with a prefix length.

A simple example would be a 1 x 1 image with a solid black pixel (R: 0, G:0, B:0).

The unary mapping for the pixel above would have 2 values, [1, 10].
The values map to the unary values `0` and `10`

Thus, when the unary code `0` is encountered, that means read the next 1 bit for the value.
And when the unary code `10` is encountered, that means read the next 10 bits for the value (used for escapes, explained later).

The encoded data for each channel would therefore be `00` for each color channel.

`[0] -> read 1 bit (0) -> the value 0`

> NOTE: Paeth filtering happens before this point, values used here are for simplicity.

---

|       Property       |   Length    | Description                                                                            |
|:--------------------:|:-----------:|:---------------------------------------------------------------------------------------|
|     Channel Size     |   4 bytes   | Specifies the length, in bytes, of the channel payload, excluding the channel tail.    |
|    Trailing Bits     |   1 byte    | Specifies the number of unused trailing bits in the final byte of the channel payload. |
|  Unary Prefix Count  |   4 bits    | 	Specifies the number of entries in the unary prefix mapping (1–9).                    |
| Unary Prefix Mapping | 4 - 36 bits | Contains the unary prefix mapping entries. (4 bit per entry)                           |
|   Starting OP Code   |   2 bits    | Specifies the initial operation code (`RECT` or `RAW`).                                |

```
; Example channel-meta
; Yellow Square image (20 × 20) *red channel*

0x00000004 -> Channel size is 4 bytes
0x00       -> There are 0 trailing bits
0x25       -> Custom Flags: 0b00100101
               Bit 8-5: 0010 -> 2 unary mappings
               Bit 4-1: 0101 -> The value 5 which maps to "0"
0xA8       -> 0b10101000
               Bits 8-5: 1010 -> The value 10 which maps to "10"
               Bits 4-3: 10 -> Starting OP Code Rect
               *These next 2 bits are a part of the channel payload*
               Bit 2: The prefix "0" (read 5 bits)
               Bit 1: Part of the value in the read
```

### Channel Payload

This section of the data is where the actual pixels live.
Inside here are sections of rectangles and raw pixels.

Currently implemented is rectangles and isolated pixels.
Rectangles are similar to run-length encoding, but they add a vertical aspect.

To switch between operations, escape codes are used.

For example, if we are using rectangles and our previous unary table, [1,10].

The final unary value is used for overflow values (9+ bits) and the escape code.
If the first bit is a 0, the next 7 bits describe how many bits to read, similar to a prefix.
That way you can have bit counts greater than 9 for things like rectangle heights and widths.

`10 -> read next byte -> 0 (overflow) -> 1111111 (read the next 127 bits as one value)`

However, if the following bit is a 1, it is treated as an escape code.
Currently, this is only used to switch operations between raw and rectangle.

`10 -> read next byte -> 1 (escape) -> 0 or 1 (next OP Code)`

For which bits are operations, check out `Encoding/DataType.java` it contains the different conversions.

Currently,
```
Raw -> Rectangle = 0b1
Rectangle -> Corner = 0b1
Corner -> Raw = 0b1
Raw -> Corner = 0b0
Rectangle -> Raw = 0b0
Corner -> Rectangle = 0b0
```

Shapes are always described with their color first.
Shapes are always in raster order.
Rectangles make jumps inside the raster order when expanding downward
, in that case, just skip it and that's where your next value goes.

```
Raw -> [Unary Prefix] (Color Value)
Rectangle -> [Unary Prefix] (Color Value) [Unary Prefix] (Width Value) [Unary Prefix] (Height Value)
```

This repeats until all data is described and the end of the payload is met.

```
; Example channel-payload
; Yellow Square image (20 × 20) *red channel*

0xA8       -> 0b10101000
               Bits 8-3: see channel-meta
               Bit 2: The prefix "0" (read 5 bits)
               Bit 1: Part of the value in the read
0x05       -> 0b00000101
               Bit 8-5: Combines with the previous bit to make 0b00000
               This then describes the paeth-value of the rectangle as 0
               Bit 4: The prefix "0" (read 5 bits)
               Bit 3-1: Part of the width of the rectangle (101)
0x14       -> 0b00010100
               Bit 8-7: 00, the rest of the width value
               10100 is 20 in decimal meaning the width is 20
               Bit 6: Prefix "0" (read 5 bits)
               Bit 5-1: 10100; The value 20, representing the height

; This describes the 20x20 canvas found in the metadata
; and it is the final byte described in the channel-meta
```

### Channel Tail

The channel tail is just an adler32 hash of the channel payload, 
It's used to verify file integrity.

```
; Example channel-payload
; Yellow Square image (20 × 20) *red channel*

0x02, 0xAE, 0x00, 0xE7 -> Adler32 hash of the channel data
```

Since the yellow square is the same thing in each channel, all channels look like that.

## Tail

|       Property       |   Length    | Description                                                                                                                                |
|:--------------------:|:-----------:|:-------------------------------------------------------------------------------------------------------------------------------------------|
|      Seek Table      |  20 bytes   | Gives the byte location for each channel in the image (RGBYA order). If the channel does not exist in the image, its value is `0x00000000` |
| File Integrity Hash  |   4 bytes   | An Adler32 hash of the entire file. Used for a file integrity                                                                              |
|    End Signature     |   4 bytes   | The signature that means the entire file is downloaded, required similarly to the file signature.                                          |

The seek table is included to enable easy threading during decoding and easy access to channel locations.

```
; This is what the qdca file shows for the yellow square

; A SEEK of 0x000000 means the channel does not exist

0x000039 | Bit: 00 | Length: 32       [RED_SEEK]       0x000012
0x00003D | Bit: 00 | Length: 32      [GREEN_SEEK]      0x00001F
0x000041 | Bit: 00 | Length: 32      [BLUE_SEEK]       0x00002C
0x000045 | Bit: 00 | Length: 32      [GRAY_SEEK]       0x000000
0x000049 | Bit: 00 | Length: 32      [ALPHA_SEEK]      0x000000
```