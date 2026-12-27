## A free slot and Manager's NONE have different encodings

NONE binds the plug with the same ID as the physical slot, including ID 0. A free slot has no matching INIT plug. On factory SECU-3i images BL and DE (11 and 12) drive SM_DIR and SM_STP (52 and 53). Choosing NONE there would not restore the factory assignments.

## The visible slot range is smaller than the stored table

Manager scans 21 slots and 93 plug indices for SECU-3T, and 41 slots and 108 plug indices for SECU-3i. Both images store 49 slots and 108 plugs. SECU-3i slot 41 (GPA5_I) is a real stepper fault input hidden by Manager. It must remain recognizable outside the displayed list.

## INIT determines the displayed connection before conflict repair

Manager's _UpdateView uses the last matching INIT plug, whereas IORemUpdateInfo uses the first. A stale DATA pointer or io_info byte cannot identify a different contact. Keep both raw words for unrecognized plugs and do not infer a physical contact from the plug ID. Zero is reserved, so the reader ignores zero-to-zero matches even on malformed images where _UpdateView could select a reserved plug.

## The test samples contain the code data of two specific builds

The .cddata fixtures are unmodified FLASH bytes [111632, 112522) from secu3app-m1284.7z in the official SECU-3 5.0 archives. The March 31, 2026 sample uses secu-3t_m1284_rev9.hex. The August 18, 2026 sample uses secu-3i_m1284_dwell_inj_tpic.hex. The latter has unsigned callback addresses above 0x7fff. Even builds with identical I/O versions can have different callback addresses.
