## A gallery thumbnail must not expose live instrument semantics

Gallery cards use the same canvas as the running dashboard with a simulated condition. Suppress the canvas semantics so accessibility services announce the design and selection state without reading simulated sensor values. Keep Edit and the actions menu as separate touch targets.

## Keep the name field composed when the keyboard opens

In short landscape windows the keyboard can leave room for a single text field. Apply IME insets to the dialog window and hide the surrounding controls while typing. Recreating the field on the size change loses the keyboard focus.

## Only the open trip dialog subscribes to live readings in settings

The gallery and editor normally use simulated readings. The trip dialog shares the dashboard entry's ViewModel so that collecting fresh counters requests sensor mode only while the dialog is open and resumed. Collect reset feedback from the resumed destination to avoid duplicate notifications.

## Keep source selection independent of the name and scroll position

The add dialog stays open while its source changes. Initialize the name and grid position once per dialog, including when duplicating an existing design. Keeping the grid state outside the keyboard-dependent content preserves the scroll position when the keyboard temporarily hides the previews. Use the same filtered set of readable designs for copy cards and the initial copy index.
