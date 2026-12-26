## Sensor pages and tabs use different horizontal window insets

The tab strip spans the width protected by horizontal system bars, while the pager page also receives horizontal safe-drawing insets for display cutouts. Consume the Scaffold padding before applying safe-drawing insets to the pager so only the cutout difference is added; otherwise landscape pages get double padding. Keep vertical safe-drawing insets on the Scaffold. The logger FAB slot adds only `safeDrawing.exclude(systemBars)` horizontally because Scaffold already positions it clear of navigation bars.

## Logging controls depend on visibility and whether a file is open

The visibility preference applies only to Start and marks. Stop doubles as the recording indicator on both tabs and stays available for any open file, even if the user hides the controls mid-recording. Its visibility follows the logger state independently of the automatic recording preference.
