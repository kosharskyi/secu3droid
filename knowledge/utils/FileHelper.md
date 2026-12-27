## Malformed log names stay visible after dated logs

The log list is shared by screen refresh and deletion flows, so date parsing must be best-effort. Standard timestamp-named files sort newest first; files without that timestamp remain visible after them, ordered by modification time and then name, while directories are excluded. Numeric collision suffixes such as `_1` are parsed as part of the same dated timestamp group so rapid relaunches remain beside dated logs.

## Share and export MIME types share one extension mapping

CSV is `text/csv`; S3L and unknown extensions use `application/octet-stream`. Share intents and each export destination must use the same mapping so uppercase extensions and unsupported file types do not acquire a misleading text MIME type.

## A failed custom-tree write attempts cleanup of only its newly created document

The document URI returned by `createDocument` is the only URI eligible for cleanup. If opening, copying, or closing the output fails, attempt to delete that URI and preserve the write failure as the primary exception, attaching cleanup failure as suppressed detail.

## A tree selection needs a durable write grant and support for creating documents

The picker can return no new flags for an already authorized URI. Combine existing persisted rights with the returned read/write flags and take only missing rights. Confirm persisted write access and query the directory for FLAG_DIR_SUPPORTS_CREATE without creating a probe file. Temporary access may outlive a reset until Android closes the activity.

## Keep the selected URI and its grant valid through the entire export

Production callers enter through FileHelper.exportLog. The same mutex covers reading the destination through closing or cleaning up the output and changing the folder through releasing the old grant. A failed change rolls back only the new rights acquired by that call. Finish an in-flight DataStore commit and grant handoff together even when the screen leaves. Re-selecting the same URI can repair its grant without a DataStore emission.

## Export analytics wraps the shared save boundary after I/O and cleanup

`saveLog` records one fixed success/failure result after the selected Downloads or custom-tree implementation returns or throws. Picker cancellation/permission denial occurs before this method and is not an export failure. A `CancellationException` is rethrown without logging; other original save exceptions and custom-tree cleanup suppression remain unchanged. Never include a file name, path, URI, or exception in the event.

## A content URI alone does not prove the log can be read

FileProvider can build a URI for a path that disappeared after the list was loaded. Check the regular file and open it for reading on the IO dispatcher before creating the URI. An IOException signals an unavailable source and prompts a list refresh. A null URI signals that the provider rejected the file. The recipient opens the original file later, so this check cannot guarantee that it will still exist then.

## Only a successful directory read can report no logs

File.listFiles returns null when the directory cannot be listed, including when a regular file occupies the logs path. Propagate that case and denied access as IOException so the list can offer Retry. A failed read says nothing about the presence of recordings.
