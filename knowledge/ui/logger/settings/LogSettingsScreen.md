## Logging preferences still come from the shared settings snapshot

The editor waits for the first successful snapshot. Format changes apply when the logger opens its next file. Hiding Start and marks on Sensors keeps Stop available for the open file and does not affect the connection manager's automatic recording preference.

## The delimiter choice stays open while its write is pending

Close the choice on a successful write or when the user dismisses it. Report a failed write through the existing preference storage message.

## The export picker delegates URI grants before saving the selection

Canceled results and results without a URI leave the saved destination intact. Save the directory after `FileHelper` accepts the result flags and URI.

## S3L leaves CSV preferences intact

Only the format flag changes. Keep showing the saved header and delimiter while disabled, and dismiss an open delimiter picker when an external settings update selects S3L so returning to CSV cannot reopen it.
