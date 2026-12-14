## Bluetooth configuration must resolve to a bonded address

The persisted MAC address is authoritative. A legacy stored name cannot validate a selection, and an address that is malformed or no longer bonded must send the user through device selection again. Names may change or collide, so they are display metadata only.

## Bluetooth preference work belongs to the cancellable connection job

Saving a selected bonded device and validating the stored bonded address happen inside the same `connectionJob` that awaits manager preflight. Canceling the UI action must cancel that entire continuation so a late preference read cannot start a new connection after the user presses Cancel.

## Connection progress follows manager events and current preparation

The connecting indicator combines the active preference/preflight job, pending Bluetooth pairing, and the manager's current running-but-not-connected state. Manager state events refresh it; do not poll connection or firmware properties. A canceled preparation job may only clear its own reference, so an older completion cannot erase a replacement job's progress.

## USB ignition guidance follows the transport's liveness state

The Start route keeps the USB hint generic while permission/open/firmware setup is in progress. `UsbAwaitingEcu` and `UsbReconnectingAwaitingEcu` select the localized ignition prompt after a handshake or packet timeout; generic `UsbReconnecting` does not. Keep the prompt visible through automatic retries while the USB device remains attached; a valid firmware response or detach clears it. Do not infer ECU power from the platform USB attachment, permission result or a session counter.

## Resuming an open Bluetooth picker retains its rows

Returning from pause resumes discovery only while the Bluetooth picker remains visible and idle. Resume must retain the current device list and order; only an explicit user-started scan reseeds it from bonded devices. The route can also return from location settings after its callback already started discovery, so the resume path must be idempotent.

Bluetooth permission requirements are owned by `BluetoothPermissionPolicy`. Connection requests and discovery resume intentionally use different legacy permission sets, and the API 31 Xiaomi/POCO connection exception must not be applied to discovery.

## Start owns eligibility for new commands but not active session lifetime

Only an active Start route in a foreground, unlocked Activity initiates new USB or Bluetooth work. Leaving Start cancels its unfinished pairing, permission and Bluetooth-preparation callbacks, without stopping a connection already established by the manager; callbacks recheck route activity after suspending preference/address validation. Temporary backgrounding cancels active preparation and pending USB permission while preserving Bluetooth pairing, permission and location-settings continuations for foreground resume. Start scans the USB device list on entry/resume, so it does not need to retain attach broadcasts received on feature routes. The Activity still handles detach globally and reconciles missed detach/replacement without starting a device. `UsbConnection` owns unlimited open/firmware retries and performs the final current permission checks before opening; USB retries do not use the Bluetooth retry preference.

## USB prompt history belongs to the current physical attachment

Start keeps one pending request and one prompted attachment. Denial or cancellation retains prompt history, but a current platform grant bypasses suppression. A successful snapshot clears missing or replaced identities and reconciles transport detach before considering admission, including when a new attach arrives without the old detach broadcast. A failed snapshot preserves state. The callback must match the request token and physical device, then recheck attachment and the actual platform grant; the broadcast's granted flag alone cannot authorize a start.

## USB permission tokens must be unique across Start entries

Configuration recreation retains the ViewModel, but a fresh Start entry does not. Use a fresh UUID for each request and include it in the PendingIntent's data as well as its callback extra: extras alone do not distinguish PendingIntents. A late result from an old entry must never consume a new entry's request, even for the same physical adapter. The mutable PendingIntent is package-targeted and its receiver is not exported; mutability allows Android to supply the USB result extras.

## Start Cancel respects the confirmed USB session lock

`cancelConnection()` is a user action and must return before canceling preparation or calling the manager while the manager's USB readiness fact is true. The manager's shared disconnect command is unconditional, so this UI check is required even when the Start route has a stale connecting snapshot. Readiness follows firmware-confirmed attempt state and remains latched until invalidation, even if the physical endpoint has just closed.

## Connected navigation belongs to the Activity ViewModel

The shared status collector handles both Bluetooth and USB Home transitions. StartRoute must not react to a replayed Connected independently, because two navigation owners can consume the same recovery while a permission dialog pauses the Activity.

## A companion picker result can precede foreground resume

Retain the selected device until Start is active and unlocked again. Check bonding before saving the device or handing the selection to the connection manager. The system picker and the fallback discovery sheet have separate lifecycle owners.

## Storage-only USB devices must leave Connect available for Bluetooth

The selected attachment controls both the USB hint and the Connect button. Exclude storage-only devices from selection and direct attach requests, while retaining the full snapshot for detach reconciliation. A class-zero device can be a CP2102 with a vendor-specific interface or a flash drive with a mass-storage interface. Composite serial adapters can expose storage alongside their serial interface.
