## Copy-only confirmation binds the inspected bytes to the previous revision

A provider may change the file during the prompt. Keep the inspected image until confirmation and reject a stale decision. Neither a format conversion nor a save may normalize I/O or CRC on these bytes. Reopening an exported copy still requires confirmation.

## A clean dump can still need saving

A null URI identifies a read from the ECU. Its suggested BIN name is not evidence of a saved copy. Even after undoing every edit, replacing or closing this document requires a decision. Only a successful Save As establishes a file baseline.

## Discard confirmation belongs to one revision

Retain the state shown in the confirmation dialog and pass that instance when retrying replacement or close. Fetching the latest state at confirmation time could authorize discarding later edits. An invalid replacement or a canceled picker leaves the current revision intact.

## Only successful saves establish a new comparison baseline

An unchanged build may still need I/O and CRC normalization. Stage both fixes on a separate image and keep the old revision until the provider stream closes successfully. Cancellation can leave a partial or complete document on disk. Retry from the working image without assuming that document is usable.

## Writing the ECU never saves the document

Normalize I/O and application CRC on a separate copy of the confirmed revision. Calibration preservation then merges into that copy before the first write command. Keep the original stored CRC, URI, dirty state and comparison baseline even after a successful write.

## USB holds the file operation lock across the service handoff

Check revision identity again after obtaining the lock. An earlier discard decision cannot authorize overwriting later edits. Only a complete, validated read after successful loader completion replaces the image. Its local timestamp suggests a BIN name, but there is no file URI until Save As.

## A parameter edit is authorized by identity under the operation lock

A draft holds a copy of all editable parameter bytes. Check its original state with reference equality inside the same lock as saves and USB reservations, including after the user returns from settings. Even reloading identical bytes replaces that authority. An unchanged draft keeps the exact state instance, so an unrelated dirty baseline and a valid USB result survive a round trip.

## A displayed value can correspond to several different encoded words

Fan, auxiliary PWM and VSS need the original period to undo a frequency or pulse count edit after reopening parameters. Keep both PWM indices distinct. ADC reversion also needs the original factor, correction word and mode together.

## An EEPROM import changes the reference for parameter edits

Retain the imported values for undo until the next import, save or replacement. The file baseline still determines unsaved changes. Two sets of injector coefficients can differ even with identical geometry and flow rates. Using the file baseline during a later edit to one bank could restore old coefficients in the other bank.

## Save As can precede the calculation for a new cylinder count

The CKPS byte can change while the coefficients still correspond to the previous cylinder count. Carry that count across parameter visits and remember it alongside the saved reference. Otherwise undo can silently restore coefficients for a different engine after Save As. There is no marker in the image, so a newly opened image or imported parameter set establishes its own reference.

## Opening FLASH can produce an already modified document

Manager attaches the I/O controller on load. Keep the inspected file or USB bytes as the comparison baseline and publish the repaired working image in a single revision. A repair can change the calculated CRC while the stored CRC still belongs to the original. Copy-only confirmation bypasses repair. Saving establishes the prepared bytes as the baseline without another attachment.

## An I/O action belongs to the revision that supplied its choices

Pass the displayed State back to the session. The same numeric IDs may refer to different functions after replacement. A stale action or an active USB reservation returns Busy. An unchanged assignment preserves the exact revision, parameter drafts and pending transfer authorizations. After a change, use the new revision's remapping even when undo restored identical bytes.

## EEPROM import can change only the I/O connections

Manager reattaches the I/O controller after an accepted parameter import, including a confirmed CRC mismatch. Identical imported parameters can therefore still produce a new document revision. Only changed parameter bytes replace the undo reference and reset the cylinder calculation history. Opening a parameter draft or applying an ordinary parameter edit does not trigger attachment.
