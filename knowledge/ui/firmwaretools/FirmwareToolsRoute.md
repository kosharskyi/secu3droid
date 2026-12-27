## Opening firmware tools preserves the automatic connection preference

The Start action stops a pending transport without changing the user's Cancel choice. A confirmed connection prevents entry. Ignore queued automatic returns to Start while firmware tools is current. Returning to Start resumes its normal attachment and permission checks.

## USB presence does not establish ECU readiness

The USB status counts only supported serial adapters. A single adapter enables reading but does not confirm a response from the ECU. A failed device query must remain distinct from an empty list. Refresh on resume and attachment changes. Choosing a file requires no adapter or USB permission. Only show the bootloader signature and query action for one detected adapter. Keep manual entry available before attachment so the user can select it before powering up the ECU.

## A FLASH backup does not replace the document

Only ask about discarding changes after choosing the editor as the read destination. A failed backup retains its own memory target even after the user closes or edits the FLASH document. Retry uses the retained dump without USB and must never apply the EEPROM filename or format to FLASH.

## FLASH and EEPROM can both have a name

Bind confirmation and progress to the memory of the request even when both cards have content. FLASH uses a document revision, EEPROM uses a separate raw snapshot. Changing or clearing either must preserve the other, including a pending EEPROM save retry.

## USB permission belongs to the adapter selected before the document picker

Recheck attachment identity and the platform grant when the picker returns and when permission is delivered. Multiple supported adapters prevent starting a read. The session keeps the complete dump across configuration changes for a retry after a save failure. Leaving the screen discards that in-memory copy. Resume only acts on a confirmed grant because the permission result may arrive later.

## Manual boot entry can outlive the connection

The manual option is retained on the screen after a detected manual startup. The one-time notification may have been sent before Android opened USB, so the option must also be available explicitly.

## A pending write belongs to the original selection and USB attachment

The write action captures the document revision or EEPROM snapshot, boot mode and USB device before opening the confirmation dialog. While this dialog is pending, even a pre-existing USB grant on resume cannot start the write. Bind each answer to its own token across rotation. Both resume and the broadcast can deliver the same grant after confirmation. Consume the token before launching the operation, and reject a changed selection or ambiguous attachment. The route must guard Back immediately, even before the first recomposition following a tap.

## Calibration preservation is part of the confirmed operation

Freeze the checkbox from the confirmation dialog through USB permission and completion. It applies independently of manual boot entry. Reading calibrations is a stage of writing, so its progress and failures belong to the write operation and never involve choosing a save destination.

## A saved FLASH image can still differ from the ECU

`modified` compares the working image with the last opened or saved revision. Saving clears the warning about unsaved edits. Keep the general hint visible and the confirmation explicit even after saving. The ECU supplies its reserve parameters, maps and compatible I/O assignments during preservation. An incompatible code-data size leaves the file’s assignments in place. The warning describes the bytes written to FLASH, never a mutation of the open document.

## Activity absence is not a USB disconnect

The route owns permission prompts and the short signature request. During a transfer the service also watches physical detach, so disposing this route must not cancel the transfer. Combine pending UI work with the current session's active state when enabling controls. A fresh ViewModel may have no pending UI request while the service is still writing.

## Progress must be independent of the scroll position of the controls

Switch the entire content to progress during the transfer, including after task restoration. The selection can outlive the screen during a read, so only a write stage may display the selected file and calibration mode. Keep the file information dialog outside the single-column and two-column branches so resizing does not remove it.

## The file picker can fail while a complete dump still needs saving

A file import error without a selection belongs to the file picker. It may coexist with an unrelated read result. Only SaveFailed identifies a retained complete dump that can be saved again. An unavailable document picker during retry temporarily takes priority over the save error and leaves the retry action available.
