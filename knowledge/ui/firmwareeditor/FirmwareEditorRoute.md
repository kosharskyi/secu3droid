## A resumed route claims a document picker only once

The activity result registry restores the launcher key after rotation. Move a request to Waiting before launch so the resumed editor can accept the original result without opening a second picker. Consume a result only for a pending request in the retained ViewModel. After process death a restored result has no matching in-memory image or request.

## A deferred action follows only a successful save

Preserve the exact session revision shown in the confirmation dialog through the replacement picker. Authorize discarding that revision only when the session accepts the new file. Saving resolves the prompt through the format and destination dialogs, then resumes the original action on success. Cancellation or failure anywhere in this chain clears the pending action while keeping the document open.
