## Firmware capability can distinguish some missing values from zero

The processed `q` packet uses explicit sentinels for some readings and emits zero for several fields compiled out of certain firmware variants. Use known firmware options to identify capabilities and preserve legitimate zeros. A field can still report zero for both an unmapped physical input and a real reading when firmware exposes no distinction in this packet.

## Oil pressure uses the warning session even if an analog value is present

A warning binding uses `DashboardWarningSession` for the ECU error pulse and its hold interval. The numeric oil pressure binding reads the separate analog value. Disconnect clears both readings and graph history. Dashboard graphs share one `SensorChartSession`, with unavailable samples breaking the line.

## Trip graphs follow the reset baseline without altering ECU history

The chart snapshot and the sampled dashboard packet can advance at different times. Compare cumulative deltas against the last chart point. A buffered point with more distance or fuel than that endpoint can predate a reset across a counter wrap. Break the trip trace there while retaining the raw trace. Average consumption does not have this monotonic property.

## Dashboard highlights and warning lamps have different owners

The built-in coolant, oil temperature and voltage warnings use the fixed bands even when a numeric layer has custom limits or no limits. Lower thresholds are exclusive and upper thresholds are inclusive to preserve the lamp transitions at the exact boundary. Compare displayed units before rounding, and keep unavailable readings distinct from zero.

## Fuel reserve includes the threshold itself

Reserve needs 5 continuous seconds at or below the threshold, using the unrounded reserve SMA or raw fuel when averaging is off. Once active, it clears only above threshold + 0.5 L. Layers with the same threshold share state within one collection.

Use packet timestamps only. A gap of at least 2 seconds restarts pending confirmation, while an unavailable reading or a new collection also clears an active lamp. Trip resets have no effect.

Use the layer's own threshold even when the same layer displays a different gauge. A missing threshold means 5 L, while an explicit zero must survive a save and reload. SECU-3T has no fuel reading. On supported firmware, an unassigned FTLS input sends the same zero as an empty tank (measure.c), so the lamp must remain opt-in.

## Count each dashboard sample once per source and averaging interval

Stamp the packet before combining it with settings, connection, warning and trip-timeout updates. Otherwise those emissions overweight the last reading, and equal consecutive packets can collapse in StateFlow. The moving average uses the dashboard's 100 ms samples in the interval (now − duration, now]. Start with the first available reading and discard the window on loss of data or collection.

Include the trip flag in the source. Reset only trip windows when the baseline changes, even if the packet timestamp has stayed the same. A reserve lamp can be the only consumer of a fuel window. It shares the numeric reading only when both intervals match.

Averaged graphs use the same 100 ms samples as their readouts. Their 10-second visible history is independent of the averaging interval, which may span 60 seconds. Unfiltered graphs still use the full packet stream, including when another graph averages that source.

## Injection timing wraps once per 720 degrees

Average the unit vectors in ECU coordinates before applying the selected display convention. At opposite phases use the latest sample because the mean direction is undefined. A steady 720° must stay at the upper endpoint of the dial even though it represents the same direction as zero.

## Speed conditions compare the unrounded vehicle speed in km/h

The active state includes equality. Give overlapping hourly and per-100-km readout groups the same threshold and opposite visibility so the caption, value and unit switch together. Hide both groups for unavailable speed. A stopped vehicle has a valid speed of zero even though instantaneous consumption per 100 km is unavailable.

## Trip calibration scales the window snapshot only

The same gauge can represent instantaneous or trip consumption. Only trip litres and trip average carry the factor. Keep their samples and trace uncorrected so a settings emission with the same timestamp can immediately rescale the full window and its history. Unfiltered traces already use TripState with the current factor. Applying the factor again in the renderer would double the correction.

## Error conditions are independent of the Check Engine lamp

The firmware excludes startup (bit 15) from the lamp trigger and times the lamp separately. Use the held mask even when the lamp is off. The built-in oil warning still excludes SECU-3T and uses its own 500 ms hold for bit 20. Reading the configurable mask here would extend the built-in lamp as well. Reject out-of-range indices before shifting because JVM shifts wrap at 32.

## Compare peak samples before rounding or bounding the scale

Use the timestamp of the sampled packet. Warning and chart emissions can reuse it and must not renew a hold. Injection phase is compared in the selected display convention, so wait for the saved convention before restoring trip records. Only a peak using the averaged source depends on its averaging window.

Trip peaks belong to the dashboard entry across observation restarts. A missing reading hides them while timed peaks are discarded. Changes to manual counter baselines invalidate trip-derived readings independently of the automatic trip, and fuel calibration leaves distance intact.

## A zero-duration trace window belongs to the sampled dashboard

A raw Sparkline uses a DashboardWindow with zero milliseconds to share the same 100 ms packet cadence as the number. The element's averaging window remains null so neither its reading nor the full-rate Graph subscription is redefined. Reserve history only for consumers that plot it.

For the same source and averaging interval, keep the longest requested history once. Slice at the consumer boundary using the latest packet timestamp, including the left endpoint. An averaged Graph still sees ten seconds when a Sparkline sharing its buffer requests sixty. Repeated timestamps replace the endpoint and a non-finite point separates runs.

## Switching the active page must not restart telemetry

The subscription depends on the set of designs and their layouts. The active ID changes separately, including when two designs have identical layers. Share each averaging window and the longest trace once. Fuel lamps still use the owning design’s fuel interval and per-threshold debounce. Layer IDs can collide between copies, so keep peak records per design. A hidden page continues collecting trip peaks but loses its short timers.

## Confirm advanced limits before chart and page redraws can replay a signal

Each observed design owns its own threshold timers, even when two designs have identical layer IDs. Only a distinct packet timestamp advances confirmation or re-arms a periodic signal. An inactive page still consumes its transitions, so opening it cannot replay a one-shot sound. A trip baseline or calibration change can invalidate affected states on the very same timestamp.

For an advanced rule, absence from the confirmed alert map means no alert. Falling back to the instantaneous match bypasses delay, hysteresis and the secondary condition. Only the layer reading can opt into averaging. Its condition always compares the unrounded source in display units.
