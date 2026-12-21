## Bound file reads before parsing

LTFT and firmware selection share the HEX input limit. Probe a zero-length stream read with a single-byte read. Oversized input is invalid, while I/O and permission failures are read errors. A provider can return a readable stream even when its display name query fails.

## The firmware version and structure version occupy different fields

For ATmega1284 the 52-byte tag at offset 128967 uses IBM866 and ends at the first NUL. The firmware version at 112519 stores major and minor in the high and low nibbles. Byte 129019 identifies the structure version.

## Finalized images must retain the platform marker and CRC

The trailing `1284` marker and bit 1 of the little-endian configuration must agree. Only finalized images with matching layout and CRC are accepted. A build artifact with a placeholder CRC is rejected.

## HEX and A90 use the same Manager segment convention

Manager reads Intel HEX record types 00 through 03, interprets 02 as a segment address shifted left by four bits, and fills omitted flash bytes with FF. Validate record checksums and EOF before applying the same binary image checks. Manager writes 16-byte uppercase records with CRLF and switches to segment 1000 at byte 10000 (hex). The final address must reach the end of the image.
