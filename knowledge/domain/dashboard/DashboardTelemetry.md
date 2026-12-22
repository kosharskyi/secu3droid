## Firmware capability can distinguish some missing values from zero

The processed `q` packet uses explicit sentinels for some readings and emits zero for several fields compiled out of certain firmware variants. Use known firmware options to identify capabilities and preserve legitimate zeros. A field can still report zero for both an unmapped physical input and a real reading when firmware exposes no distinction in this packet.

## Oil pressure uses the warning session even if an analog value is present

A warning binding uses `DashboardWarningSession` for the ECU error pulse and its hold interval. The numeric oil pressure binding reads the separate analog value. Disconnect clears both readings and graph history. Dashboard graphs share one `SensorChartSession`, with unavailable samples breaking the line.

## Trip graphs follow the reset baseline without altering ECU history

The chart snapshot and the sampled dashboard packet can advance at different times. Compare cumulative deltas against the last chart point. A buffered point with more distance or fuel than that endpoint can predate a reset across a counter wrap. Break the trip trace there while retaining the raw trace. Average consumption does not have this monotonic property.

## Dashboard highlights and warning lamps have different owners

The built-in coolant, oil temperature and voltage warnings use the fixed bands even when a numeric layer has custom limits or no limits. Lower thresholds are exclusive and upper thresholds are inclusive to preserve the lamp transitions at the exact boundary. Compare displayed units before rounding, and keep unavailable readings distinct from zero.

## Fuel reserve includes the threshold itself

Unlike a numeric low band, reserve activates at equality. Use the layer's own threshold even when the same layer displays a different gauge. A missing threshold means 5 L, while an explicit zero must survive a save and reload. SECU-3T has no fuel reading. On supported firmware, an unassigned FTLS input sends the same zero as an empty tank (measure.c), so the lamp must remain opt-in.

## Count each dashboard fuel sample once

Stamp the packet before combining it with settings, connection, warning and trip-timeout updates. Otherwise those emissions overweight the last reading, and equal consecutive packets can collapse in StateFlow. The moving average uses the dashboard's 100 ms samples in the interval (now − duration, now]. Start with the first available reading and discard the window on loss of data or collection.

When averaging is enabled, the fuel trace records the same averages as the readout and reserve lamp. Its 10-second visible history is independent of the averaging window, which may span 60 seconds. Other graphs still use the full packet stream.

## Speed conditions compare the unrounded vehicle speed in km/h

The active state includes equality. Give overlapping hourly and per-100-km readout groups the same threshold and opposite visibility so the caption, value and unit switch together. Hide both groups for unavailable speed. A stopped vehicle has a valid speed of zero even though instantaneous consumption per 100 km is unavailable.
