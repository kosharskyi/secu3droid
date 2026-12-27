## Preference rows continue to call the owning route

The shared settings rows are presentation-only. Toggle, selection, and retry actions must continue through the existing callbacks so preference persistence and route-owned dialogs remain the source of state. Keep resource-key test tags on actual checkbox controls and preserve appearance selection callbacks.

## Pending preference loading and failed writes must not imply stored defaults

The Settings and Sensors Settings routes wait for their first preference snapshot before exposing editable controls. Keep that readiness separate from the preference defaults owned by `UserPrefs`. Main Settings keeps its appearance dialog open until the write succeeds. The shared choice dialog only reports a selection and never decides when to close. Sensors Settings closes its choice dialog immediately after the selection callback, matching its existing behavior.

## Fuel consumption calibration is a persisted instrument preference

The pulse-per-litre value is stored in the same DataStore `Settings` snapshot as the other application preferences (default 16,000; inclusive range 1,000–32,000, matching Manager's `FFFConst`). Its numeric dialog stays open until the preference write succeeds; range parsing and writes belong to `UserPrefs`, while the route only forwards callbacks.

## Injection timing convention is selected in main Instruments settings

The single `injection_timing_mode` preference is owned by the main Settings > Instruments section. Sensors, Dashboard, and Fuel Injection parameter rows all read the same observed `UserPrefs.Settings` value. Keep Sensors Settings limited to its old-view toggle and gauge style; parameter editors must use the mode captured when the editor opens.

## Numeric settings drafts survive recreation but end with the editor

Connection retry and fuel-flow inputs use saveable Compose state so text, including invalid partial input, survives Activity recreation while that dialog remains open. The draft is not a preference and is written only through a valid confirmation. Dismissing the dialog drops it; reopening initializes from the current settings value. A failed preference write keeps the editor and its draft open.

## Analytics consent changes are applied by the collection owner

The Settings ViewModel forwards consent to `UsageAnalytics`, which closes the SDK before persisting revocation and prevents unrelated stale settings emissions from reopening collection during that write. The Settings row only presents the stored snapshot and forwards the toggle.

## The forum link follows the last page as the topic grows

The About link uses `start=2147483647` because phpBB resolves an offset beyond the number of posts to the last page. All locales use the same destination so the link continues to reach the latest page as replies are added.

## About keeps the Settings entry on the back stack

Pop the About destination to return to the existing Settings entry. It owns the saved scroll position across the round trip and Activity recreation.

## The overlay settings result does not report whether permission was granted

Read the current permission after returning from Android settings. First-time opt-in is only stored after a grant. Revoking the permission suspends a stored opt-in and leaves it visible so the user can turn it off or restore permission.

## Dashboard mode overrides the displayed auto-connect choice
 Direct auto-connect needs only a previously bonded, saved adapter. Dashboard mode displays the effective automatic choice and disables editing it until the mode is turned off.

## Trip calibration does not require a sensor subscription

Main Settings observes the saved factor independently of the ECU. Only the trip dialog can offer a live fill-in value. Never parse the rounded field back into the calculation until the user edits it. Keep the frozen volume and factor across recreation, including while storage reconnects.

## Overlay permission is shared but opt-in is per trigger

Keep the selected launch row across recreation while Android settings is open. Returning from the shared permission repair row must leave both choices untouched. Activity resume restores charger monitoring from the saved choice.

## Charger monitoring must not request notification permission

Android allows a foreground service to run without `POST_NOTIFICATIONS`. Keep the mandatory foreground notification in `AutoLaunchService`. Enabling charger launch must leave the connection notification permission prompt and its request history untouched.

## Keep the privacy warning for dormant lock-screen consent

When dashboard mode is off, keep the saved checkmark and show the warning alongside the prerequisite. Enabling dashboard mode can expose readings without another confirmation, independently of either automatic launch setting.

## Reset confirmation belongs to the navigation entry

Keep the pending action in the entry ViewModel and bind it only to long-lived owners. A recreated Activity can confirm the same choice without retaining the old Activity or repeating an in-flight edit. Failure keeps that choice available for retry. An explicit section reset also clears dormant choices that normal parent toggles preserve.

## Charger monitoring failure never changes the saved switch

An accepted power-launch preference can coexist with a failed service. Show retry only with the opt-in and overlay grant present. Repairing a missing grant takes precedence, and retry must not request notification access or simulate a charger event.
