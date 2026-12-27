## Keep each action bound to the file represented by its stable list key

Log rows are keyed by `absolutePath`, while share, save, and delete callbacks receive the original `File` instance for that row. Presentation changes must preserve that binding; filenames and formatted sizes are display-only and must not be used to identify a log.

## Deletion results come from the logger session owner

Delete confirmation remains pending-state-backed, but the ViewModel must pass the selected path to `SecuLogger` for the active-file check and deletion. The suspending delete call returns only after the logger's shared FIFO has checked and deleted the file, so the screen can report active-file rejection and filesystem failure separately and refresh the list after either result.

## Share MIME type follows the selected file's export mapping

The share intent uses the same extension-based MIME helper as all export destinations. Keep passing the original selected `File` through the callback so the MIME type and content URI both refer to that row's file.

## Permission results consume a restored export only once

The pending export path survives recreation in `SavedStateHandle`. Clear it before starting export or reporting denial, so a repeated permission callback cannot export the file or report the denial twice.

## Logging settings stay above the retained log list

The toolbar action is available without a connection or files. Pop the settings destination to return to the existing Logs entry and retain its list state.

## Opening a log keeps its file actions independent

A click on a log card opens its file as a child destination of the retained list. Share, save, and delete consume their own clicks and continue to address the same row file.

## A share request belongs to the current Logs entry

Prepare the attachment in the route coroutine and recheck that its navigation entry is resumed before opening the chooser. A buffered launch event could open a stale chooser when returning from another screen. Only failures need a snackbar. Android can open its chooser without an eligible recipient, and cancellation gives no evidence of a successful send.

## Refreshing a visible list must preserve its composition

Deletion and unavailable attachments trigger another directory read. Keep the loaded list composed during that read to retain scroll position. Only the initial read and retry after failure need the loading screen. Cancel the previous refresh before starting the next so an old directory snapshot cannot restore a removed row.

## Preference failures and file failures both can be IOExceptions

Only the destination read can produce the preferences error. A failure creating a document can indicate an unavailable folder. After document creation, source and stream errors remain export failures, including when cleanup also fails.
