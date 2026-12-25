## Discard confirmation belongs to one revision

Retain the state shown in the confirmation dialog and pass that instance when retrying replacement or close. Fetching the latest state at confirmation time could authorize discarding later edits. An invalid replacement or a canceled picker leaves the current revision intact.

## Only successful saves establish a new comparison baseline

An unchanged build may still need I/O and CRC normalization. Stage both fixes on a separate image and keep the old revision until the provider stream closes successfully. Cancellation can leave a partial or complete document on disk. Retry from the working image without assuming that document is usable.

## Writing the ECU never saves the document

Normalize I/O and application CRC on a separate copy of the confirmed revision. Calibration preservation then merges into that copy using the same path as direct programming. Keep the original stored CRC, URI, dirty state and comparison baseline even after a successful write.

## USB holds the file operation lock across the service handoff

Check revision identity again after obtaining the lock. An earlier discard decision cannot authorize overwriting later edits. Only a complete, validated read after successful loader completion replaces the image. Its local timestamp suggests a BIN name, but there is no file URI until Save As.
