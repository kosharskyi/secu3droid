## FLASH reads install a document only after loader completion

Read pages 0 through 511 on ATmega1284, including the boot section. Preserve the raw bytes until save or write preparation. A FLASH read targets either the editor or a destination URI. Only the editor path inspects the image. A direct backup must preserve even unrecognized bytes and must never replace the current revision. FLASH writes still require an editable document.

## Close USB before writing a backup destination

The document picker runs before the USB request. The session keeps a complete dump after a save failure so another destination can be selected without reopening the ECU. A partial read is never saved. A failed read can leave the ECU in its boot loader.

## An unverified document cannot safely be deleted

A failure can leave an empty or incomplete document. Its provenance cannot be established from the URI alone, so the app does not delete it automatically.

## A manual read does not require a signature

The loader may return invalid signature bytes while still serving FLASH pages. Manual reads issue page requests directly and leave the loader running.

## Zero acknowledged pages can still mean erased FLASH

The loader starts erasing on `!P` before receiving the payload. Once programming starts, cancellation or disconnect can leave incomplete FLASH even with zero acknowledged pages. Progress counts only verified XOR replies, including all-FF pages. There is no separate readback. The final application page at `!P1F7` includes the prepared CRC. All 504 acknowledgements followed by a missing software exit confirmation must be reported separately from partial programming.

## Preserving calibrations still writes every application page

Read the application tail and 1024 extra bytes in the same loader session. For 16502 data bytes this means pages 435–503. The 138 leading bytes from page alignment are outside Manager's transfer window and must never extend the I/O lookup range. A failure before the first write command must prevent both erasure and software exit. Keep the selected snapshot intact so subsequent writes start from the file.

## A transfer is active before Android delivers the service command

Reserve the session on the main thread as soon as permission and confirmation are complete. Back, duplicate taps and a new Activity must see the reservation even if the service has not opened USB yet. The service claims the in-memory request once by its token and checks the current adapter and grant again. No Intent can reconstruct a confirmed write after process death.

## Only explicit departure discards a transfer result

Removing a task can destroy the route ViewModel while the firmware service still owns the port. Preserve the file snapshot, detected mode, calibration choice and any unsaved read in the process until the user leaves the tools screen. A canceled save must retain the complete image for retry and release the busy state.

## Bind the memory area to the request, selected bytes and retained dump

A selected BIN can be replaced before permission arrives. Check the original file instance and target at admission. EEPROM files have no FLASH metadata and cannot enter FLASH commands. A failed save keeps the memory area alongside the complete dump so retry cannot change its interpretation.

## Receiving the last EEPROM byte is still a read

The classic loader reports all 4096 bytes before sending its only XOR. A retry or fallback may reset progress to zero. Only a successful return from the entire USB operation, including software exit when required, permits opening the document or retaining a dump for retry.

## The first EEPROM progress event separates probing from a possible write

The loader can spend several attempts reading before choosing a protocol. A null write progress value covers this probe. The first zero count precedes the first write command and a later zero may restart a classic attempt after modifying blocks. An interruption with zero verified blocks or zero sent bytes still needs a partial-write warning. Classic completion requires the final XOR even at 4096 bytes. A failed software exit after confirmation is a separate result.

## A retained FLASH document does not reserve the USB port

An editor request has no file, output URI or format. Its direction comes from the reserved document operation. A pending direct dump still needs its original retry target and prevents USB admission from either screen. An active reservation ends on service failure or completion, while the document survives until explicit document close or tools exit so the same working bytes and baseline are available after task removal.
