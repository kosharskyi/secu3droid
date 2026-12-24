## A read includes the boot section and preserves every byte

Read pages 0 through 511 on ATmega1284. A dump need not pass the finalized-image CRC checks. BIN preserves the bytes directly, while HEX encodes the same bytes with Manager's segment convention. A90 remains an input format.

## Close USB before writing the selected document

The document picker runs before the USB request. The session keeps a complete dump after a save failure so another destination can be selected without reopening the ECU. A partial read is never saved. A failed read can leave the ECU in its boot loader.

## An unverified document cannot safely be deleted

A failure can leave an empty or incomplete document. Its provenance cannot be established from the URI alone, so the app does not delete it automatically.

## A manual read does not require a signature

The loader may return invalid signature bytes while still serving FLASH pages. Manual reads issue page requests directly and leave the loader running.

## Zero acknowledged pages can still mean erased FLASH

The loader starts erasing on `!P` before receiving the payload. Once programming starts, cancellation or disconnect can leave incomplete FLASH even with zero acknowledged pages. Progress counts only verified XOR replies, including all-FF pages. There is no separate readback. The final application page at `!P1F7` includes the prepared CRC. All 504 acknowledgements followed by a missing software exit confirmation must be reported separately from partial programming.

## Preserving calibrations still writes every application page

Read the application tail and 1024 extra bytes in the same loader session. For 16502 data bytes this means pages 435–503. The 138 leading bytes from page alignment are outside Manager's transfer window and must never extend the I/O lookup range. A failure before the first write command must prevent both erasure and software exit. Keep the selected snapshot intact so subsequent writes start from the file.
