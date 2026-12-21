## USB adapter presence never confirms an ECU

Only a valid firmware-info packet confirms each USB attempt. Opening plus initial firmware wait and subsequent valid-frame silence have five-second deadlines. The opening/handshake watchdog can invalidate and close an installed port while its open operation is still blocked; the read-loop silence check alone cannot provide that guarantee. Wait for the watchdog to finish before retrying with a replacement port. The ECU streams every supported non-silent context, and the app does not select silent mode. Noise, partial frames and bad checksums cannot refresh liveness. Measure silence from the last checksum-valid frame read from the port. The connection queue lets this deadline run independently of packet delivery.

## The attachment remains admitted while unlimited USB attempts run

`UsbConnection` retains the admitted `UsbDevice` across failures so a device reusing the Android device ID cannot evade detach reconciliation. Do not use `UsbDevice.equals` for attachment identity: the platform compares only device names. Compare device ID, name, vendor ID and product ID explicitly to distinguish replacement hardware at a reused path. Initial open failure reports `Connecting`; initial firmware timeout reports `UsbAwaitingEcu`. Failure after firmware confirmation emits RETRYING; generic recovery reports `UsbReconnecting`, while ECU silence or a retry handshake timeout reports `UsbReconnectingAwaitingEcu`. Preserve an ECU-awaiting status across attempts while ignition guidance applies; repeated generic I/O failures alone must not enable that guidance. Physical detach emits STOPPED, even while retrying after an ECU timeout.

## USB permission is checked at transport admission and again before opening

The active Start or dashboard mode entry owns prompting and stale-result rejection. The transport does not request permission or retry a denied request: it checks the current platform grant before admission and before each open. A missing grant or `SecurityException` from the actual open is terminal, closes the active attempt and releases its attachment identity; ordinary I/O failures retain the attachment and continue retrying.

USB admission validates attachment identity, serial support, permission, and idle state under `connectionLock`, then launches its worker and returns whether it was admitted. The manager queues automatic logger start under its own selection lock after this return and before selecting/draining the run. Do not put manager/logger callbacks in `UsbConnection`; the manager packet collector's selection-lock barrier preserves admission-before-first-packet ordering even if the worker emits immediately.

## USB failures do not use Bluetooth terminal error states

USB open and ECU failures remain in the USB retry states; the transport does not emit `ConnectionFailed`. Do not infer a USB error notification from selected-device metadata in the Activity.

## An unavailable USB snapshot is not an empty attachment list

Device-list query failure preserves attachment state. A successful snapshot handles a missed detach before Start considers a device for connection. `reconcileAttachments` performs only identity cleanup; only the active connection entry makes a start request. Probe driver support before prompting and choose a serial port before opening the Android USB connection, avoiding a resource that cannot be owned by any port.

## Endpoint installation belongs to the requesting job

Android can return from `openDevice` after a stop and restart, or after the watchdog expired while the same job continues retrying. Check both job identity and the attempt deadline under the connection lock before installing the endpoint. Otherwise a late driver open can block after its watchdog has already finished.
