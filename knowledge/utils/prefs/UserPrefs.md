## Appearance migration distinguishes a missing key from a stored value

The new appearance key takes precedence whenever present; unknown or null values resolve to System. Only when it is absent does the legacy boolean apply (`false` = Light, `true` = Dark); when both keys are absent, use System. Reading this fallback is read-only and must not persist either key.

`UserPrefs` maps this precedence into its canonical `Settings.appearanceMode`; UI consumers must use that value. The legacy boolean is migrated only for reading older installations. Persisted appearance values are the stable strings `system`, `light`, and `dark`.

## DataStore owns settings reads and writes

The active values from `${packageName}_preferences` and `app_shared_prefs` migrate through `PreferencesMigrations` into `user_preferences.preferences_pb` and `app_preferences.preferences_pb`. Its finite allowlists include only keys still consumed by production; `columns_count` remains in the old file. Existing DataStore values win if migration is retried. Both stores are excluded from backup through the `datastore/` file path while the old SharedPreferences exclusion policy remains in place.

Settings consumers use the single `Settings` snapshot so multi-key observations stay coherent, and writes are suspending. Long-lived observers use `observeSettings` to report an I/O failure and retry centrally; one-shot reads and writes still propagate failures to their caller. Do not add synchronous accessors or treat failed reads as defaults.

## The legacy `writeLog` key now controls button visibility

Keep the persisted keys `writeLog` and `alwaysWriteLog` and their false defaults. `showLogControls` reads the existing `writeLog` value for the Sensors controls. The manager uses `isAlwaysWriteLogEnabled` independently, even if the controls are hidden.

## Sensor gauge style defaults to the precise arc without repairing storage

The stable `sensor_gauge_style` values are `current`, `precise_arc`, `thin_needle`, `filled_arc`, `triangular_needle`, and `sport`. Classic is the only choice whose sensor key (`current`) differs from its dashboard preference key (`classic`). Missing or unknown values resolve to `precise_arc` in memory without writing a replacement. Explicitly stored `current` and `thin_needle` values remain selected; the older-sensor and per-gauge numeric preferences remain independent.

## Injection timing display stores one shared presentation convention

The stable `injection_timing_mode` values are `btdc_720`, `atdc_720`, `btdc_360`, and `atdc_360`; missing or unknown values read as the `btdc_720` default without repairing storage. Main Settings owns the selector, and Sensors, Dashboard, and Fuel Injection parameters consume this same snapshot. Parameter edits transform the displayed value back to the desktop ECU representation; unchanged rounded values retain the exact raw packet Float.

## Legacy dashboard settings seed the factory layout

`dashboard_left_gauge` and `dashboard_right_gauge` store `GaugeType.name`; missing or unknown names resolve in memory to RPM and vehicle speed respectively without repairing storage. `dashboard_gauge_style` stores one of `classic`, `precise_arc`, `thin_needle`, `filled_arc`, `triangular_needle`, or `sport`; missing or unknown values resolve in memory to Filled Arc without repairing storage. The dashboard layout repository reads them together until the user saves a layout. An explicit factory reset uses RPM, speed, and Filled Arc.

## Fuel consumption calibration is independent of the ECU injector parameter

`fuel_flow_pulses_per_litre` is an application preference matching Manager's `FFFConst`: missing or invalid stored values resolve in memory to 16,000, and explicit writes accept only 1,000–32,000. It controls local sensor-flow presentation and logging; do not derive it from or write it to the ECU injector packet.

## Retired sensor column preference is intentionally ignored

Older installs may still contain the `columns_count` SharedPreferences key. No code reads, rewrites, or removes it; the Sensors UI derives columns from its current content width, and leaving the stale key untouched avoids an unnecessary preference migration.

## Bluetooth selection identity is the stored address

`bluetoothDeviceAddress` is the only Bluetooth identity used to validate, start, or reconnect a connection. `bluetoothDeviceName` is retained as display metadata only; older installs that have only the name must select their device again instead of guessing among bonded devices with duplicate names. The retired `bluetooth_auto_launch` flag only identifies an old Android observation to unregister. Replacing or clearing the MAC must discard that flag atomically so cleanup never targets a different adapter.

## The `wakelock` setting is the shared USB and Bluetooth background policy

Keep the persisted key `wakelock` and its false default. It now controls both transports: changing it while connected does not disconnect the ECU; when disabled, a true app background transition ends the session, and when enabled the foreground connection service keeps it alive. The connection-notification permission request-history flag records only whether Android's runtime prompt was already shown; permission grant state itself is always queried from Android.

## Dashboard mode temporarily forces automatic connection

The independent auto-connect choice survives dashboard mode. An absent `auto_connect` key inherits `connect_on_power` only when auto-launch was also enabled. Capture that fallback before changing auto-launch so a dormant charger setting cannot silently activate later.

## Usage analytics consent defaults to disabled

`usage_analytics_enabled` is a DataStore setting with a false in-memory default. The Analytics API is initialized only after a successful enabled snapshot; read failures close any collection already initialized in the current process.

## Check Engine waits for the stored auto-read preference before reading EEPROM

An absent `auto_read_saved_errors` key resolves to true to preserve the existing Android behavior. The error session waits for a successful preference read before automatically requesting EEPROM. The live stream and explicit refresh are independent of preference loading.

## The dashboard error hold applies across designs

The integer `dashboard_error_hold_ms` belongs to the user store. Missing or unsupported durations resolve to 3000 ms without repairing storage. Switching or resetting designs must leave the preference alone. It does not control the diagnostic screen or the built-in oil warning.

## Dashboard mode gates the saved trip summary choice without rewriting it

An absent `show_trip_summary` defaults to true even when dashboard mode is off. Preserve an explicit opt-out across mode changes and design resets. The automatic trip baseline never belongs in the user store with the manual reset counters.

## The original launch key remains the charger choice

Until `boot_launch_enabled` is present, boot inherits `auto_launch_enabled` so existing installs keep both triggers. Before changing the charger choice, capture the old boot value and any legacy auto-connect fallback in the same edit. Otherwise enabling charger launch on a fresh install would silently enable boot launch too.

## Screen wake and background operation are independent

Both lock-screen choices default off, even when boot or charger launch is inherited. Keep the saved choices when a parent switch is off. Only power launch can enable screen wake, and only dashboard mode can enable locked telemetry.

## USB and Bluetooth share the legacy string key for manual attempts

Keep `connectionRetries` as a stored string for migration compatibility. The snapshot exposes only the effective integer. Old positive Int values above 30 resolve to 30, while missing, malformed, overflowing or nonpositive values resolve to 5 without rewriting storage. New writes must be within 1–30.
