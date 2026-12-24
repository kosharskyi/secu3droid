## Successful release responses consume the day's check

Use the response date even if a request crosses midnight. A malformed tag consumes the daily check but preserves a valid cached release. An equal or older version clears it. A request failure changes neither value. Keep the date and replacement JSON in one DataStore edit, outside network error handling, so storage errors reach the existing error message. Serialize checks across Home entries.

## A skipped check does not mean the installed version is current

Revalidate cached tags against the installed version before the daily gate and when reading the flow. A restored details entry can subscribe before Home runs. A legacy timestamp without JSON still suppresses requests for the rest of that day. Downloading the APK never marks the app as updated.
