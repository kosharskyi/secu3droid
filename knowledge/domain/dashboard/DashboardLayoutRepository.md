## The first layout read preserves legacy gauges without writing to preferences

Until `dashboard_layout_v1` exists, derive the two factory dials from the old `dashboard_left_gauge`, `dashboard_right_gauge` and `dashboard_gauge_style` values in the same preferences snapshot. An explicitly saved empty layout takes precedence over those keys. Keep enum names stable across release builds because the document stores the names.

## Diagnostic signals are opt-in on the Dashboard

The factory preset is a driving display. An ECU status can be useful during setup without qualifying for the preset. In particular, the throttle switch reports the ECU's interpretation of pedal input, and nonzero knock retard reports an automatic correction. Keep diagnostic bindings available in the editor and preserve them in explicitly saved layouts.

## Remove private PNGs only after resolving the saved layout

An imported image has a local UUID so it survives permission loss or removal of the source document. Copies of a layer share that UUID. Prune unused files after the preferences write succeeds or before opening the next editor draft. Existing drafts and their undo history can still need any image imported during editing. There is one editor destination at a time.

## Optional appearance settings must decode from earlier documents

A missing `showDialTitle` shows the title. Missing `themeSurface` and `shortCaption` keep the existing transparent surface and full caption. Keep these persisted fields nullable because Gson reads earlier elements without calling the Kotlin constructor. Factory reset creates editable groups and layers with the new style values.

## A packed group stores the order and original bounds of its children

A missing `packVisibleChildren` keeps a group in free positioning. Packed groups use sibling order and child dimensions, preserving the stored positions so switching packing off recovers the original free layout. Runtime projections use the current state and stay out of storage. When extra rows exceed the available height, the projection scales their heights and typography together to keep them inside the group. When ungrouping, visible children take their positions from the current preview and hidden children use their stored positions.
