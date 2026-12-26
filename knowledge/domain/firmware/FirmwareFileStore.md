## Bound file reads before parsing

LTFT and firmware selection share the HEX input limit. Probe a zero-length stream read with a single-byte read. Oversized input is invalid, while I/O and permission failures are read errors. A provider can return a readable stream even when its display name query fails.

## A direct EEPROM transfer preserves all 4096 bytes

Manager's direct transfer accepts any file name and checks the raw length only. Do not run the FLASH decoder, check the platform marker, or recalculate either EEPROM CRC. The LTFT editor still checks both CRCs and the platform marker before editing. Both memory areas can be saved as BIN, so the format alone cannot identify the memory area.

## Reject invalid output before opening a destination

Opening a provider stream with `wt` can truncate a document immediately. Validate the dump length and the permitted format for its original memory area before requesting the stream.

## Format eligibility is shared with service admission

A document picker URI can have any suffix. Use the same memory and format rule at admission and at export, including during save retries, which bypass USB and service admission entirely.

## The editor reopens documents by their provider display names

The system picker may rename a document after the format was chosen. For editor saves, use a recognized final display name suffix to match the decoder, including A90 as HEX. An opaque name keeps the requested format. The independent EEPROM transfer always uses raw BIN bytes regardless of the name.
