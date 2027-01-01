## Stopping a pending attempt must preserve both confirmed sessions and automatic admission

The selection lock alone cannot prevent a transport from publishing `Connected`. Both transports check that state and stop under their own connection lock, with the selection lock acquired first. Drain the resulting outcomes in the manager. A transition to an offline tool must leave the user's existing automatic cancellation choice intact.

## Transport selection does not identify ECU sessions

`currentConnection` remains selected through automatic retries and is cleared on STOPPED. Outcomes remain in the transport's queue until the manager drains them under its connection-selection lock; the manager has no generation counters or event-owner checks. Select a newly started transport before releasing that lock and consume every queued outcome rather than substituting a latest-state snapshot.

USB start returns whether a run was admitted, not whether it is still running. An admitted run can queue `STOPPED` before the manager selects it; checking `isRunning` instead would discard that run's terminal outcome. Select the admitted run and then drain its events.

## Automatic starts are queued before sensor packets reach the logger

Use the last observed automatic recording preference under the selection lock to enqueue `startLogging(RecordingOrigin.AUTOMATIC)`. Queue it before launching Bluetooth, or after USB admission succeeds and before selecting and draining the run. USB can deliver immediately, so the logger's packet collector briefly takes the same lock before forwarding. It releases the lock before the suspending write and waits for the first settings result before forwarding its first packet. A first read failure lets delivery proceed without assuming automatic logging is enabled. Rejected or reconciliation-only USB commands do not start logging.

During a selected run, enabling automatic recording requests an automatic start. Disabling it requests only `stopAutomaticLogging()` because the active file may have been opened manually. A repeated snapshot or a read recovery with the same value does not restart a stopped or failed file. Read failures retain the last known automatic policy independently of the background connection policy.

## Loss side effects are common, but visible retry states remain transport specific

Consume the typed outcome rather than inferring loss from packet silence or reconstructing retry history. On RETRYING, stop logging when the automatic policy is off. When it is on, the file can continue and a manually stopped or failed file stays closed. STOPPED always stops logging. Continuing USB work emits `Disconnected` before retry progress. Bluetooth established retries publish `Reconnecting` without `Disconnected`, so feature routes remain in place. Initial USB handshake failures do not emit `Disconnected`.

## USB can replace a pending automatic Bluetooth attempt

An attached supported serial adapter blocks automatic Bluetooth admission even while Android is asking for USB permission. If it arrives later, check attachment, serial support and permission before stopping an automatic Bluetooth attempt. A connected Bluetooth socket and manual Bluetooth attempts retain their slot. User cancellation suppresses automatic admission until a fresh launch. Background cleanup and Activity recreation must not change that choice. Before rejecting a command, drain that connection's queued terminal outcomes so a pending `STOPPED` can release the slot. USB attachment reconciliation remains cleanup-only and may end a detached or physically replaced session before a subsequent Start command admits a replacement. The manager never requests USB permission. The active connection entry checks the current grant and the transport checks again before opening. Existing transport retries remain owned by their connection job. USB recovery is expressed by `UsbReconnecting` or `UsbReconnectingAwaitingEcu`; consumers must not reconstruct it from an initial handshake status or a transport-history flag.

Before a USB command, reconcile missing/replaced attachments and drain the old terminal outcome. Android can reuse a device ID, and both physical devices use the same `UsbConnection` instance. A failed attachment snapshot must remain non-destructive. Start cancels its pending permission request when Bluetooth starts, so a delayed grant cannot start USB later.

`isUsbReady` means the selected transport is USB and its status is `Connected`. It deliberately remains true after the physical endpoint closes until the transport changes status. UI exit and cancel rules use this fact to cover that interval.

## Logger packet writes backpressure the common collector

Await each `SecuLogger.logPacket` call to preserve ordered delivery. UI sampling must not change logger delivery. The transport's incoming queue keeps that backpressure away from hardware reads. The manager forwards parsed transport packets without caching their latest values for screens.

## The merged packet stream relies on exclusive transport operation

`receivedPacketFlow` merges both transport streams without consulting manager selection state. Only one transport request is admitted at a time. A one-shot request captures the current `Connection` when collection begins and can continue receiving from that transport through a retry until its own deadline or cancellation.

## Firmware state describes only the current transport request

The nullable canonical `firmwareInfo` is updated from the owning event before its connection-state notification. Clear it when `currentConnection` ends or the transport invalidates its protocol context. `fwInfo` reads that same canonical state. Keep loss events non-conflated so rapid recovery cannot hide data invalidation from parameter, diagnostics or sensor consumers.

## One observed background preference controls both transports

Unknown policy stays unknown until DataStore succeeds; a later storage failure returns it to unknown. A real background transition ends either transport only when background work is disabled; permission-dialog pause and configuration recreation do not count. Preference writes wait until the committed policy is observed. Disabling background work while visible stops only the service until the app actually leaves.

## The foreground service follows statuses and never controls the transport

Request the service only when background work is enabled and the published status is `Connected`, `Reconnecting`, `UsbReconnecting` or `UsbReconnectingAwaitingEcu`. An automatic Bluetooth start also covers its initial attempts when background work is enabled. User-initiated initial attempts and `UsbAwaitingEcu` do not request it. Every `Disconnected` stops it; a following USB retry status can start it again. A later confirmed connection starts it when enabled.

The injected `ServiceManager` only issues Android service commands. It has no connection policy, owner tokens or ECU identity. Service destruction performs local foreground cleanup without calling the connection manager. A service-start failure must leave transport/status intact and allow a later reconciliation to retry; it must not terminate the outcome collector. Unknown preference policy preserves the current request only while the status remains eligible, never after a disconnect.

The manager does not cache whether Android currently runs the service. Reissue start or stop commands whenever status and the known preference call for that action. `ServiceManager` suppresses duplicate starts both during promotion and while the service is running. For an eligible status with an unknown preference, issue no policy command. Any ineligible status always issues stop, including while preference state is unknown. Notification refresh uses the same eligible-status and enabled-preference check.

## Session endings and retry progress must remain distinct state emissions

For USB, emit `Disconnected` after loss cleanup and before retry progress. `UsbReconnecting` and `UsbReconnectingAwaitingEcu` describe recovery after confirmed connectivity, while `UsbAwaitingEcu` describes the initial handshake timeout. A later physical detach emits another `Disconnected` after retry progress, even when firmware never recovered. Bluetooth established retries skip `Disconnected` and end in `Disconnected` only when stopped or exhausted. Preserve stream ordering rather than exposing a parallel terminal-generation channel to UI consumers.

## Analytics describes only typed connection outcomes

`connection_attempt` is logged only after the manager admits a new Bluetooth or USB request. Result events use existing state outcomes and coarse fixed categories. Initial USB open failures and voluntary stops do not expose reliable failure facts and must not be inferred as failures. Repeated identical status emissions do not create duplicate result events.

## Connection-duration analytics follows confirmed intervals, not the transport's running lifetime

Forward an admitted request, each confirmed `Connected` transition, `ConnectionEvent.End.RETRYING`, and final `finishConnection()` to the analytics owner. It uses monotonic timestamps to sum enabled-consent Connected intervals; it must not count initial handshake waits, retries, or reconnect delays. Finalization is safe to call more than once because the owner clears the active run after emitting at most one duration event. Do not add a timer or transport contract fields for this measurement.

## Auto-connect governs initial admission, not established recovery

USB and Bluetooth use the effective dashboard-aware preference. Automatic admission stays closed until settings load. An opt-out stops an automatic run only before its first confirmed connection. Drain queued outcomes first because a transport can have connected and entered recovery before the settings observer gets the selection lock. A preference change must never set the explicit user cancellation flag.

## Manual exhaustion suppresses automatic admission until the next launch

Returning to Start after a timeout can immediately rediscover the attached adapter. Apply the same in-memory suppression as explicit cancellation before publishing the terminal disconnect. Drain pending outcomes before checking automatic admission so a queued timeout cannot be bypassed. Manual commands remain available.

## Resetting retries and background work must share the policy lock

A section reset can race a background toggle. Keep the single preferences edit and the wait for observed policy under the same mutex as a direct toggle. Service reconciliation must not disconnect a visible session.

## Bluetooth frame activity can change without a connection state change

The Bluetooth liveness flow belongs to the transport. Forward it directly so a fast watchdog retry followed by Connected remains distinguishable from physical replacement. Keep the ordered connection outcomes unchanged for logging, navigation and service policy.
