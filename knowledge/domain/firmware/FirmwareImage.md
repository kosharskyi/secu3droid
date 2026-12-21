## Finalized images must retain the platform marker and CRC

The trailing `1284` marker and bit 1 of the little-endian configuration must agree. Only finalized images with matching layout and CRC are accepted. A build artifact with a placeholder CRC is rejected.

## HEX and A90 use the same Manager segment convention

Manager reads Intel HEX record types 00 through 03, interprets 02 as a segment address shifted left by four bits, and fills omitted flash bytes with FF. Validate record checksums and EOF before applying the same binary image checks. Manager writes 16-byte uppercase records with CRLF and switches to segment 1000 at byte 10000 (hex). The final address must reach the end of the image.
