## Discard confirmation belongs to one revision

Retain the state shown in the confirmation dialog and pass that instance when retrying replacement or close. Fetching the latest state at confirmation time could authorize discarding later edits. An invalid replacement or a canceled picker leaves the current revision intact.

## Only successful saves establish a new comparison baseline

An unchanged build may still need I/O and CRC normalization. Stage both fixes on a separate image and keep the old revision until the provider stream closes successfully. Cancellation can leave a partial or complete document on disk. Retry from the working image without assuming that document is usable.
