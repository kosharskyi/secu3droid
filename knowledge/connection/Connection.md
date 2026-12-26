## Stop cancels transport work but keeps cleanup and the outbound FIFO alive

`Connection` owns the connection job for both transports. Its reusable I/O scope is canceled on stop; preference observation, captured-endpoint cleanup and queued writes use a separate scope that survives stop/start. A stopped endpoint is detached immediately, before asynchronous close, so an old cleanup can never close its replacement.

## Physical endpoint availability and ECU readiness are different facts

`isConnected` checks only the physical endpoint. `isReady` additionally requires the `Connected` status. USB sets that status after valid firmware information while its port is open. Bluetooth sets it after socket establishment. The manager's disconnect command always stops the selected transport. User-facing controls enforce any session lock before calling the manager; background cleanup uses the same stop path.

## The packet queue spans retries within a connection run

The Bluetooth and USB readers enqueue checksum-valid frames in `Connection` without waiting for packet parsing or subscribers. One unbounded FIFO and one parser coroutine belong to the entire connection run, including retries. Frames already in the FIFO can be delivered after a retry. Stop cancels the queue and job.

Sensor frames are skipped until settings load; firmware parsing must still proceed. A later preference read failure retains the last calibration. The protocol firmware context is cleared on loss or stop. Only the manager exposes observable firmware state, scoped to the current transport request.

## Requests subscribe before sending

The request overload uses the transport's packet flow without replay. It subscribes before invoking the send callback. Firmware bootstrap happens inside each transport before it reports Connected; it does not depend on a manager or screen packet subscriber.

## Pending statuses stay inside the transport until serialized consumption

The transport queues full outcomes under `connectionLock` and only signals that work is available. The manager is the single queue consumer and drains it while holding its connection-selection lock. Wake signals may conflate; the actual outcomes must not, because even an immediate loss/recovery pair invalidates in-flight consumer work. No job identity or generation is attached to an outcome.

Starting a new run clears undelivered old outcomes before installing its job. The manager consumes the old disconnect before admitting that run, so a queued wake from the old run finds only the current queue. Status publication checks `connectionJob` before queuing an outcome. Asynchronous endpoint closing never publishes another status.

The drain callback runs with the connection lock held, so its caller must already hold the manager lock. Worker publication only queues and signals; it must not call the manager directly and invert that lock order. A normal outcome has no `end`; `RETRYING` marks established loss while transport work continues, and `STOPPED` releases that transport.

## A queued write belongs to the captured endpoint

A null receipt means immediate rejection. Cancelling an observer does not unsend bytes. Written means the transport write returned, before throttling, and says nothing about ECU acceptance. Dropped entries complete as Cancelled.

## Manual retries use the latest limit on both sides of the pause

The first open counts toward the limit. Check the current setting after a failed attempt to avoid a final delay and again before reopening because the user may lower the limit during the pause. An unavailable settings snapshot must not consume an attempt or substitute the default. Automatic runs retain their original mode throughout recovery.
