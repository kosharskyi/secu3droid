## About uses a flat version of the launcher artwork

Compose's `painterResource` loads a vector drawable for About. The system launcher uses the adaptive mipmap, with the same S mark in both the foreground and the monochrome layer. Keep the flat vector and adaptive foreground aligned when editing the mark.

## Compare scroll offsets across Activity recreation

On the Android 15 tablet emulator, the top of the About viewport and the source link both moved by 36 dp in Compose root coordinates after recreation. Screenshots showed identical viewport pixels and the vertical scroll offset was unchanged. Compare the current destination’s vertical scroll semantics and check row visibility separately. Scrolling to the source link alone can leave the offset at zero on a tall display.

## Returning from a browser can temporarily reduce the maximum scroll offset

On the Android 15 tablet emulator, the top inset briefly shrank from 72 to 48 px before the About window regained focus. The larger viewport clamped a bottom offset of 42 px to 18 px. Restoring the inset did not restore the scroll position. Keep the previous offset across focus loss and let ScrollState clamp it to the available range on return.

## Link launch failures belong to the About route

The system can reject an ACTION_VIEW request even for a valid web address. Keep the implicit intent so Android can choose a browser or another handler. Report missing handlers and security restrictions through the About message scope so a queued error cannot follow the user to another screen.

## Restore license scroll positions after content loads

Keep the scroll container out of composition until local documents are available. Measuring an empty reader during restoration can clamp the saved offset. The detail route takes only a stable catalog ID and uses the route pattern as the scope for external-link errors, including after recreation.
