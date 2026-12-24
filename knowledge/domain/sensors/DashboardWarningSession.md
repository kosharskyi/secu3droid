## Capture each Check Engine bit before display sampling

The ECU accumulates events in the live sensor error word and clears the transfer buffer after sending. A later sensor packet can have the bit clear before the next 100 ms gauge update. Observe every sensor packet while connected and hold each bit independently from its last occurrence, including when packets stop. The immobilizer flag is current ECU state and follows the latest packet. A disconnect or leaving Dashboard clears the mask and immobilizer immediately.

## Capture the duration once per packet without restarting sensor mode

Do not wait for DataStore to start the ECU stream. Use a provisional 3 seconds until the first successful read and keep the last known duration on retries. A preference change only affects subsequent reports. Restarting packet collection would send another mode request and discard pending deadlines. Bit 20 starts two independent holds from the same packet. The built-in oil warning expires after 500 ms even when a custom oil message stays active for 30 seconds.

## Request sensor packets after subscribing to the selected transport

Dashboard requests sensor mode from the subscription callback, including when a new connection attempt becomes ready while Dashboard is open. The first response may contain the only report of a brief pressure error.
