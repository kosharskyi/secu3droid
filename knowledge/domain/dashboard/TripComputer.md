## Reset snapshots belong to the app, across all designs and connections

The two raw totals share a single UserPrefs edit. Apply the current correction once to the raw litre difference, then derive trip average from those litres. Never store adjusted counters. Ignore the retired trip_fuel_correction key so an old installation cannot silently reactivate a correction. There is no ECU identifier in the snapshot, so a driver switching cars needs a fresh reset. The initial reset is explicit, and an unavailable fuel counter at that time leaves fuel and average unavailable until another reset.

## A backwards jump is ambiguous

Firmware wraps distance at 100,000 km and consumed fuel at 10,000 L. When the counter drops by more than half its range we use the shorter forward distance through zero. Smaller drops leave the trip unavailable while readings are below the baseline. Two samples cannot distinguish multiple wraps, an ECU replacement or a sufficiently large manual change from a wrap.

## Only sensor packets renew the two-second reset window

Expire the trip before combining with firmware, preferences and warnings. Changes to those flows can arrive while the ECU has stopped streaming. The timeout leaves the existing display policy for ordinary gauges intact.

## Accumulated and instantaneous fuel use different calibration paths

Firmware injector.c encodes accumulated litres at 1024 ticks/L, matching SensorsPacket and Secu3Man. The ECU uses its own pulses-per-litre constant for the total. The Android instantaneous flow calculation uses the app setting.

## Refuelling compares against the already corrected trip

Freeze the factor and the unformatted trip litres together. A second calibration multiplies the saved factor by the ratio of filled to displayed litres. Reading a new factor with the old volume would compound a concurrent edit, so check the expected factor inside the DataStore transaction. Saving calibration and assigning a reset key are independent operations.

## Instrument defaults must not move the trip baseline

The correction key belongs to the same atomic edit as pulse calibration and timing mode. Removing that key rescales the current trip from raw counters, so the reset must never call the trip reset operation.

## Keep packet freshness separate from the last displayed packet

The same two-second timeout that expires trip readings must also publish a stale sample for advanced alerts. Retain the packet for ordinary dashboard consumers. A silent connected adapter can otherwise leave a periodic alert active without new ECU data.

## Keep the sampled timestamp on the Bluetooth watchdog clock

The automatic trip compares sampledAtMillis with the socket open time and valid frame times. Use System.nanoTime in milliseconds for both. Keep the dashboard sampler interval and the trip's allowance for delivery in sync.
