## Capabilities combine firmware facts with current DBW confirmation

Construct a new snapshot from the current nullable `FirmwareInfoPacket` and the session’s DBW confirmation; do not retain the mutable packet or rebuild individual rules in UI or ViewModel consumers. Null firmware is intentionally permissive for field availability and editor previews, but optional tabs remain hidden except Choke at its historical base-list position. Lambda channel selection remains false until firmware is known; once known, fuel injection, gas dose, or CARB_AFR support enables channel selection. Lambda STOICH has the narrower rule: only fuel injection or gas dose enables it. CARB_AFR-only firmware supports Lambda channels without enabling STOICH.

## Shared field rules accept only the changing parameter values

Capability methods take the current missing-teeth value, throttle-as-map state, merged-output state, or acceleration enrichment mode where availability depends on an editable parameter. They do not own screen enums, localized resources, CKPS TDC geometry, or packet mutation. Keep unknown incoming values visible and do not clamp them to the currently supported choices.

The firmware's option bit 2 is shared with the desktop controller's ODDFIRE_ALGO flag: it disables CKPS teeth-before-TDC selection and enables seven-cylinder choices. Preserve both interpretations.

## Page labels and order stay in the UI while support stays here

`ParameterPageSpec` owns localized titles and the stable page order; this class decides whether a `ParameterPage` is supported. The source produces the capability snapshot from firmware and DBW confirmation for the current editor, and the route passes that same snapshot to page rendering and page-list filtering so an ECU change updates both consistently.
## Functions load thresholds share the UI and command predicates

Lower load is editable only when load-grid mode is off. Upper load also stays disabled for protocol source `1` (MAP barometric correction). The same `ParameterCapabilities` predicates drive the screen styling and `FunctionsControl` stale-command guard; unknown firmware remains permissive for family-gated pressure controls, while manual APPS1 calibration requires DBW confirmation.

## ADC channel availability keeps ADD_I4 independent

ADC channels 0–5 are always available, channel 7 (ADD_I4) follows TPIC8101, and channels 6 plus 8–11 follow the non-SECU3T family gate. This preserves the desktop case where a SECU3T with TPIC8101 can edit ADD_I4 while the other additional inputs remain disabled.

## Lambda base controls allow unknown firmware but gate known unsupported ECUs

Base Lambda numerics, flags, and sensor selection are previewable while firmware discovery is incomplete; a known ECU without Lambda support disables them. Lambda channel selection remains restricted to known FI, GD, or CARB_AFR, and STOICH remains restricted to known FI/GD. MS additionally requires the current strokes-per-step value to be zero, and command admission rechecks that value and current firmware.

## Recheck support at the moment of command admission

Forms collect `capabilities` for rendering. Domain edits read `currentCapabilities` synchronously because a pending UI callback can outlive the last collected snapshot. The live source additionally requires an active connection when admitting DBW edits, independently of the probe result retained through pause.

## A build can support more pages than its source

The local source limits the catalog even before the first option snapshot arrives. Apply that limit before the usual firmware predicates to prevent a transient list of unsupported tabs. A missing snapshot must keep the local form inactive.
