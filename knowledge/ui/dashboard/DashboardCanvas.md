## A padded group uses the same coordinate frame for drawing and editing

The whole window is the coordinate frame in both routes. Project saved bounds independently onto window width and height. Fit round dials using their shorter side and scale reference typography against the aspect-ratio fit, so an unusually wide window keeps dials round and legible. Child bounds are fractions of the group’s padded content bounds; use `DashboardElement.contentBounds()` for rendering, hit testing, and ungrouping.

## Edge drags snap the moving edge within the parent frame

Keep the opposite edge in place even when it is off the grid. Apply snapping in the canvas, where an edge drag and an element move can use different coordinates. The editor state receives the resulting bounds without snapping the origin a second time.

## Alignment guides use the unsnapped drag position

Match corresponding edges and centers of visible siblings in the same parent frame. Measure proximity in display units so a small group's guide feels like a top-level guide. A match takes priority over the grid on its axis. Drop the guide as soon as the pointer leaves the tolerance, even if the grid still rounds to the same position.

## The controls use the same screen corner on both routes

Place the gear 12 dp from the top-right corner, adding display cutout insets. A top gesture inset can be deeper in immersive mode, so using it as padding would move the gear down. Its 40 dp surface has a 48 dp touch target. The editor menu expands downward. Transient bars, expanded actions and element dialogs stay above the canvas, so their bounds never change the projection. A drag wholly into the gear’s footprint keeps the last accessible position.

## The visibility preview must keep every layer accessible

In a group with sequential arrangement, compute the visible child bounds once for drawing and hit testing. A hidden child leaves the sequence and stays editable through Layers. A tap uses the visible child’s projected bounds. A drag starting on a packed child moves the group. Review and change sibling order through Layers. Free-positioned elements retain their outlines in the editor when hidden.

## A missing sensor reading never draws an active gauge

The dial keeps its track and ticks but hides any arc or pointer when the input is missing. A legitimate zero uses the normal readout and drawing path. Use `SensorPresentationCatalog` for units, precision, range sections and the shared injection timing preference.

## The Dashboard theme choice is temporary and route-local

The saved layout colors belong to the document. Dashboard Settings writes the optional light/dark override to the live Dashboard entry's saved state, so returning from settings or the editor preserves it. A new Dashboard entry inherits the application theme. Dashboard and its settings layer the warm palette over the resolved light theme locally.

## Keep factory warnings below the Android window handle

Android can show a system window handle above the immersed canvas. The factory preset leaves a top margin for the handle and fits the sequenced indicators to the left of the gear on compact landscape. The margin is part of the factory positions, so the entire canvas remains available for user layouts.
