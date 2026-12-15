## The layer tree uses two display orders

The first row of a free-positioned sibling list is the frontmost element, drawn last. Packed children use the document order, including hidden entries. Resolve arrow and drag destinations in the displayed order and send the two IDs to the editor. Reversing the direction again in the domain would move a layer the wrong way.

## Drag positions include the list scroll offset

Every row occupies the same measured height including spacing. Hit testing and the floating row use that height and the current scroll offset, so holding the handle at an edge can move the destination under a stationary finger. Keep the rows in their original slots during the gesture and commit only on release. Cancellation must leave the layout and undo history untouched.
