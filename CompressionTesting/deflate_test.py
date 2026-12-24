import sys, zlib

FILE_INPUT = "testing.qdc"

data = open(FILE_INPUT, "rb").read()
packed = zlib.compress(data, 9)

saved = 100 * (1 - len(packed) / len(data))
print(f"Original: {len(data):,} bytes")
print(f"Deflated: {len(packed):,} bytes")
print(f"Saved:    {saved:.1f}%")