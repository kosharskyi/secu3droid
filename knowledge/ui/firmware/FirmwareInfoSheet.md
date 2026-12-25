## Display the complete firmware tag

The tag is the fixed-width 52-byte signature in FWINFO and can contain build suffixes that distinguish firmware releases. The sheet already scrolls, so do not cap the tag's line count or ellipsize its trailing bytes.

## The editor adds one flag to the existing sheet subset

The ECU and transfer sheets display their existing 27 flags. The editor includes ODDFIRE_ALGO after ATMEGA1284 and counts just the displayed enabled flags. A population count of FWINFO options would also include legacy and reserved bits. Key the list by the option word and the presentation so switching images or views cannot retain stale chips.

## Keep the sheet's width cap on the touch panel too

The firmware sheet is capped at 640dp and anchored to the bottom of the window. Its route-level empty click target must share that cap; if the target fills the window, taps beside the sheet are swallowed instead of dismissing the modal.

## Test Back in the firmware dialog’s own window

The navigation dialog has a separate Android window. Device-wide Back injection intermittently left the firmware route active even after five seconds of waiting. Dispatch one key down/up pair to the window containing the overlay. Verify that Home resumes and the overlay disappears, since Home stays composed underneath the dialog while STARTED.

For outside taps, measure both the overlay and the panel in the same root coordinates and convert the exposed area’s midpoint to overlay-local coordinates. A fixed corner tap cannot verify the side gutter on a wide display.

## Capability chips depend only on the selected options word

The connected ECU and an opened image use the same option bits and feature order. Never read the current connection to fill in a file with an unknown layout. A missing ECU packet means loading, while missing options in a selected image mean that its layout is unknown.
