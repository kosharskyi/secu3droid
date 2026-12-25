## Parse the full 52-byte signature before firmware options

The FWINFO wire payload is a fixed 52-byte signature followed by a four-byte options word and one packed version byte. Reading a shorter signature shifts the options/version boundary into signature text and can falsely enable or disable firmware-gated pages (including the SECU3T/Micro family gate). Preserve these offsets when parsing the payload.

## ODDFIRE_ALGO is independent of the legacy MCU flag

The firmware editor uses build option bit 2 for ODDFIRE_ALGO. Bit 3 is reserved for ATMEGA128 compatibility. The order of visible options skips legacy flags, so a chip index cannot be used as the bit number.
