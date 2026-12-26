## The Bluetooth picker expands before its list scrolls

Below 480 dp of window height, open fully expanded so the pairing instructions and settings action are reachable without first dragging a nearly empty sheet. Keep the outer `ModalBottomSheet` at full window constraints and make its inner content fill the available height. With `skipPartiallyExpanded = false`, Material3 can then create stable half-height and expanded anchors independent of the number of paired devices. Its native nested scroll consumes upward gestures to expand the sheet first; once fully expanded, further gestures scroll the weighted lazy list. Constraining the outer modifier before `draggableAnchors` changes the anchor reference height and can pin the sheet to the top. The outer modifier's test tag reports pre-offset bounds, so use visible content bounds when asserting the rendered anchor. Keep Material3's default safe-drawing insets; extra bottom padding or a spacer creates a second gap. Stable MAC keys preserve row identity, but do not prevent a content-sized sheet from changing its height and moving every row.

## Offer app settings only after an explicit permission denial

Android can return false from shouldShowRequestPermissionRationale before the first prompt. Only use that answer to suggest settings for a permission explicitly denied in the current callback and still missing. An empty result ends the attempt. Returning from app settings has no permission result, so recheck the current connection permissions and never reopen the settings dialog automatically.

## Both switch positions represent an active transport

Material3 shrinks an unchecked thumb when its content measures zero. Reserve the icon size even without an icon so the USB thumb matches BT. The switch reports the transport name to accessibility services because its Boolean value only indicates the thumb position.
