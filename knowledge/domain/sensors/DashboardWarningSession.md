## Capture oil-pressure events before display sampling

The ECU buffers error bit 20 in its live sensor error word and clears the transfer buffer after sending. A later sensor packet can have the bit clear before the next 100 ms gauge update. Observe every sensor packet on the active connection attempt and keep the alert visible for 500 ms from the last occurrence, including when packets stop. The immobilizer flag is current ECU state and follows the latest packet. A disconnect or leaving Dashboard ends both warnings immediately.

## Request sensor packets after subscribing to the current attempt

Dashboard requests sensor mode from the subscription callback, including when a new connection attempt becomes ready while Dashboard is open. The first response may contain the only report of a brief pressure error.
