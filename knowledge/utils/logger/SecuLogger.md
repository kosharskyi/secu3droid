## S3L sensor flags have fixed record padding positions

The 252-byte little-endian S3L record stores airflow at byte 32, one padding byte at 33, the main and additional flag words at 34 and 36, then two padding bytes at 38–39 before TPS at 40. Preserve these positions in the record format; readers ignore the padding values. The app writes `0xCC` as deterministic filler.

## Logger failures publish the global error message at the source

The active file and its format-specific writer are owned by SecuLogger and all operations run on its command FIFO. On failure, it clears active state, closes the writer, and publishes the existing localized global error through UiMessageQueue. Do not add a parallel pending-ID acknowledgment path in the ViewModel; MainActivity already owns resumed Toast delivery.

## Logger controls, packet writes, and deletion share one background FIFO

The singleton logger serializes starts, stops, marks, packet writes, and deletion on a worker that outlives screens and the foreground service. UI controls enqueue without waiting; packet collection awaits its write to prevent an unbounded backlog. Deletion awaits the worker's result so its active-file check and filesystem operation cannot race a queued start or write. A rejected active-file deletion leaves the session and pending mark untouched.

## Idling VE is logged as service flag bit 9 from additional flag bit 0

The ECU packet keeps Idling VE in `additionalFlags` bit 0, separate from `serviceFlags`. CSV `ServFlag` and the S3L service word use bit 9 for it, so the logger derives a copy of the service word with bit 9 set or cleared from `corrIdlve`; it must not modify the parsed packet.

## Log marks keep latest-click-wins replacement semantics

The app uses latest-click-wins mark behavior. Each mark has its own bit, but only the last clicked mark is retained for the next sensor record. Explicit stop and each valid new start clear a pending mark so it cannot cross logger-session boundaries. Starting an already-running session remains a no-op and preserves its pending mark.

## An automatic start can be stopped before a file exists

Sensors uses the Boolean state to offer Stop and marks. A successful automatic start sets it immediately after reading the settings snapshot. Keep that snapshot until the first SensorsPacket so later format edits cannot change the pending recording. Manual start still opens immediately. Duplicate starts must preserve the original source and any pending mark in both phases.

## The first automatic packet owns file creation and the first write

Open and write inside the same FIFO command. A stop before that command cancels the pending recording, and later packets alone cannot restart it. A retry that keeps recording enabled preserves either the pending snapshot or the open writer. Reserve a fresh name atomically so failed initialization can remove only the file created by that command. A later write failure must preserve earlier records.

## Recording analytics requires a successful start on disk

Emit `log_recording_started` once after manual open or after the first successful automatic record. Canceled waits, failed starts and duplicate commands emit nothing.
