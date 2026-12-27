## Bluetooth configuration must resolve to a bonded address

The persisted MAC address is authoritative. A legacy stored name cannot validate a selection, and an address that is malformed or no longer bonded must send the user through device selection again. Names may change or collide, so they are display metadata only.

## Bluetooth preference work belongs to the cancellable connection job

Saving a selected bonded device and validating the stored bonded address happen inside the same `connectionJob` that awaits manager preflight. Canceling the UI action must cancel that entire continuation so a late preference read cannot start a new connection after the user presses Cancel.

## Connection progress follows manager events and current preparation

The connecting indicator combines the active preference/preflight job, pending Bluetooth pairing, and the manager's current running-but-not-connected state. Manager state events refresh it; do not poll connection or firmware properties. A canceled preparation job may only clear its own reference, so an older completion cannot erase a replacement job's progress.

## USB ignition guidance follows the transport's liveness state

`UsbAwaitingEcu` and `UsbReconnectingAwaitingEcu` select the localized ignition prompt after a handshake or packet timeout; generic `UsbReconnecting` does not. Keep the prompt visible through automatic retries while the USB device remains attached; a valid firmware response or detach clears it. Do not infer ECU power from the platform USB attachment, permission result or a session counter.

## Returning from Bluetooth settings must never select a device

A null device list means the sheet is closed. An empty list keeps manual pairing instructions accessible. Refresh only an open sheet after resume or a bond change, since broadcasts may be missed while Android settings are in front. Read the current bonds again on tap because a displayed device may have been unpaired. Only the system chooser may initiate bonding.

## Connection entry lifetime and transport lifetime are independent

Start and the dashboard in dashboard mode each use their own entry-scoped ViewModel for USB. The picker and pairing continuations are registered only on Start. Cancel suppresses automatic USB admission on every subsequent snapshot, including reattachment, while explicit Connect can still use the selected device. A permission result from the canceled request cannot resume it.

## USB prompt history belongs to the current physical attachment

Start keeps one pending request and one prompted attachment. Denial or cancellation suppresses further automatic prompts for that attachment. Explicit Connect can request again with a fresh token once the pending request ends. A current platform grant bypasses prompt suppression. A successful snapshot clears missing or replaced identities and reconciles transport detach before considering admission, including when a new attach arrives without the old detach broadcast. A failed snapshot preserves state. The callback must match the request token and physical device, then recheck attachment and the actual platform grant; the broadcast's granted flag alone cannot authorize a start.

## USB permission tokens must be unique across Start entries

Configuration recreation retains the ViewModel, but a fresh Start entry does not. Use a fresh UUID for each request and include it in the PendingIntent's data as well as its callback extra: extras alone do not distinguish PendingIntents. A late result from an old entry must never consume a new entry's request, even for the same physical adapter. The mutable PendingIntent is package-targeted and its receiver is not exported; mutability allows Android to supply the USB result extras.

## Start Cancel respects the confirmed USB session lock

`cancelConnection()` is a user action and must return before canceling preparation or calling the manager while the manager's USB readiness fact is true. The manager's shared disconnect command is unconditional, so this UI check is required even when the Start route has a stale connecting snapshot. Readiness follows firmware-confirmed attempt state and remains latched until invalidation, even if the physical endpoint has just closed.

## Connected navigation belongs to the Activity ViewModel

The shared status collector handles both Bluetooth and USB Home transitions. StartRoute must not react to a replayed Connected independently, because two navigation owners can consume the same recovery while a permission dialog pauses the Activity.

## A companion picker result can precede foreground resume

Retain the selected device until Start is active and unlocked again. Check bonding before saving the device or handing the selection to the connection manager. The system picker and the paired-device sheet have separate lifecycle owners.

## The transport choice belongs to the supported USB attachment

Only a supported serial adapter exposes the selector. The same attachment can remain present while Connect uses Bluetooth. Preserve that choice across resume and repeated scans, including Bluetooth permission and picker continuations. In BT mode invalidate the pending USB token and skip automatic USB admission, but keep reconciling detach. A new attachment defaults to USB. Dashboard has a separate entry and never inherits this choice.

Exclude storage-only devices from selection and direct attach requests, while retaining the full snapshot for detach reconciliation. A class-zero device can be a CP2102 with a vendor-specific interface or a flash drive with a mass-storage interface. Composite serial adapters can expose storage alongside their serial interface.

## A Bluetooth permission result belongs to one launcher and one Start entry

A canceled request can return while a later request is waiting at the same step. Clearing the step also advances the ID used to key both Compose launchers. Keep that ID through configuration changes and temporary backgrounding. Leaving Start, canceling, or selecting USB invalidates the request. Consume a matching result before continuing so a duplicate callback cannot repeat the action.

## USB detection and permission requests have different lifetimes

Always reconcile and display adapters even with auto-connect off. Revisit the current attachment when the first enabled settings snapshot arrives after resume. Keep the automatic or manual origin with the permission token until admission, since a late grant must respect an opt-out without blocking explicit Connect.

## A deferred USB permission prompt does not count as a denial

While showing telemetry over Keyguard, already granted adapters remain eligible. Do not allocate a request token or mark a new adapter as prompted until unlock. Resynchronize on unlock even if the entry stays resumed.
