## Logging preferences still come from the shared settings snapshot

The editor waits for the first successful snapshot. Format changes apply when the logger opens its next file. Hiding Start and marks on Sensors keeps Stop available for the open file and does not affect the connection manager's automatic recording preference.

## The delimiter choice stays open while its write is pending

Close the choice on a successful write or when the user dismisses it. Report a failed write through the existing preference storage message.

## A missing picker URI and an explicit reset have different meanings

Only the reset action can pass null to the folder change operation. Canceled results and successful results without a URI leave the previous tree intact. A non-null, malformed URI must still offer reset. Only an absent preference selects Downloads/Secu3.

## Folder availability can change without a new preference snapshot

Refresh on resume and after selection, including a repeated selection of the same tree. Ignore the previous check when the tree changes. Disconnected storage may return, so retain the selected URI and never silently redirect exports.

## S3L leaves CSV preferences intact

Only the format flag changes. Keep showing the saved header and delimiter while disabled, and dismiss an open delimiter picker when an external settings update selects S3L so returning to CSV cannot reopen it.

## Stop sending Back as soon as Settings resumes

DocumentsUI can retain the previous folder, so dismissing the picker can require several Back events. Its accessibility window can outlive the Activity transition. Check the resumed lifecycle before sending another Back to avoid leaving Settings, then scroll the export row into view before asserting its visibility.

## The toolbar reset leaves the export grant alone

Only the folder action may release the persisted permission. A recording reset also clears inactive CSV choices and lets the connection manager apply automatic recording policy without issuing a manual stop.

## Test the title with the reset action present

At 380 dp the Ukrainian title fits without the trailing button but truncates with it. A text semantics assertion alone still sees the full string, so check the rendered text layout for ellipsis.
