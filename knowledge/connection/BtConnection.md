## Bluetooth preparation is owned by the cancellable transport job

Read the selected bonded MAC address before retrying, and retain it throughout that job. The suspending start method waits for preparation, propagates storage failure, and cancels only the job it started when its caller is canceled. A canceled older caller must not stop another job. A verified USB adapter can take over an automatic Bluetooth attempt before connection; UI device selection and preference persistence remain in their existing owners.

## The expected address distinguishes automatic Bluetooth requests

Only manual requests use the configured attempt limit. Initial automatic attempts require effective auto-connect. After a socket has connected, recovery belongs to that established run and survives disabling auto-connect. Cancellation and a changed target address still end automatic retries. Recheck settings before each retry. A successful socket followed by a read failure resets the attempt counter. That established loss carries `RETRYING`, so the manager applies its retry policy without publishing `Disconnected`; `Reconnecting` remains eligible for the background service. Initial socket attempts publish `Connecting`; after a socket was established, read loss and retry progress publish `Reconnecting`. EOF must enter the read-failure path. Retry exhaustion emits `Disconnected` before the terminal ConnectionTimeout outcome. Bluetooth readiness remains socket-based; firmware bootstrap is queued before Connected and firmware information can arrive afterward.

## The frame deadline belongs to the socket reader

Use the same monotonic millisecond clock as TripComputer. Six seconds without a checksum-valid frame expires the socket even when a blocking read never returns or noise never stops. Refresh before parsing, including for unknown descriptors. Under the connection lock, verify the captured job and socket and invalidate the attempt once. Close outside the lock and join the timer before retrying. The read failure caused by that close must not publish a second loss.

Only a watchdog retry retains connectedSince across an immediate reopen. Clear liveness on EOF, other I/O loss, unsuccessful reopening or stop, even when automatic attempts continue. A new socket always gets a fresh receiver and deadline.
