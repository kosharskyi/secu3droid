## Reset snapshots belong to the app, across all designs and connections

The two raw totals share a single UserPrefs edit. Never store the adjusted litres as a baseline. A new factor applies retroactively to the whole difference. There is no ECU identifier in the snapshot, so a driver switching cars needs a fresh reset. The initial reset is explicit, and an unavailable fuel counter at that time leaves fuel and average unavailable until another reset.

## A backwards jump is ambiguous

Firmware wraps distance at 100,000 km and consumed fuel at 10,000 L. When the counter drops by more than half its range we use the shorter forward distance through zero. Smaller drops leave the trip unavailable while readings are below the baseline. Two samples cannot distinguish multiple wraps, an ECU replacement or a sufficiently large manual change from a wrap.

## Only sensor packets renew the two-second reset window

Expire the trip before combining with firmware, preferences and warnings. Changes to those flows can arrive while the ECU has stopped streaming. The timeout leaves the existing display policy for ordinary gauges intact.

## Accumulated and instantaneous fuel use different calibration paths

Firmware injector.c encodes accumulated litres at 1024 ticks/L, matching SensorsPacket and Secu3Man. The ECU uses its own pulses-per-litre constant for the total. The Android instantaneous flow calculation uses the app setting. A matching instantaneous reading alone cannot establish a correction for the ECU total.
