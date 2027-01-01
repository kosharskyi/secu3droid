## Count only distinct packet timestamps while the live dashboard is monitoring

The manual trip expires its counters after two seconds and connection loss clears the packet. Neither event supplies a new reading. Hold the last valid counters independently and allow five seconds without a fresh sample for both silent adapters and explicit disconnects. Retry progress, warning updates and manual resets must not extend that window. Duration ends at the last packet, including stops since the first positive RPM.

## A break in observation is not evidence of ECU loss

The editor, gallery and stopped Activity can all release the sensor subscription. Give a pending trip a fresh observation window on return. A completed summary survives that interruption in the dashboard entry, but must clear on the first new packet even at zero RPM. Dismissing it must not re-arm the previous trip.

## Trip peaks need the automatic trip even with summaries disabled

The summary preference controls publication of the result. A dashboard with a trip peak still needs the same positive-RPM start and silence timeout. Publish the start timestamp independently so expiration can clear the peak even if no further packet arrives.

## Five seconds of missing sensor samples precede the Bluetooth watchdog

When the same Bluetooth connection is still silent, defer expiry until its six-second watchdog resolves. Compare connectedSince and openedAt against the sample timestamp using the same monotonic clock. A physical loss or unsuccessful reopen releases the wait even if automatic retries continue. Valid traffic after the sensor deadline on the original socket ends the wait too.

A watchdog reopen can publish Connected and firmware before the first sampled sensor reading. Keep the original trip start and counters through that gap. Require traffic across a normal observation window on each reopened socket. A lone firmware response followed by another silence must still allow recovery. Wait two sampling intervals before publishing a traffic-based summary so the frame breaking silence can reach the dashboard. Only real samples advance duration and counters. The manual reset window remains two seconds.
