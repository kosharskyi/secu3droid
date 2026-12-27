## The firmware version and structure version occupy different fields

For ATmega1284 the 52-byte tag at offset 128967 uses IBM866 and ends at the first NUL. The firmware version at 112519 stores major and minor in the high and low nibbles. Byte 129019 identifies the structure version.

## The editor can inspect a build before its CRC is finalized

Use the original decoded FLASH bytes for both inspection and subsequent edits. Manager checks either exact copyright banner anywhere in the image, including both spaces around the older banner. This check applies to every FLASH document. A failed application CRC can describe a valid build with a placeholder. Only write or save preparation replaces that word. An unnamed input here is a raw ECU dump, so it must have the exact FLASH length even if its first byte looks like an Intel HEX record.

## Editor save rebuilds io_info before the application CRC

Manager's IORemUpdateInfo sets unmapped slots to 127. A zero normal init pointer disables even the inverted slot. Scan nonzero init plugs in ascending order. The first match wins, including an inverted match (bit 7) before a later normal match. Value pointers and stubs play no role.

Factory SECU-3T images from both 2026 releases fill reserved io_info entries 21–48 with zero. Reading must leave those bytes intact. The first save can change all 28 entries and the CRC even without a user edit.

## A parameter draft belongs to the exact inspection it was read from

The draft contains the original bytes of unrelated fields too. Applying it to another inspection could silently restore stale values. Keep its source immutable and verify the active document revision before accepting a replacement.

## Read the version and configuration only after proving the layout

The data, code-data and I/O sizes and I/O major identify the offsets. Releases 4.9 and 5.0 both use structure byte zero, and the text tag can be changed. An unknown layout or release before 5.0 has no option snapshot. Null distinguishes copy-only images from a build with all options disabled. Keep the marker and signature checks, and check the platform option only for recognized layouts. Do not read the configuration bit at the v5 offset until the layout matches. The platform marker, application boundary and CRC location remain fixed for a complete ATmega1284 image.

## LTFT requires a finalized image and a recognized layout

LTFT reads fixed offsets. It requires the known layout, matching `1284` marker and configuration bit 1, and a matching application CRC.

## HEX and A90 use the same Manager segment convention

Manager reads Intel HEX record types 00 through 03, interprets 02 as a segment address shifted left by four bits, and fills omitted flash bytes with FF. Validate record checksums and EOF before applying the operation's image checks. For firmware selection, a named HEX or A90 file must pass the text decoder even if its length equals a BIN image. Manager writes 16-byte uppercase records with CRLF and switches to segment 1000 at byte 10000 (hex). The final address must reach the end of the image.

## Manager preserves the data tail and translates I/O function pointers separately

The selected image's little-endian size at 129020 controls the copy from the end of the ECU application. The tail includes the ECU tag and structure version. Recalculate the CRC after copying. The firmware version, build options and slot tables belong to the new code. Locate each image's code data relative to its own data boundary. When the two code-data size words match, translate the 108 plugs by their old logical slot, inversion or stub into the new function addresses. Keep the file's assignments for unmatched or absent plugs, or for all plugs when the size words differ. Only matching sizes trigger a rebuild of `io_info` at the destination code-data offset before CRC calculation. Manager leaves the prepared table unchanged, but firmware IOCFG_GETAS uses 127 and bit 7 to read physical ADD_I values for telemetry and UniOut. Derive the table from the final INIT plugs because either input image can have stale information.

## The calculated file CRC precedes any calibration transfer

The document retains the original CRC word and recalculates the comparison value after edits. A later preservation operation may change this value again after the ECU data is merged. Do not use the merged checksum to describe the selected file.

## FLASH table names use the full OEM field until the first NUL

The four 16-byte IBM866 fields are 2833 bytes apart. Retain spaces in the shared decoder. Manager recognizes an all-space entry as unnamed, while LTFT trims every displayed name. Reading the names requires a recognized FLASH layout even when an application CRC is still a placeholder.

## Check the EEPROM parameter CRC before setting the Bluetooth flag

The little-endian word at 567 covers EEPROM bytes 1–566 inclusive. Manager imports this entire range, including the 63 reserved bytes, then forces bit 1 of `bt_flags` because the ECU may have cleared it in EEPROM. Leave the two checksum bytes in `def_param` intact. The application CRC is finalized separately on save or write. Only the LTFT editor also requires a platform marker and valid table checksum.

## I/O edits are bound to one inspection and precede save preparation

The plug words are in code data before DATA_START. Keep editData restricted to the parameter region. A remapping operation returns the original inspection for unchanged bytes and a new inspection with only the calculated CRC updated for changed plug pairs. Build the next remapping view from that returned inspection. Reusing an older view would discard intervening edits.
