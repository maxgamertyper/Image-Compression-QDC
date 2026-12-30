# Decoding QDC Files

How to turn a `.qdc` file back into an image. For the byte layout, see [FORMAT.md](FORMAT.md).

This describes version 0.3. Bits are read most significant bit first.

## 1. Read the header

Check the file signature (`0x3C4D4158`) and the end signature (`0x4D415821`, the last 4 bytes).
Then read the version, the width and height (2 bytes each, width first), the flags byte,
one initial color byte per channel and the metadata hash.

Channels are stored as Red, Green, Blue (or Gray alone), followed by Alpha if the image has one.

## 2. Read each channel's metadata

1. Channel Size (4 bytes) and Trailing Bits (1 byte).
2. Unary Prefix Count (4 bits), then that many 4-bit table entries.
3. Starting OP code (2 bits): `00` Raw, `10` Rectangle, `11` Corner (not yet implemented).

The channel ends `Channel Size × 8 − Trailing Bits` bits after the Trailing Bits byte.

## 3. Read the operations

Repeat until the end of the channel. First read a unary prefix: count the `1` bits up to
the next `0`. Call that count `n`.

- If `n` is not the last table index, the next value is `table[n]` bits long.
- If `n` is the last table index, read one more bit:
    - `0`: overflow. The next 7 bits give the value's length, then read the value.
    - `1`: escape. Read one more bit to get the new operation.

| Current operation | Switch bit `1` | Switch bit `0` |
|-------------------|----------------|----------------|
| Raw               | Rectangle      | Corner         |
| Rectangle         | Corner         | Raw            |
| Corner            | Raw            | Rectangle      |

Each value has its own prefix:

- **Raw:** value
- **Rectangle:** value, width, height

Pixel values are zig-zag encoded: `(v >>> 1) ^ -(v & 1)`. Width and height are plain unsigned integers.

## 4. Place the pixels

Keep a cursor on the first unfilled pixel in row-major order, starting at the top left.
A raw value fills that pixel. A rectangle uses it as its top-left corner and fills
`width × height` pixels. Then move the cursor to the next unfilled pixel.

After the last operation, every pixel must be filled. Skip to the next byte boundary
and read the 4-byte channel hash.

## 5. Reverse the Paeth filter

The values so far are differences. Set the first pixel to the channel's initial color.
Then, for every other pixel in row-major order, add the Paeth prediction to its difference.

Take `a` (left), `b` (above) and `c` (above left), using `0` for any neighbor outside
the image. Let `p = a + b − c`. The prediction is whichever of `a`, `b` or `c` is closest
to `p`, with ties going to `a`, then `b`.

## 6. Combine the channels

Merge the channels into pixels. Alpha is 255 if the image has no alpha channel,
and a Gray value is copied to red, green and blue.

> Note: the current decoder reads the hashes but does not verify them yet.