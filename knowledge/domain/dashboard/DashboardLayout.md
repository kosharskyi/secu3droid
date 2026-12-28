## A readout has three independent sensor bindings

The caption, value and unit resolve their own sensor even when they share a parent. Set all three during creation. The group has no sensor binding to inherit, and editing one child later must leave its siblings alone.

## A condition and a numeric gauge can coexist

An element can use a gauge for its value and a separate source for visibility and color. The indicator, system warning and ECU error bit are mutually exclusive alternatives for that second source. A missing error bit is unbound. Zero is the crankshaft synchronization fault. Initialize active-only visibility when binding an unconditioned layer to an error, but preserve explicit state choices when switching conditions. Clearing the condition must preserve the numeric gauge.

## Sibling layers can occupy nonconsecutive slots

The document interleaves groups, children and other roots in one list. Moving a layer to a sibling's slot shifts only entries with the same parent. Moving a whole group leaves its children's slots and relative bounds intact. A hidden child still occupies its slot in a packed group.

## Arrangement must preserve an unchanged document exactly

The editor compares the result with the draft to enable commands and record history. Ignore subpixel floating-point drift when recomputing centers and equal gaps. Avoid applying the interactive minimum size to an alignment, since ungrouping can legitimately produce smaller layers. Only freely positioned siblings share a frame suitable for these operations.

## The gauge name alone does not identify a dashboard source

The saved gauge stays a packet gauge name for compatibility. A missing `trip` flag is false in older Gson documents. Only distance, consumed litres and consumption per 100 km can opt into the trip calculation. Preserve the flag on all three readout children, clear it when selecting a raw gauge and compare the full source when grouping labels or keying graphs.

## Templates share only the starting layout

Keep the warning group, packing rules and visibility conditions common to every nonempty template. Only connection and ECU signals belong in the factory warning group. Keep voltage and temperature signal bindings available for existing documents and manual edits, while new templates use numeric limits alone for those readings. Reserve the same top band for them even when an inactive preview shows only the connection status. The travel layout binds both trip and ECU variants of the same gauges, including on their caption and unit children.

## Missing limits mean the numeric layer has no highlighting

Apply gauge defaults only when building a new template or explicitly restoring limits. A missing JSON field also represents an old document or a deliberate opt-out. Replacing a source clears the thresholds, including a change between trip and ECU data for the same gauge. Undo restores the original layer with its thresholds.

## An absent decimal count and zero mean different things

Keep the override nullable for older Gson layouts. Null follows the current sensor's precision, while zero explicitly rounds to whole units. The override stays with the layer when its source changes and must never affect limit comparisons, graph samples or tick labels.

## A scale override belongs to the complete source binding

An absent range follows the current source and injection timing mode. Store both endpoints together and clear them on a source change, including a trip/raw switch. A custom range changes the drawing only. Keep numeric limits and fuel reserve thresholds in sensor units.

## Missing instrument colors differ from an automatic value color

When the whole color pair is absent, bars and graphs use the old foreground for both the scale and the reading. Once the pair exists, a null value color means inheritance from the group or theme, even if the scale still uses the legacy foreground. Zero is an explicit transparent color. Keep the legacy foreground until the scale itself is edited so changing the reading alone preserves old tick and track opacity.

## Signal processing belongs to the complete source

Keep averaging and rounding when duplicating or restyling a layer. Clear both when switching between trip and ECU readings, even if the gauge enum did not change. Decimal precision remains independent.

## A missing state background and zero have different meanings

Older designs omit `DashboardAppearance.background`. Keep null for automatic fallback to the element surface. Zero is a saved, fully transparent override. Preserve both values when hiding a state or clearing its binding.

## Orientation belongs to the layer across source changes

Keep bar direction and icon rotation independent of the sensor and PNG identity. Two layers may share an archive PNG and point in different directions. Use null for horizontal, forward and unrotated defaults so returning to the original appearance restores equality with older documents in editor history.

## Preserve dormant bar settings when the scale changes

A saved zero origin applies only to a range that strictly crosses zero. The range can change with injection phase preferences even without a document edit. Keep the choice in the layer when the current range or style cannot use it. Likewise, hiding segment controls or replacing limits must not erase the saved count or color-zone choice. Absent bar fields in version 1 designs select the original solid style.

## A Sparkline range belongs to the Value layer's source

The optional Sparkline owns its range separately from scaleRange, which is invalid on Value. A custom range equal to the current sensor defaults is still a pinned range. Switching source, including the trip flag, returns a custom plot to sensor bounds and retains the chosen appearance.

## Only the integer part uses the minimum digit count

Count positions in the formatted reading after rounding so a carry can remove a leading position. The sign, fraction and missing-value dash never consume a reserved digit. A null number style selects the original text layout, including the saved size of a digital dial while its analog style is selected.

## An absent advanced block preserves the instantaneous limit path

Older designs have no advanced options. The editor drops the block when all values return to their defaults. A condition stores the full secondary source including the trip flag and is independent of the layer’s visibility binding. Switching the primary source clears the whole limits object.
