## A free slot and Manager's NONE have different encodings

NONE binds the plug with the same ID as the physical slot, including ID 0. A free slot has no matching INIT plug. On factory SECU-3i images BL and DE (11 and 12) drive SM_DIR and SM_STP (52 and 53). Choosing NONE there would not restore the factory assignments.

## The visible slot range is smaller than the stored table

Manager scans 21 slots and 93 plug indices for SECU-3T, and 41 slots and 108 plug indices for SECU-3i. Both images store 49 slots and 108 plugs. SECU-3i slot 41 (GPA5_I) is a real stepper fault input hidden by Manager. It must remain recognizable outside the displayed list.

## INIT determines the displayed connection before conflict repair

Manager's _UpdateView uses the last matching INIT plug, whereas IORemUpdateInfo uses the first. A stale DATA pointer or io_info byte cannot identify a different contact. Keep both raw words for unrecognized plugs and do not infer a physical contact from the plug ID. Zero is reserved, so the reader ignores zero-to-zero matches even on malformed images where _UpdateView could select a reserved plug.

## The test samples contain the code data of two specific builds

The .cddata fixtures are unmodified FLASH bytes [111632, 112522) from secu3app-m1284.7z in the official SECU-3 5.0 archives. The March 31, 2026 sample uses secu-3t_m1284_rev9.hex. The August 18, 2026 sample uses secu-3i_m1284_dwell_inj_tpic.hex. The latter has unsigned callback addresses above 0x7fff. Even builds with identical I/O versions can have different callback addresses.

## Manager keeps choices in insertion order even when a pin is disabled

The combo boxes have no CBS_SORT. The two io45.golden files capture the ordered AddItem calls from SECU-3 Manager 550cbe19 with CKPS remapping enabled. HALL_SYNC or CKPS_NPLUS1 adds CKPS to PS and REF_S only. TPIC8101 controls ADD_I4, while the SPI ADC condition for ADD_I5 through ADD_I8 is SECU-3i with ATmega1284. Disabling a row must preserve its choices and assignment. Only the subset in _EnableInversionItems requires a nonzero INIT match for inversion. Unlike _UpdateView, this check includes stub matches, which matters if a slot contains the stub address. MAP_S and MAP_I never allow inversion.

## A display label cannot identify a plug across rows

SECU-3T DE shows IGN_ADD_IO1 and IGN_ADD_IO2 for the usual ADD_O1 and ADD_O2 IDs. On SECU-3i, Manager uses the SECU-3T constant IOP_VTACHOM (86) specifically on INJ_O5. Other SECU-3i VTACHOM choices use 85. ID 86 is GRTEMP in SECU-3i and _IsIOPInput classifies it as an input. Filtering choices by direction would therefore silently change the list. Manager checks direction separately when attaching a document.

## Connection repair runs on attachment and has different rules from selection

Manager first removes repeated nonzero INIT addresses except stubs, keeping the lowest plug ID even if direction checks later disconnect it. Normal and inverted addresses are distinct. INIT and DATA are checked independently against visible slots. Default restoration then uses normal polarity because the view has not loaded inversion flags yet. Repeating this check after each user edit would immediately undo INJ_O5 → VTACHOM.

## Inversion stays with the physical pin when moving a function

Selection disconnects both polarities of the target, then assigns the selected plug with the target's previous polarity. Manager collects all free slots before restoring their own plugs with each slot's previous polarity. The subset with connection-dependent inversion can leave its own plug on another slot. Other free slots normally reclaim their default.

## Automatic repairs must leave unknown INIT pairs intact

Unlike Manager, do not deduplicate unknown INIT addresses, reject their DATA direction or reclaim them as defaults for free slots. A free ADD_I1 can still have an unrecognized pair in its own plug. Preserve both words on attachment, EEPROM import and unrelated edits. Explicitly choosing that plug (including NONE on ADD_I1) can replace it.
