## A playback snapshot ends at the file size captured when it opens

The logger can append while playback reads. Ignore a final CSV line without a newline and any S3L bytes short of a 252-byte record. Cap indexed reads at the same original size. The playback index holds file offsets and a summary of event types per page. Seek, stepping, chart history, and autopause use the actual records.

## The CSV delimiter can also be part of a timestamp or signed value

The current writer can select colon, plus or minus as the delimiter. Identify the full timestamp before looking for the first separator, and consume signed values before looking for the next separator. Current field order is derived from the writer's header even if the file omits it.

## Playback unwraps midnight before indexing

Logs carry a time of day with no date. A backward jump of more than 12 hours is treated as crossing midnight. Smaller backward jumps add zero elapsed time so seeking still has a monotonic index. With duplicate timestamps, time-based seeking lands on the last sample at that timestamp. Stepping and autopause address individual record indices so each marked record remains reachable.

## Disabled intake air temperature has a numeric sentinel in both formats

The logger encodes unavailable IAT as `999.99`. Playback exposes that value as unavailable so it does not appear as a temperature or distort the graph.

## A Check Engine event comes from the recorded lamp state

CSV stores the lamp in `CE` and the user marks in `LogMarks`. S3L stores the lamp in bit 5 of the flag word at byte 34, and the three marks in bits 0–2 at byte 244. A stored error code can outlive the active lamp, so it does not trigger the Check Engine timeline or autopause. Preserve both the light and user mark when they share a record. Timeline bins can coalesce nearby markers of the same type. Playback still searches exact records.

## Recorded fuel flow preserves the distinction between the two consumption units

Both formats have a recorded distance-based consumption and flow frequency, but no separate L/h value. Use the saved L/100 km field directly. For the L/h card and chart, convert the recorded frequency using the current pulses-per-litre setting, as the desktop player does.
