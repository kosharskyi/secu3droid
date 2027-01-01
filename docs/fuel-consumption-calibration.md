# Trip fuel calibration specification

**Status at the time of writing — ready for implementation approval.** Commit `8aa63975` introduced general-purpose averaging and rounding for the Dashboard. This specification was checked against that commit. Calibration is a separate change.

## Goal and agreed scope

Let users compensate for a consistent percentage difference between the trip meter reading and the amount of fuel added between two full tanks. Users can enter a correction factor manually or calculate it from refuelling data. The correction applies only within the app.

**The [backlog item](backlog.md#trip-meter) covers only the litres used during a trip and the average fuel consumption for that trip.** Instantaneous consumption in L/h and L/100 km remains unchanged for every factor.

## Settings and scope

| Setting | Value |
|---|---|
| Name | Trip fuel correction factor |
| Range | 0.500–1.500 inclusive |
| Default | 1.000 |
| Precision | Three decimal places |
| Scope | One factor shared by all Dashboard designs in the app |
| Storage | DataStore, independent of the ECU connection |

Apply the factor once to the difference between fuel counter readings. Calculate the trip average from the corrected litres. The trip meter, gauges, charts and thresholds must use consistent values for both readings.

Leave the ECU fuel total, fuel flow frequency in Hz, fuel level and reserve, distance, sensor screens, diagnostics, CSV/S3L logs and injection parameters unchanged. Keep the existing firmware, SECU-3 Manager, protocol, `SensorsPacket`, transport, packet rate and design format unchanged.

## User interaction

### Entry points

1. In general settings, show “Trip fuel correction factor” next to “Pulses per litre of fuel”. Display the current value and percentage, for example “1.110 (+11.0%)”. Opening settings must not start collecting sensor packets.
2. In the trip meter dialog, show the current factor and the “Calibrate trip fuel” action alongside the trip reset control. Keep the existing trip reset and hardware button assignment.

Both entry points open the same Material3 dialog without adding a navigation route.

### Manual adjustment

- Prefill the field with the current factor. Show the allowed range and update the percentage using `(K − 1) × 100%`.
- “Restore 1.000” changes only the draft. “Calculate from refuelling” opens the calculation using the currently saved factor.
- “Apply” saves a valid value. Cancelling or dismissing the dialog without confirmation leaves the saved data unchanged.

### Calculation from refuelling

Show brief instructions. Fill the tank and reset the trip meter. The next time you fill the tank, enter the volume from the receipt before resetting the trip meter again. Both readings must cover the same interval. Include any partial fills during that interval in the total volume.

| Field | Behaviour |
|---|---|
| Trip fuel used (L) | Prefill with the current corrected trip litres when available. Allow editing and manual entry while offline. |
| Fuel added (L) | Leave empty initially. |
| Current factor | Show the saved factor used to produce the trip meter reading. |
| New factor | Recalculate as the user types. |
| Correction | Show the percentage change from 1.000 for the new factor. |

Capture the reading and factor together when the calculation opens. New packets, a lost connection or screen rotation must not overwrite the fields. If the user leaves the prefilled reading unchanged, use the exact volume before display rounding and averaging. Once the user edits the field, use the entered number.

“Apply” saves the new factor without resetting the trip. In the same DataStore transaction that writes the result, verify that K still matches the captured value. If K has changed, prompt the user to repeat the calculation with current data. Saving K is independent of the “Save” button for the trip reset key assignment. Calibration must leave both the assigned key and any draft assignment unchanged.

### Validation and adaptive layout

- Accept a comma or a period as the decimal separator. Reject malformed input, infinities and NaN. Both volumes must be positive.
- Disable “Apply” while any required input is empty or invalid. Explain each error next to the relevant field. Reject out-of-range factors without clamping them to the nearest limit.
- If a DataStore write fails, retain the input, show an error and allow a retry.
- Use a decimal keyboard and scrollable content. Keep controls accessible when the on-screen keyboard is open. Limit the dialog width in large windows and keep all actions accessible in narrow windows. Provide English, Ukrainian and Russian translations.

## Calculations

Use `Double` for calibration calculations. Store the final factor to three decimal places.

    K_new = K_current × V_added / V_trip_meter
    V_corrected = V_raw_trip × K

For the first calibration, K is 1.000. For subsequent calibrations, the user enters the already corrected trip meter reading. If the internal calculation uses the raw counter difference, avoid applying the current K a second time.

| Current K | Trip meter (L) | Fuel added (L) | New K |
|---:|---:|---:|---:|
| 1.000 | 36.04 | 40.00 | 1.110 |
| 1.110 | 39.50 | 40.00 | 1.124 |
| 1.124 | 40.00 | 40.00 | 1.124 |
| 1.124 | 40.50 | 40.00 | 1.110 |

### Trip readings

Calculate the raw counter differences, accounting for wraparound at 10,000 L and 100,000 km. Then multiply the litres by K. For a positive distance, calculate average fuel consumption as `corrected litres × 100 / kilometres`. Apply K only once.

Changing the factor recalculates the entire current trip. The baseline readings, distance and reset state remain unchanged. Resetting the trip stores the raw counters and preserves K. Keep the existing handling of unavailable readings and the two-second freshness window for resetting the trip. Settings updates must not extend that window.

### Instantaneous consumption

Keep the existing L/h and L/100 km calculations, the pulses-per-litre setting and the rule that L/100 km is unavailable at zero speed. Changing K has no effect on instantaneous readings, averaging, rounding, chart history or thresholds.

For both trip fuel readings, evaluate thresholds against the corrected value before averaging and rounding.

### Integration with averaging in `8aa63975`

For both trip fuel readings, `mean(K × x) = K × mean(x)` when one factor applies to the entire window. Store raw values in the buffer. Apply the current K exactly once to the resulting mean and each point in the visible history. This allows the app to recalculate history without waiting for new packets.

| Data path | Rule |
|---|---|
| `TripState` and the trip meter dialog | Retain the raw counter differences. Supply uncorrected litres and trip average to the buffer. Return the corrected result through `trip.value(gauge)`. Use unformatted trip data for calibration, independent of Dashboard element settings. |
| `DashboardTelemetry.value(source)` | Keep delegating trip sources to `trip.value` without multiplying again. Other sources continue to use existing ECU readings without K. |
| `DashboardTelemetrySession.average` | Pass raw values for the two trip fuel sources to `Buffer` with the existing availability checks. Keep `sample.value(window.source)` for other sources. |
| `DashboardAverage` | For either trip fuel reading, apply K to the mean and visible points in the same pass that creates the history snapshot. Leave the buffer unchanged. Return the final result from `value(element)` and `trace(element)`. |
| `DashboardTelemetry.chartReadings` | Preserve the full sampling rate of `SensorChartSession`. For trip data, use `trip.at(...).historyValue(...)` with the current K and check the reset boundary against the raw counters. Leave the `reading` path for ECU data unchanged. |
| `DashboardCanvas` | Keep using the current value for thresholds, the averaged value for the gauge and `element.rounded(value)` for text. Do not multiply in Compose. Keep the editor preview values unchanged. |

Define the selection rule once in the domain layer using the full `DashboardSource`. Apply the correction only to `CONSUMED_FUEL` and `FUEL_CONSUMPTION` with `trip = true`. With `trip = false`, the same types represent the ECU fuel total and instantaneous consumption per 100 km respectively. Both are independent of K, as are `FUEL_CONSUMPTION_HOURLY` and trip distance.

Changes to K update existing telemetry through the settings flow in `TripComputer.observe` without changing `sampledAtMillis`. Keep the `DashboardWindow(source, millis)` key, 100 ms sampling interval, existing window durations and 10 seconds of visible history. Keep K out of the window key and the design. Changing K must neither restart the session nor clear the windows. Repeated events with the same timestamp must not add samples. Changes to `startKm` or `startLitres` continue to clear only trip windows. Preserve `NaN` gaps, unavailable readings, genuine zeros and the existing disconnect behaviour.

## Storage and compatibility

Use the new DataStore key `fuel_consumption_correction`. Default to 1.000 if the value is missing or invalid. Read K and the baseline counters from a single snapshot. Expose the same K to general settings through a flow without subscribing to packets. Distinguish a read failure from a missing key. On failure, prevent writes based on an unverified K, show an error and retain the existing read retry behaviour.

Ignore the old `trip_fuel_correction` key. The feature removed in commit `66d0a187` allowed values up to 2.0. Restoring the old factor automatically could unexpectedly change trip readings. Leave baseline counters and design documents untouched. No Room migration is required.

## Components and contracts

| Component | Changes |
|---|---|
| `domain/dashboard/TripComputer.kt` | Read and write K in the existing DataStore, parse and validate input, and calculate the factor from refuelling data. Expose K separately from the sensor stream. |
| `TripState` | Add `correction` with a default of 1. Preserve the raw counter differences and apply K to litres before calculating the trip average. |
| `DashboardTelemetry.kt` | Keep ECU and trip sources separate. Verify that trip readings and charts receive corrected data from `TripState`. |
| `DashboardTelemetrySession.kt` | Keep raw buffer samples separate from corrected window results. Verify the existing display paths in `DashboardCanvas.kt` without adding calculations to the UI. |
| `DashboardViewModel.kt`, `DashboardTrip.kt` | Add the trip meter entry point and pass through available trip data and user actions. |
| `SettingsViewModel.kt`, `SettingsScreen.kt`, `SettingsRoute.kt` | Display K in general settings and open the shared dialog without starting telemetry collection. |
| `FuelCalibrationDialog.kt` | Provide a shared Compose component for manual adjustment and calculation. |
| `values*/appearance.xml`, `values*/dashboard_canvas.xml` | Supply UI strings, hints and error messages. |
| `DashboardTelemetryTest.kt`, DataStore, settings and Dashboard tests | Verify calculations, persistence and both entry points. |
| `knowledge/domain/dashboard/TripComputer.md`, `DashboardTelemetry.md` | After implementation, update the rules for storing raw counters and applying K. |

The domain component owns calibration formulas and rules. ViewModels coordinate calls and expose presentation state. Do not add a separate manager, repository or service for the factor.

## Acceptance criteria and validation

- [ ] K = 1.000 preserves existing readings. The old key remains inactive. The new value survives app restarts and design changes.
- [ ] Both entry points produce the same result. Verify manual entry, restoring 1.000, cancellation and retrying a failed write.
- [ ] Verify all four calibration examples, both decimal separators, zero and negative volumes, empty and non-numeric input, the limits of 0.500 and 1.500, and values outside those limits.
- [ ] With K = 1.130 over 500 km, a raw volume of 40 L gives 45.2 L and 9.04 L/100 km. For the same packet, instantaneous readings of 0.8 L/h and 6 L/100 km remain unchanged.
- [ ] A wrap from 9,998 to 2 L with K = 1.100 gives 4.4 L. Verify odometer wraparound, zero speed, zero distance and an unavailable counter.
- [ ] Changing K updates both trip fuel readings, their charts and their thresholds without double correction. Resetting the trip preserves K. Changing K preserves the trip.
- [ ] In `DashboardTelemetryTest`, supply two trip samples with raw average consumption of 6 and 10 L/100 km at 0 and 100 ms, using K = 1.000 and a one-second window. At the same 100 ms timestamp, change K to 1.100. Expect a current value of 11, a mean of 8.8, unaveraged chart points `[6.6, 11]` and averaged points `[6.6, 8.8]`. The value 11 triggers a threshold of 10.5. Allow for `Float` precision.
- [ ] Display both variants of `FUEL_CONSUMPTION` and `CONSUMED_FUEL` alongside `FUEL_CONSUMPTION_HOURLY`. Test two averaging intervals, chart gaps and restoring K to 1.000 without a new packet. Only trip fuel readings and their history are recalculated. Both instantaneous readings and the ECU fuel total retain their values, charts and thresholds. The RPM and fuel reserve windows remain intact.
- [ ] Changing K does not extend the two-second freshness window for trip data. Verify write conflicts, DataStore read failures and the independence of saving K from assigning the reset key.
- [ ] Logs, sensors, ECU parameters and raw counters remain unchanged. General settings send no requests to the ECU.
- [ ] Test connection loss, editing the prefilled field, changing K during calculation, screen rotation and the on-screen keyboard.
- [ ] Test phones and tablets in both orientations and narrow split-screen windows. Record any untested configurations.

### Implementation validation commands

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleDebugAndroidTest
./gradlew :app:connectedDebugAndroidTest
```

## Outside the initial scope

Separate factors for petrol and gas, vehicle profiles, refuelling history and statistics, automatic combination of multiple calibrations, writing the correction to the ECU and changing injector flow rates are outside the initial scope. Users switching vehicles need to check the shared factor.
