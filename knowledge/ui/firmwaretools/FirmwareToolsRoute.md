## Opening firmware tools preserves the automatic connection preference

The Start action stops a pending transport without changing the user's Cancel choice. A confirmed connection prevents entry. Ignore queued automatic returns to Start while firmware tools is current. Returning to Start resumes its normal attachment and permission checks.

## USB presence does not establish ECU readiness

The USB status counts only supported serial adapters. A single adapter enables reading but does not confirm a response from the ECU. A failed device query must remain distinct from an empty list. Refresh on resume and attachment changes. Choosing a file requires no adapter or USB permission.

## The selected image survives activity recreation

The route-scoped ViewModel retains the preview across configuration changes. The firmware session retains the corresponding prepared bytes, independently of changes to the selected document. Starting a replacement clears the previous image even if the new file fails validation. A new process starts with no selected image.

## USB permission belongs to the adapter selected before the document picker

Recheck attachment identity and the platform grant when the picker returns and when permission is delivered. Multiple supported adapters prevent starting a read. The session keeps the complete dump across configuration changes for a retry after a save failure. Leaving the screen discards that in-memory copy. Resume only acts on a confirmed grant because the permission result may arrive later.

## Manual boot entry can outlive the connection

The manual option is retained on the screen after a detected manual startup. The one-time notification may have been sent before Android opened USB, so the option must also be available explicitly.

## A pending write belongs to the original selection and USB attachment

The write action captures the prepared file instance, boot mode and USB device before opening the confirmation dialog. While this dialog is pending, even a pre-existing USB grant on resume cannot start the write. Bind each answer to its own token across rotation. Both resume and the broadcast can deliver the same grant after confirmation. Consume the token before launching the operation, and reject a changed selection or ambiguous attachment. The route must guard Back immediately, even before the first recomposition following a tap.

## Calibration preservation is part of the confirmed operation

Freeze the checkbox from the confirmation dialog through USB permission and completion. It applies independently of manual boot entry. Reading calibrations is a stage of writing, so its progress and failures belong to the write operation and never involve choosing a save destination.

## Activity absence is not a USB disconnect

The route owns permission prompts and the short signature request. During a transfer the service also watches physical detach, so disposing this route must not cancel the transfer. Combine pending UI work with the current session's active state when enabling controls. A fresh ViewModel may have no pending UI request while the service is still writing.

## Progress must be independent of the scroll position of the controls

Switch the entire content to progress during the transfer, including after task restoration. The selection can outlive the screen during a read, so only a write stage may display the selected file and calibration mode. Keep the file information dialog outside the single-column and two-column branches so resizing does not remove it.

## The file picker can fail while a complete dump still needs saving

A file import error without a selection belongs to the file picker. It may coexist with an unrelated read result. Only SaveFailed identifies a retained complete dump that can be saved again. An unavailable document picker during retry temporarily takes priority over the save error and leaves the retry action available.

## The FLASH format choice outlives an unrelated EEPROM export

The system document result supplies only a URI. Capture the memory and format before launching the picker. For a retry, use the retained dump's memory even after route recreation or USB removal. Both EEPROM paths bypass the FLASH format dialog and must leave any previous HEX selection intact.

## Bind the write target before launching OpenDocument

The returned URI carries no memory identity. Consume it only in the pending picker session, even after rotation. Switching targets invalidates the previous selection and any in-flight file read. Restore a retained target from the selected snapshot when tools reopen during a transfer. Keep the FLASH calibration preference in the session for restoration but only apply it to a confirmed FLASH request.

## Editor entry keeps the USB selection alive

Calling canLeave would clear the selected file, the calibration choice and any unsaved dump. Check the current transfer again on tap because an admitted operation can precede the next Compose frame. The offline editor needs no adapter and has its own document picker and format selection.

## Permission and confirmation state belongs to the visible entry

The editor and tools use separate instances of the USB ViewModel. The direct file may still be EEPROM while the editor is programming FLASH. Bind the confirmation and progress to the editor image, memory and calibration mode. Clear a previous permission error before retrying, since it would otherwise mask a partial write warning.
