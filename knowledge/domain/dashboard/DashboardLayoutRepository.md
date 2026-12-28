## The main design keeps the existing layout key

The catalog defaults to the main design when `dashboard_designs_v1` is absent. The main design uses `dashboard_layout_v1`. Only a missing main document selects the factory layout. An explicitly saved empty layout remains empty. Keep enum names stable across release builds because the documents store the names.

## Renaming the main design must preserve its special ID

Only the default ID may have a missing name, which asks the UI for the localized main label. After a rename it has a normal user-entered name but still uses the original layout key and factory fallback.

## Deleting the active design selects a readable replacement atomically

Remove the document and update the catalog in the same transaction. With pages enabled, search forward through selected designs, then backward, then in gallery order. Skip corrupt replacements and abort if none can be opened. Remove the deleted ID from the page order in the same transaction. The stored catalog remains authoritative when the main design is removed. Keep the confirmation open until the settings ViewModel observes the new gallery so the previous list cannot offer another deletion.

## Gallery reads must never prune icons

The settings entry can remain alive under an editor with unsaved PNGs. Read previews from one preferences snapshot without calling `loadForEditing`. A null preview marks an unreadable document. An empty layout is a valid design that can be copied and activated.

## The editor writes the ID from its route

Persist the catalog and a newly created document in one DataStore transaction. The live Dashboard reads the active ID and document from the same snapshot. Editor saves must target the ID in the destination arguments so edits to an inactive design keep the current selection intact.

## Diagnostic signals are opt-in on the Dashboard

The factory preset is a driving display. An ECU status can be useful during setup without qualifying for the preset. In particular, the throttle switch reports the ECU's interpretation of pedal input, and nonzero knock retard reports an automatic correction. Keep diagnostic bindings available in the editor and preserve them in explicitly saved layouts.

## Remove private PNGs only after resolving all saved designs

An imported image has a local UUID so it survives permission loss or removal of the source document. Copies of a layer share that UUID. Prune unused files after the preferences write succeeds or before opening the next editor draft. Resolve references across all designs, including inactive ones. If a document fails to decode, keep the files until its contents can be resolved. Existing drafts and their undo history can still need any image imported during editing. There is one editor destination at a time.

## Optional appearance settings must decode from earlier documents

A missing `showDialTitle` shows the title. Missing `themeSurface` and `shortCaption` keep the existing transparent surface and full caption. Keep these persisted fields nullable because Gson reads earlier elements without calling the Kotlin constructor. Factory reset creates editable groups and layers with the new style values.

## A packed group stores the order and original bounds of its children

A missing `packVisibleChildren` keeps a group in free positioning. Packed groups use sibling order and child dimensions, preserving the stored positions so switching packing off recovers the original free layout. Runtime projections use the current state and stay out of storage. When extra rows exceed the available height, the projection scales their heights and typography together to keep them inside the group. When ungrouping, visible children take their positions from the current preview and hidden children use their stored positions.

## Template selection ends at creation

The template used for the preview supplies a complete layout in the existing design creation transaction. Persist only the ordinary editable document. A future template revision must leave previously created designs untouched. Creating one also leaves the current design active.

## Missing averaging intervals inherit legacy fuel settings only once

Gson leaves a missing boxed `averageMillis` null on a layer. Normalize this on decode to the old design interval for numeric fuel level layers and zero elsewhere. Explicit zero must be saved even when the reserve lamp still uses a nonzero `fuelAverageSeconds`. New layers start at zero.

## An archive UUID is local to one transfer

Never resolve an incoming icon ID against the device's private files. Multiple layers with the same archive ID share a single new file after confirmation. Hold the pruning mutex through the catalog commit and remove only the files created by this attempt if it fails. Cancellation after a successful DataStore write must not remove the new files.

## An identical design copy starts with independent peaks

Read the active design identity and layout from the same preferences snapshot. Comparing layouts alone drops a switch to an identical clone, while independent flows can transiently associate the old instruments with the new design.

## Page order refers to local catalog IDs

Older catalogs omit the page settings object entirely. Default to disabled without rewriting them. Page membership stays local across .s3dd import, export and duplication. Filter unreadable layouts from the live order without rewriting preferences or discarding their gallery entries. An active design outside the order can enter it from either end.
