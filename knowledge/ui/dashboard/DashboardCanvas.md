## A padded group uses the same coordinate frame for drawing and editing

The live dashboard and preview use the whole window. Fit the editor to the same aspect ratio inside system bars and cutouts. Keep drawing, hit testing, and overlays in this one fitted frame. A letterboxed activity can already exclude both bars. Project saved bounds independently onto window width and height. Fit round dials using their shorter side and scale reference typography against the aspect-ratio fit, so an unusually wide window keeps dials round and legible. Child bounds are fractions of the group’s padded content bounds; use `DashboardElement.contentBounds()` for rendering, hit testing, and ungrouping.

## Edge drags snap the moving edge within the parent frame

Keep the opposite edge in place even when it is off the grid. Apply snapping in the canvas, where an edge drag and an element move can use different coordinates. The editor state receives the resulting bounds without snapping the origin a second time.

## Alignment guides use the unsnapped drag position

Match corresponding edges and centers of visible siblings and the local parent frame. During resize only the dragged edges can match a guide. Measure proximity in display units so a small group's guide feels like a top-level guide. A match takes priority over the grid on its axis. Drop the guide as soon as the pointer leaves the tolerance, even if the grid still rounds to the same position.

## Arrangement previews retain outlines with gestures disabled

The editor renders the candidate layout with an overlay and no selection callback. Use the original draft for every candidate so switching tools cannot accumulate edits. Android Back and panel dismissal must discard the candidate without changing history.

## Apply the cutout once to the corner control

Place the live gear 12 dp inside the display cutout. The editor frame already excludes the cutout, so use the same 12 dp position within that frame for the collapsed control and its reserved area. A top gesture inset can be deeper in immersive mode, so using it as padding would move the control down. Its 40 dp surface has a 48 dp touch target. Only this footprint is reserved during a drag. The expanded toolbar overlays the same full-window canvas and can be collapsed to reach elements underneath it. Leave room above the expanded row for Android's centered window handle, which can persist even in a short landscape window.

## Position the inspector from the projected selection only when the selection changes

Use the same absolute bounds as the selection outline. A child's saved X coordinate is relative to its group and can be unrelated to its position after packing. Keep the chosen side while dragging across the center. Render the inspector beside the gesture target in the same fitted frame so touches on the panel cannot move an underlying layer. Apply keyboard insets only to the inspector and keep the focused field in the same scroll container when hiding its header. On Android 15 a letterboxed activity can shrink with adjustResize even when drawing edge to edge. Use adjustNothing during editing on API 30+ and restore the original mode on exit. Older Android versions need adjustResize for IME inset delivery.

## Slider drags share the canvas undo transaction

Start the transform on the first slider change and end it on release or disposal. The intermediate values still pass through `change`. Recording those values separately would fill the bounded undo history during a single drag. Leaving a tab during a drag must also close the transaction so later changes get their own undo entries.

## Keep source selection outside the layout until the user picks a result

Adding a placeholder and then changing its source would leave a placeholder after Undo. The catalog's group tile creates a complete readout through `addReadout`. The Layers command groups an existing selection and must stay separate.

## Search by the displayed sensor's abbreviation

The historical `IAC_VALVE` enum reads the throttle position and `CHOKE_POSITION` supplies the idle air control reading. Match TPS and IAC to the displayed sensors. Renaming those enum constants would break saved layouts.

## The catalog dialog has its own window

Clear the inspector's focus before interacting with the dialog. Clearing focus inside the dialog alone can reopen the keyboard on return. Respect the dialog window's own safe drawing insets, including the keyboard. Keep the field in place when hiding the dialog header so that input focus survives the inset change.

## Preview data and read-only interaction are independent

Both editing and full-screen preview supply a simulated condition. Passing a null condition switches the canvas to telemetry. Disable both selection and element editing callbacks and turn off the grid for read-only preview. Keep the selection in the draft, including layers hidden by a change of condition. Undo and redo restore just the layout and selection, preserving the current viewing options.

## The visibility preview must keep every layer accessible

In a group with sequential arrangement, compute the visible child bounds once for drawing and hit testing. A hidden child leaves the sequence and stays editable through Layers. A tap uses the visible child’s projected bounds. A drag starting on a packed child moves the group. Review and change sibling order through Layers. Free-positioned elements retain their outlines in the editor when hidden.

## A selection callback can be active while canvas transforms are disabled

During multiple selection the canvas accepts taps and draws selection outlines. A null transform callback must suppress drag and pinch gestures before they can change the selection or open a history transaction.

## A missing sensor reading never draws an active gauge

The dial keeps its track and ticks but hides any arc or pointer when the input is missing. A legitimate zero uses the normal readout and drawing path. Use `SensorPresentationCatalog` for units, precision, range sections and the shared injection timing preference.

## The Dashboard theme choice is temporary and route-local

The saved layout colors belong to the document. Dashboard Settings writes the optional light/dark override to the live Dashboard entry's saved state. The editor must read that same entry even when editing an inactive design. In the gallery, only design previews use the warm light palette. The controls use the session’s ordinary Material theme. A new Dashboard entry inherits the application theme.

## Keep factory warnings below the Android window handle

Android can show a system window handle above the immersed canvas. The factory preset leaves a top margin for the handle and fits the sequenced indicators to the left of the gear on compact landscape. The margin is part of the factory positions, so the entire canvas remains available for user layouts.


## Built-in warning vectors keep their saved layout proportions

Saved icon layers fit the drawable's intrinsic aspect ratio inside the element bounds. Preserve the built-in aspect ratios when revising the paths. Layouts with tint disabled also use the drawable's own colors: the engine, fan, fuel and oil render white, and the lock renders black.

## Reset key dispatch belongs to the resumed dashboard window

An assigned key can replace normal volume controls. Keep interception scoped to the focused live dashboard, including a matching down and up on the same device. The trip destination captures keys only while listening on its settings tab. An adjacent pager page can remain composed during a swipe, so leaving that tab must cancel listening. Android or the head unit may consume steering wheel events before they reach either window.

## A numeric layer can tint its card only when the group has one reading

Sibling icons have no source binding. Exclude conditional icons and images with tint disabled from the numeric highlight. If grouping changes leave an icon-only rule without a suitable icon, show the alert on the number instead. Keep the original Fuel and Oil assets for saved documents. New cards use the separate FuelLevel and OilPressure outlines.

## Dial limits replace sensor zones only on Dashboard

With limits, split the visible scale at thresholds in displayed units. Match the start of each interval because low limits are exclusive and high limits inclusive. Match the actual reading separately from clamped or animated progress, even when it lies outside the scale. The numeric highlight switches control text, icon and background independently of the dial. Without limits, use the original sensor zones.

## Sport keeps the earlier segments in their own zones

The leading filled segment can straddle a threshold. Use the actual reading's color there when limits exist. An explicit or inherited foreground supplies the normal color and replaces the whole Sport palette only when limits are absent.

## Select a free group's child on tap release

A second tap on the selected group targets its frontmost visible child in the padded frame. Keep the original hit for a drag, pinch or long press so the group remains editable even when children cover its entire area. Multi-selection still targets the group.

## Dashboard needle dials reserve no footer height

Classic and Thin Needle share the sensor renderer, but only sensor cards reserve space below the face. On Dashboard the unit caption overlays the lower sector and owns the RPM multiplier, so the renderer must skip its separate multiplier. Keep the exact reading in the dial’s accessibility state without scaling it by the label multiplier. The saved numeric font size takes effect again when switching back to a digital style.

## Bar and graph names stay available to screen readers

Use a separate Caption layer for a visible sensor name. Keep the name in the reading's accessibility description even when there is no Caption. Existing layouts may still carry a label font size on bars and graphs. It must not reserve space above the plot.

## Demo graphs use the original scale as their data source

Convert the sample path fractions to values on the default scale before plotting on the selected range. Generating samples from the edited range would make a range change invisible in preview. The style picker must also resolve the full source because trip fuel and total fuel have different maxima.

## Only explicit scale edits apply alpha to the entire scale

Older foreground and state colors tinted the fill or graph line, with independent opacity for ticks and track. Keep those semantics for old layouts and state overrides. A state override takes precedence on both parts. Numeric alerts take precedence over the reading color alone, even if the user made the reading transparent.

## Universal output foregrounds apply to the active state

A layer or group foreground would otherwise hide ECU transitions. For UNIV_OUT1 through UNIV_OUT6 text indicators, use that color only while active, defaulting to success green. Explicit per-state colors still win in every state, including unavailable. The editor simulates the selected state, so verify transitions with live telemetry and no preview override.

## Averaging moves the pointer while rounding only changes digits

Use the current unfiltered reading in display units for threshold colors, including the group and the dial's active segment. Use the processed reading for progress and round only before formatting the text. A highlighted value can therefore still read below a threshold during a fast transition.

## A bound indicator paints one surface even with a translucent state color

Resolve the state background before painting the element so transparency reveals the parent directly. Other layer kinds share the same appearance model but ignore its state background. Keep foreground resolution independent so automatic universal output colors still follow telemetry.

## Import previews must not fall back to local icons

An empty preview map means images are still decoding. Only a null map allows reading the private PNG directory. Reuse each decoded image across repeated layers and limit the whole preview to about four million pixels.

## Rotate only the bar plot and fit icons after rotation

The bar's positive axis points right before rotation. Rotate it counterclockwise for bottom-up fill and right-side ticks, reflecting only its length for reverse fill. The reading stays in the original frame. For a quarter-turn icon, fit and align its swapped dimensions in the padded frame before drawing. Rotating the whole layer clips rectangular PNGs and moves the alignment to the wrong edge.

## The default solid bar anchors the thickness slider

With both ticks and a marker, 32% must reproduce the old shorter-side cap and offset. Interpolate around that anchor rather than switching formulas only at 32%. The diamond style instead insets the entire axis by the diamond radius. Its ticks and colored intervals must use that same axis.

## Match the leading segment against the unfiltered reading

Use the processed interval for segment intersections and skip empty intervals, including a zero crossing in the middle of a segment. Earlier segments use their midpoint's band. Only the segment at the moving end uses the current raw alert. Apply explicit scale opacity once to threshold colors, including the leading segment. When hiding the reading move its accessibility description to the plot container.

## The peak return clock uses the packet time base

Compare deadlines with monotonic nanoTime converted to milliseconds. Compose frame callbacks wake the shared clock during the return but their timestamps may use a different origin in tests. Read the clock during drawing so returning markers do not recompose the dashboard. Editor and gallery previews have fixed markers without live deadlines.

## Project Sparkline samples in display units before grouping by pixel

Auto bounds use the displayed samples before numeric rounding, including the injection timing convention. Group each finite run independently so a missing point cannot be bridged. Derive histogram columns from elapsed time directly. Truncating floating-point positions after horizontal projection can merge adjacent 100 ms samples and leave holes in a wide plot.

## DSEG dots and inactive segments share the digit origin

Both bundled DSEG faces place the zero-advance decimal point on the preceding digit’s right edge. Keep tracking out of that gap. The complete segment mask is `8` in Digital 7 and `~` in Digital 14, where `8` omits the diagonal strokes. Never send the missing-value dash or unit suffix through this font. Accessibility descriptions use the original formatted reading without decorative padding.

## A confirmed alert and a static scale zone can disagree

Use the confirmed band for the readout, card, eligible icon and leading segment whenever advanced options are present. Keep the scale zones based on instantaneous thresholds. Only the chosen highlight targets blink or pulse. The shared clock should sleep between blink edges and stop for invisible layers, hidden parents and inactive pages. Preview samples stay static.
