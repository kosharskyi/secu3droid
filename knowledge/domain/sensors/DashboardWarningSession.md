## Capture each Check Engine bit before display sampling

The ECU accumulates events in the live sensor error word and clears the transfer buffer after sending. A later sensor packet can have the bit clear before the next 100 ms gauge update. Observe every sensor packet while connected and hold each bit independently for 500 ms from its last occurrence, including when packets stop. The immobilizer flag is current ECU state and follows the latest packet. A disconnect or leaving Dashboard clears the mask and immobilizer immediately.

## Request sensor packets after subscribing to the selected transport

Dashboard requests sensor mode from the subscription callback, including when a new connection attempt becomes ready while Dashboard is open. The first response may contain the only report of a brief pressure error.
