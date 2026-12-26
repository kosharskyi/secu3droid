## FLASH checksum values describe the working image

The stored word can differ from the calculation after an ordinary edit or before a build is finalized. Show both numbers only in the details sheet. Saving and programming prepare a separate copy whose final checksum can differ from either value.

## Display the complete firmware tag

The tag is the fixed-width 52-byte signature in FWINFO and can contain build suffixes that distinguish firmware releases. The sheet already scrolls, so do not cap the tag's line count or ellipsize its trailing bytes.

## FLASH details include one additional flag

The connected ECU sheet displays its existing 27 flags. FLASH details include ODDFIRE_ALGO after ATMEGA1284 and count just the displayed enabled flags. A population count of FWINFO options would also include legacy and reserved bits. Key the list by the option word and the presentation so switching images or views cannot retain stale chips.

## Keep the sheet's width cap on the touch panel too

The firmware sheet is capped at 640dp and anchored to the bottom of the window. Its route-level empty click target must share that cap; if the target fills the window, taps beside the sheet are swallowed instead of dismissing the modal.

## Test Back in the firmware dialog’s own window

The navigation dialog has a separate Android window. Device-wide Back injection intermittently left the firmware route active even after five seconds of waiting. Dispatch one key down/up pair to the window containing the overlay. Verify that Home resumes and the overlay disappears, since Home stays composed underneath the dialog while STARTED.

For outside taps, measure both the overlay and the panel in the same root coordinates and convert the exposed area’s midpoint to overlay-local coordinates. A fixed corner tap cannot verify the side gutter on a wide display.
