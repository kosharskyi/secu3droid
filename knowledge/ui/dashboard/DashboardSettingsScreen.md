## A gallery thumbnail must not expose live instrument semantics

Gallery cards use the same canvas as the running dashboard with a simulated condition. Suppress the canvas semantics so accessibility services announce the design and selection state without reading simulated sensor values. Keep Edit and the actions menu as separate touch targets.

## Keep the name field composed when the keyboard opens

In short landscape windows the keyboard can leave room for a single text field. Apply safe drawing insets to the dialog window and remove the preview grid first. Keep the name and actions in one row when height is limited. Recreating the field on the size change loses the keyboard focus.

## Only the resumed trip destination subscribes to live readings in settings

The gallery and editor normally use simulated readings. The trip destination shares the dashboard entry's ViewModel. Collect fresh counters only while resumed so returning to the gallery releases sensor mode. Collect reset feedback from the resumed destination to avoid duplicate notifications.

## Keep source selection independent of the name and scroll position

The add dialog stays open while its source changes. Initialize the name and grid position once per dialog, including when duplicating an existing design. Keeping the grid state outside the keyboard-dependent content preserves the scroll position when the keyboard temporarily hides the previews. Use the same filtered set of readable designs for copy cards and the initial copy index.

## Send test keys to the window that owns the control

Android’s first-use immersive mode hint can own system input while Compose already reports the trip screen or editor menu as displayed. Device-wide injection then changes system volume or sends Back to the hint. Dispatch the down/up pair through the target node’s Android root view so the screen still routes keys through focus and the popup still handles Back before the editor.

## Keep gallery scroll state alive outside the preview branch

Full-screen preview temporarily removes the lazy grid. Keep its state composed and save only the preview ID so recreation resolves the current layout from the gallery. The grid contains only designs, so the appended design is at gallery.lastIndex.

## Keep the warm palette inside the preview

Use the session override on the gallery theme and let the nested DashboardTheme inherit it. The import dialog can also open without a gallery entry, so it inherits the app theme. Never use the simulated canvas as the activation target.

## Scale simulated gallery readings with the miniature

A large system font can truncate the tachometer value inside a reduced 16:9 preview. Normalize the font scale only inside the gallery miniature. Keep the user's text size on the surrounding controls and in full-screen preview.

## Check the emulator taskbar before diagnosing a missing navigation bar

On the API 35 tablet emulator, changing between phone and tablet display sizes can leave no navigationBars inset source even on the launcher after wm size reset. If the orientation test reports only the status bar, check dumpsys window on the launcher. Reboot the emulator if the navigation bar source is missing before repeating the test.

## Keep the page draft in the dialog state

The general settings dialog and the pages dialog replace one another. Keep the ordered IDs and gesture choices in a draft until Save, including during recreation or a write failure. The handle reorders selected IDs only. Its pointer handler survives option edits, so commit a drop against the latest draft.
