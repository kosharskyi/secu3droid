## A read includes the boot section and preserves every byte

Read pages 0 through 511 on ATmega1284. A dump need not pass the finalized-image CRC checks. BIN preserves the bytes directly, while HEX and A90 encode the same bytes with Manager's segment convention.

## Close USB before writing the selected document

The document picker runs before the USB request. The session keeps a complete dump after a save failure so another destination can be selected without reopening the ECU. A partial read is never saved. A failed read can leave the ECU in its boot loader.

## An unverified document cannot safely be deleted

A failure can leave an empty or incomplete document. Its provenance cannot be established from the URI alone, so the app does not delete it automatically.
