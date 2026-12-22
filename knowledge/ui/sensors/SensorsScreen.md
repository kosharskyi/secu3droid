## Configured sensor cards are independent of connection state

Room-configured cards and their order remain available while disconnected. The modern gauge keeps its configuration but displays an em dash when there is no reading; indicators must communicate unavailable state rather than a false inactive value. A null gauge reading means no needle, not a zero reading. Legacy/raw sensors must receive a null packet while disconnected so stale readings are not presented as live.

Add, delete, and reorder operations must update the Room-driven card lists without waiting for another ECU packet. Packet arrival only refreshes each configured card's displayed reading.

## Preserve legacy gauge range colors

Legacy gauge section colors encode ECU ranges. Theme the dial text, needle, and background while preserving those range colors.

## Gauge cards resize to the active view's content

Each row uses the tallest card's natural outer height so wrapped titles do not leave staggered gaps between rows. Shorter cards fill that row height while their content keeps its natural dimensions; indicator content remains vertically centered. Numeric gauges use a natural-height value and unit block; Classic, Filled Arc, Triangular Needle and Sport use a square face, while Precise Arc and Thin Needle allocate enough height for their fitted circular face and outside scale labels. Classic and thin-needle dials show a value/unit footer, while the other four styles put their readouts inside the face. Recompute row height from current title wrapping, gauge mode/style, font scale, and window width so a row shrinks when its content becomes shorter. Pass the dial width into gauge layout rather than using `BoxWithConstraints` inside the card: rows use intrinsic height measurement, which cannot query intrinsic size through `SubcomposeLayout`.

The row-wrapping test uses an explicit Ukrainian resource configuration and provides it through both `LocalContext` and `LocalConfiguration`. Its long indicator title must wrap at the fixture width; the default English label may fit and would skip the row-height assertions.

## Dial blocks align at the bottom of equal-height cards

Put the spare row height between the title and the dial. The dial and its value/unit footer keep their natural heights and move together when a neighboring title wraps. The flexible space has zero intrinsic height so it cannot inflate the row's minimum height.

## Modern dial labels must reserve space along both sides of the arc

Select a symmetric, evenly spaced subset of configured ticks when the available width cannot fit every value. Place each selected label outside the range band using its measured radial text extent, check their text bounds against the canvas and one another, and include their full vertical bounds in the card's natural height. Reject label sets with duplicate rounded integers. Keep labels at 12sp when possible by searching the full radius range before trying 11sp and then 10sp; retain at least five evenly distributed labels so reducing label density never removes just the sides. The 150dp cell minimum leaves 102dp inside the card after its 48dp gutters and padding. At that narrow width a 10sp injector-phase endpoint exceeds the label canvas by 0.03dp at the nominal readout radius, so allow a 0.1dp radius tolerance to absorb this subpixel edge case without reducing the 32sp central readout target.

## Gauge and indicator columns follow the available window width

`SensorsScreen` derives the maximum column count from measured content width and a 150dp minimum cell scaled up with accessibility font size. Each gauge or indicator row divides that width among its actual items, with 8dp outer gutters and 16dp between cards even when a single card occupies the row. Cap the dial's allocation at the scaled minimum cell and center it in the wider card. Width changes from rotation, split-screen, or window resizing should reflow the existing item order without persisting a new layout preference. Drag previews use the measured bounds of the expanded cards, including partial rows.

## Raw ADC values retain their packet formatting and units

Raw ADC readouts preserve packet order and three-decimal formatting inside the outlined parameter-style group. The packet fields are already voltage-scaled, so every raw field displays the localized volts unit beside its value, including fields such as TPS that are presented differently in derived sensor screens. Unavailable packets must not invent zeros.

## Indicator state is visual, with its status retained for accessibility

Modern and legacy status indicators communicate active, inactive, and unavailable states through theme-aware fills rather than visible On/Off words. Keep the matching `stateDescription` for assistive technology; disconnected indicators must use a distinct neutral appearance instead of looking inactive.

## Logger state follows the singleton session, including background I/O failures

The logger may stop while packet writes run outside the Sensors route. The ViewModel must observe the logger's state flow instead of relying only on start/stop button snapshots. SecuLogger publishes logger errors to the global message queue directly, so errors do not depend on visiting Sensors; MainActivity displays queued messages while resumed.

## Global dial style applies only to modern dial cards

The saved gauge style selects the dial renderer for modern configured gauges. It must not override the old sensors view or a gauge's independent numeric-view setting. Both new dial circles fit their radius to the measured outside labels; the exact same radius must drive the arcs, ticks, needle, and precise-arc readout. Their 12sp tick values are selected from actual `GaugeType.tickCount` positions with endpoints and a central configured tick retained; a readable non-overlapping subset is shown, and major marks stay on configured tick positions. The drawing canvas can use up to 14dp of the card's existing horizontal padding for scale labels. Precise-arc readout bounds stay inside the blue arc with 8dp clearance, and the blue inner arc remains 3dp from the outer range band. Thin-needle readout lives in a natural footer below the face. The shared 150dp minimum grid cell (scaled up with accessibility font size) keeps the precise-arc readout legible; the measured window width alone determines the number of cells.

## Thin-needle endpoints stay clear of major ticks

The rounded needle tip stops at least 2dp before major tick marks. Cap its length at `radius - 14dp` as well as 80% of the dial radius; the extra clearance accounts for the tick's inner edge and the needle's round cap.

## Dial motion animates normalized progress while readings stay immediate

All six dial styles share the spring in `ui/compose/GaugeProgress.kt`; numeric readouts, units, and accessibility descriptions continue to use the latest raw reading immediately. Sensors owns the animation lifecycle: the first valid reading after composition or reconnect appears at its target without sweeping from zero, while missing or non-finite data removes the pointer/progress immediately and disposes that animation state. A later reading therefore snaps directly to its current target. Read animated state from the Canvas draw callback, not from card layout, to avoid recomposing and remeasuring the card at animation frame rate. Numeric-only cards do not animate dial progress.

## All dial styles share the configured gauge scale

`GaugeScale` is derived from `GaugeType` and supplies inclusive configured ticks, range normalization, sections, angles, and shared tick-label text to all dial renderers. Renderer-specific label selection only controls which configured values fit; it must not invent scale positions. Keep PreciseArc ticks within the outer 5dp range band so they cannot close the 3dp gap to the blue inner arc; ThinNeedle marks keep their inner endpoint at `radius - 10dp` to preserve needle-tip clearance.

## Readout strings already carry the sensor's required precision

`GaugeItem.value` is formatted by the injected `SensorPresentationCatalog`; parsing it in a card is only for finite-value validation and needle positioning. Display the original valid string instead of formatting it again, or small knock voltages, injector pulse widths, and other two- or three-decimal readings lose information. Tick-label formatting remains independent from readout precision and belongs to the `GaugeScale` instance.

## Reordering uses the slots captured at drag start

Each grid snapshots its measured bounds and base order on drag start. Preview targets are relative to those fixed slots, including partial rows. A pending drop keeps its visual order until storage confirms it, while new readings and membership changes are reconciled against that order; cancellation must not discard an earlier pending order.

## The dial renderer keeps no per-gauge state

The injected renderer receives scale, density, theme colors, and geometry explicitly. Measurement is remembered by the card with width, density, configuration, and timing mode keys, while animated progress is read inside the Canvas draw callback. Sharing the renderer must not share animation or retain stale measurement inputs between cards.

## Graph cards share the gauge grid order

Persist graph cards beside gauge cards in the same ordered Room list. Their stable UI identity includes both card kind and sensor type because one gauge and one graph may show the same sensor. Keep indicators in their separate lower grid. Chart snapshots retain raw packets until the UI projection so adding, removing, or moving a graph does not reset the traces already being collected.

## Live monitoring and log playback edit the same card configuration

Both routes use `SensorCardEditor` with the same Room repository. Treat gauge/card identity, ordering, and numeric view as one configuration shared across routes. Live monitoring supplies chart availability from its connection, while playback supplies its own chart end time and current readouts. Neither source should signal the other's lifecycle.

## Opening the add menu removes the card popup immediately

A card dropdown lives in a separate popup window above the in-screen add buttons. Remove it from composition when the add menu opens. Letting it animate closed would leave its window over the newly expanded buttons during the exit transition. The small add buttons reserve 48dp of clickable layout around each 40dp surface, including the transparent space that used to separate the buttons.

## Size the add menu against the sensor viewport

The log player can leave a short viewport even in a wide window. Three 48 dp actions, the 56 dp FAB and both 16 dp margins need 232 dp along the expansion axis. Expand horizontally in short grids when that width is available, keeping the FAB anchored at the bottom end.

## The add menu takes Back before the fullscreen player

Register the menu handler inside the shared grid, after the player’s fullscreen handler, and enable it only while expanded. Compose dispatches Back to the last enabled handler. The first press should leave fullscreen playback intact when it collapses the menu.

## A custom title belongs to a configured card

Live readings and log playback share the same names. Keep the original localized title in the rename field label and the add picker. Clearing the field restores localization on save. Deleting and re-adding a card drops its name. Keep the card kind in the dialog key because a gauge and its chart can use the same sensor.
