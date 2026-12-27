## Renamed DataStore keys migrate before the first snapshot

Only the user DataStore has a migration. Move each renamed entry and remove its source in the same transaction. A present destination always wins, including an explicit false. Never import SharedPreferences again. A missing or unknown `appearance_mode` follows the system.

Use separate integer keys for `connection_retries` and `fuel_pulses_per_litre` because DataStore identifies keys by name across types. Preserve the old effective limit of 30 for larger positive Int values. Invalid strings leave the destination absent so normal defaults apply.

## The v1.4.0 launch choice seeds both triggers once

`auto_launch_enabled` controlled both boot and charger launch. Intermediate builds reused it for charger launch alone, so an absent boot choice is indistinguishable from a v1.4.0 upgrade. Preserve each explicit destination independently and remove the old key in the same edit. Keeping it would let a section reset reactivate both triggers on the next launch.

## DataStore owns settings reads and writes

Settings consumers use the single `Settings` snapshot so multi-key observations stay coherent, and writes are suspending. Long-lived observers use `observeSettings` to report an I/O failure and retry centrally; one-shot reads and writes still propagate failures to their caller. Do not add synchronous accessors or treat failed reads as defaults.

## Recording and control visibility are independent

The manager observes `auto_logging` even when `show_log_controls` is off. Sensors still exposes Stop for an active file.

## Sensor gauge style defaults to the precise arc without repairing storage

The stable `sensor_gauge_style` values are `current`, `precise_arc`, `thin_needle`, `filled_arc`, `triangular_needle`, and `sport`. Classic is the only choice whose sensor key (`current`) differs from its dashboard preference key (`classic`). Missing or unknown values resolve to `precise_arc` in memory without writing a replacement. Explicitly stored `current` and `thin_needle` values remain selected; the older-sensor and per-gauge numeric preferences remain independent.

## Injection timing display stores one shared presentation convention

The stable `injection_timing_mode` values are `btdc_720`, `atdc_720`, `btdc_360`, and `atdc_360`; missing or unknown values read as the `btdc_720` default without repairing storage. Main Settings owns the selector, and Sensors, Dashboard, and Fuel Injection parameters consume this same snapshot. Parameter edits transform the displayed value back to the desktop ECU representation; unchanged rounded values retain the exact raw packet Float.

## Fuel consumption calibration is independent of the ECU injector parameter

`fuel_pulses_per_litre` is an application preference matching Manager's `FFFConst`: missing or invalid stored values resolve in memory to 16,000, and explicit writes accept only 1,000–32,000. It controls local sensor-flow presentation and logging; do not derive it from or write it to the ECU injector packet.

## Bluetooth selection identity is the stored address

`bluetooth_device_address` is the only Bluetooth identity used to validate, start, or reconnect a connection. Names come from the current bonded devices and can collide. The retired `bluetooth_auto_launch` flag only identifies an old Android observation to unregister. Replacing or clearing the MAC must discard that flag atomically so cleanup never targets a different adapter.

## The `background_work` setting is the shared USB and Bluetooth background policy

Changing the preference while connected keeps the ECU session open. With background work disabled, a true app background transition ends the session. With it enabled the foreground connection service keeps it alive. The connection-notification permission request-history flag records only whether Android's runtime prompt was already shown; permission grant state itself is always queried from Android.

## Dashboard mode temporarily forces automatic connection

The independent auto-connect choice survives dashboard mode. Boot launch, charger launch and automatic connection all default to false independently.

## Usage analytics consent defaults to disabled

`usage_analytics_enabled` is a DataStore setting with a false in-memory default. The Analytics API is initialized only after a successful enabled snapshot; read failures close any collection already initialized in the current process.

## Check Engine waits for the stored auto-read preference before reading EEPROM

An absent `auto_read_saved_errors` key resolves to true to preserve the existing Android behavior. The error session waits for a successful preference read before automatically requesting EEPROM. The live stream and explicit refresh are independent of preference loading.

## The dashboard error hold applies across designs

The integer `dashboard_error_hold_ms` belongs to the user store. Missing or unsupported durations resolve to 3000 ms without repairing storage. Switching or resetting designs must leave the preference alone. It does not control the diagnostic screen or the built-in oil warning.

## Dashboard mode gates the saved trip summary choice without rewriting it

An absent `show_trip_summary` defaults to true even when dashboard mode is off. Preserve an explicit opt-out across mode changes and design resets. The automatic trip baseline never belongs in the user store with the manual reset counters.

## Locked telemetry consent is independent of launch triggers

Only dashboard mode activates the saved lock-screen choice. Disabling dashboard mode preserves the choice. A section reset clears it. Ignore any retired wake preference, including an explicit false.

## A section reset removes only the keys owned by that section

The user store also contains trip baselines, the reset button and dashboard designs. Never clear the entire store. The Instruments edit includes the correction key shared with TripComputer so observers cannot read a partially reset calibration from disk. The log destination is excluded because changing it also transfers persisted Android URI grants.
