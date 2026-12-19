## About uses a flat version of the launcher artwork

Compose's `painterResource` loads a vector drawable for About. The system launcher uses the adaptive mipmap, with the same S mark in both the foreground and the monochrome layer. Keep the flat vector and adaptive foreground aligned when editing the mark.

## Compare scroll offsets across Activity recreation

On the Android 15 tablet emulator, the top of the About viewport and the source link both moved by 36 dp in Compose root coordinates after recreation. Screenshots showed identical viewport pixels and the vertical scroll offset was unchanged. Compare the current destination’s vertical scroll semantics and check row visibility separately. Scrolling to the source link alone can leave the offset at zero on a tall display.
