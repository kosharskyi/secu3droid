## A retained player entry has one local file and one playback clock

The logs list opens a regular child destination using the encoded basename of the selected file. The session resolves it under the private logs directory. Pop the player to return to the retained list entry. The player pauses its clock when the entry leaves RESUMED and keeps the user's play or pause choice and position across a change in window size.

## Resuming an autopaused record starts checking at the following record

Playback checks the records traversed between display updates in file order. Resuming excludes the current record so consecutive marks or Check Engine flags remain inspectable, including consecutive records with identical timestamps. Manual seek previews the selected time and single steps leave playback paused.

## The chart window follows the playback position through gaps and seeks

Load up to 4,096 records from the previous 10 seconds bounded by the displayed record index. Anchoring the chart at the player position makes older readings scroll through a timestamp gap. A seek or backward step rebuilds the chart from file data, and excludes records that follow the selected record even when their timestamps match.
