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

## The duration selector occupies the first gallery row

Keep the selector inside the grid so short windows can scroll it away. The last design is at grid index `gallery.size` because of this full-span row. The optional add tile follows the designs.
