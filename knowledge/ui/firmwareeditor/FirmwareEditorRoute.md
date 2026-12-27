## A copy-only prompt can come from a completed USB read

Keep the USB result until the user answers so recreation can present the prompt again. A canceled or rejected replacement leaves the previous document intact, even after the user authorized discarding its changes.

## Back from editing leaves the document open

Only tools handles close, replacement, USB reads and exit confirmation. The firmware tag identifies the build in both views. Capability flags describe compile-time choices and belong in file details because the editor cannot change them. A parameter edit or EEPROM import updates the same document before returning. The import launcher belongs to the editor so only the resumed destination can consume its picker request.

## A resumed route claims a document picker only once

The activity result registry restores the launcher key after rotation. Move a request to Waiting before launch so the resumed owner can accept the original result without opening a second picker. Consume a result only for a pending request in the retained ViewModel. After process death a restored result has no matching in-memory image or request.

## A deferred action follows only a successful save

Preserve the exact session revision shown in the confirmation dialog through the replacement picker. Authorize discarding that revision only when the session accepts the new file. Saving resolves the prompt through the format and destination dialogs, then resumes the original action on success. Cancellation or failure anywhere in this chain clears the pending action while keeping the document open.

## A read can replace a dirty document without opening a file picker

Only the Save As branch needs a destination. Carry the exact revision through the discard decision and the USB permission request. After a successful save, bind the read to the newly saved revision. Back may abandon a pending USB permission if the denial broadcast was lost, but must remain blocked once the service reserves the transfer.

## A USB result describes the revision that was transferred

Clear the retained transfer result after parameter changes or I/O actions replace that revision. Simply inspecting parameters and leaving the original bytes intact preserves the result. Keep the calibration choice independent of this reset.

## A CRC override accepts the bytes that produced the warning

Keep the selected dump and its target revision together during the dialog. A provider can replace the contents behind a URI before confirmation. Release the session lock while waiting for a decision and recheck the revision under that lock when confirming.

## The I/O picker belongs to the displayed revision

Keep only the open slot ID in saveable UI state. Rebuild the choices from the retained revision and close the picker on revision change. Pass the displayed revision into each operation. Resolving the latest document at click time could apply the same IDs to different functions. A restored destination without an editable document must return through the editor to tools.

## No remapping and an unassigned pin need distinct labels

The localized NONE choice has a real plug ID and a null label. It binds the pin's own function, which can differ from the factory assignment on BL and DE. A null plug ID means the pin is free. An assigned ID absent from the choices remains visible by number. Unrecognized INIT addresses have no reliable physical pin and are listed separately.
