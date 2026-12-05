## Dashboard intentionally requests landscape as the car's instrument cluster

Dashboard is the only screen intended to lock orientation. Keep its
`SCREEN_ORIENTATION_SENSOR_LANDSCAPE` request; the maintainer explicitly excluded
removing that lock and adding portrait support from the tablet roadmap. Platforms
can ignore the request on large displays, but that compatibility behavior is not
authorization to remove the product's landscape requirement.

## Keep primary gauges transparent over the dashboard surface

Theme changes must not wrap the central gauges in their own cards. The arc and value remain directly on the dashboard background in both light and dark modes; theme colors only affect the arc, ticks, and text.

## Give the unfilled gauge track contrast against the resolved background

On a light resolved background, blend the theme outline 18% toward the background so the track stays visible without looking too dark. Keep `surfaceVariant` for dark backgrounds. Active gauge sections use the injected `SensorPresentationCatalog` ranges and colors shared with Sensors; gaps remain neutral. Infer appearance from the resolved Material background color rather than system appearance.

## Weighted dashboard regions need explicit spacing

The primary gauge region expands to consume remaining height, so `SpaceBetween` cannot also guarantee separation from the status bar and secondary readouts. Keep explicit vertical gaps between those regions and within the narrow stacked gauges; landscape gauge and secondary-tile spacing remain their own layout contracts.

## Primary gauge needles follow connection availability

The RPM and speed gauges share normalized spring progress from `ui/compose/GaugeProgress.kt`; their digits and warning colors continue to reflect the latest live reading immediately. Dashboard targets zero when disconnected or when no finite live value is available. Hide the active arc or pointer whenever its value is unavailable, while keeping the neutral track and marks visible. The triangular needle's broad inner base stops short of the centered readout, and its sharp tip reaches the centerline of the neutral track; draw it after the marks so they cannot stripe the pointer. Because Dashboard keeps this animation state across availability changes, restored readings retarget smoothly from the current drawn progress. Read the animation only in Canvas drawing so it does not remeasure the dashboard at frame rate.

## Dashboard gauge choices use standard Settings rows with per-slot selectors

The gear opens a Navigation Compose destination styled with the shared `SettingsSection` and `SettingsActionRow` components. Each sensor row shows its selected gauge as a summary and opens a searchable full-height selector for that slot; one independent Dashboard style row offers Classic, Precise Arc, Thin Needle, Filled Arc, and Triangular Needle for both gauges. The selector toolbar, 16dp inset search field, and ChoiceDialog-style 56dp radio rows share one saveable vertical scroll container so low-height IME layouts can scroll past the toolbar instead of losing the option viewport. Keep the status-bar-safe area fixed outside the selector scroller, paint it with the toolbar surface, and consume its inset before `SecuTopAppBar`; the toolbar must scroll without exposing list text beneath system-bar icons. Apply Scaffold bottom/side safe-drawing/IME insets once. Do not auto-scroll to the toolbar when a query changes, since that would pull the focused field away from filtered options. The destination owns saveable gauge/style drafts and selector scroll position; opening a different slot starts at the top with a fresh query. Save writes both gauge names and the Dashboard style in one `UserPrefs` update; Back discards the draft, and Reset restores RPM, speed, and Filled Arc only in the draft. Missing or unknown Dashboard style preferences resolve to Filled Arc without rewriting stored preferences. Keep errors visible after a failed read/write, preserve a draft while settings load, and guard toolbar/system Back during a write. Dashboard alone owns landscape/fullscreen behavior, and its local theme override survives the settings round trip; a fresh Dashboard entry inherits the resolved app theme.

## Dashboard gauge marks keep their original visual density

Filled Arc and Triangular Needle keep eleven unlabeled decorative marks regardless of a selected sensor's configured `tickCount`. Classic, Precise Arc, and Thin Needle use configured scale ticks and labels through the existing dial renderer. Every style uses the selected sensor's title as the gauge container's TalkBack description and keeps its unit, precision, range normalization, and section colors; do not render the title as a caption beneath the dial, since that space belongs to the gauge. Classic and Thin Needle place the value/unit below the dial to keep their center-reaching pointers clear of the readout; the other three keep the centered value/unit block.

## Layout changes preserve sensor value and availability semantics

Secondary readouts keep their existing formatting, units, thresholds, missing-data placeholders, valid zero values, and connected-state gating. Primary dial colors come from shared catalog sections rather than Dashboard-specific thresholds.

## Do not infer load units without the ECU load-source configuration

The dashboard receives load and MAP as separate packet values, while firmware can derive load from MAP, TPS, synthetic load, or MAF. Equal load and MAP values therefore do not establish a unit; the dashboard must preserve the received load value without adding a percent label, clamping it, or requesting more ECU configuration. Keep the blank unit line in the load tile so all readout tiles retain consistent height. See the firmware's [load source selection](https://github.com/ashabelnikov/secu3app/blob/master/sources/funconv.c).

## Dashboard packet values expire when the connection drops

Clear the last sampled dashboard packet as soon as the connection state leaves `Connected`. Dashboard packets stay a non-replaying flow: each route collection starts without a packet and shows a value only after a fresh sensor packet arrives. Keep the Compose initial value null so stopping and resuming the route cannot reveal the previous session's reading; preserve existing null and zero-value behavior.

## The throttle chip follows the ECU's configured throttle flag

The throttle flag comes from the throttle switch or its configured sensor threshold. The physical choke position is a separate packet field.

## The gas-valve chip follows the reported GAS_V input

Firmware sends the raw GAS_V input in the sensor packet. A configured universal-output condition can select a different active fuel mode.

## Dashboard device selection is transport neutral

Bluetooth device selection belongs to Start. Dashboard renders the common sensor packet and connection-state streams for whichever transport is active; it must not read Bluetooth preferences or warn that a Bluetooth device is missing, because a valid USB session does not require one.

## System bars must restore without awaiting preferences

Dashboard's lifecycle cleanup runs in a canceled coroutine. Restore the captured system bars synchronously; awaiting DataStore there would throw cancellation before restoration. Forward the keep-screen preference to the Activity's existing scope, which applies it against the current route and handles storage failures independently.

## The Dashboard theme choice is temporary and route-local

Keep the optional light/dark override in saveable Compose state inside Dashboard content. A null override inherits the already-resolved application theme; saving state preserves a user's Dashboard choice through recreation, while a fresh route starts by inheriting the application theme again. Reserve fixed space for the toggle beside the horizontally scrollable status and warning chips.

When that inherited or selected mode resolves to light, Dashboard layers its warm beige scheme over the shared theme locally. Keep the app's root colors and semantic `LocalSecuPalette` unchanged; gauge range and warning colors continue to come from their existing shared sources.
