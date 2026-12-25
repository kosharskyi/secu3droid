## Ordinary edits end before the reserved bytes and EEPROM CRC

The packed ATmega1284 v5 `params_t` occupies the first 568 bytes of the FLASH data area. Only bytes 0–502 are fields. The following 63 reserved bytes and the two-byte checksum belong to the original image even if the checksum is zero. Manager's EEPROM import copies the reserved bytes as well, so it has a different boundary. The application CRC is finalized separately on save or USB write.

## Universal output thresholds are raw words

The six `uni_output_t` records have an 11-byte stride without alignment. Each threshold is an unsigned little-endian word in storage. Its corresponding condition determines whether to interpret that word as signed. Preserve unknown conditions and their raw thresholds.
