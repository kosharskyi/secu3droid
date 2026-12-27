## The boot and charger broadcasts need different lifetimes

Android delivers `BOOT_COMPLETED` to a manifest receiver after the first unlock. For apps targeting API 26 or later, `ACTION_POWER_CONNECTED` needs a runtime receiver. While opted in, a foreground service keeps that receiver available when the activity is gone. Android 10 and later also require a background activity launch exemption for this flow, which comes from the user-granted `SYSTEM_ALERT_WINDOW` permission.

## Write opt-out before allowing the foreground service to stop itself

Stopping a pending foreground service directly can race its required foreground promotion. The service observes the stored opt-out and stops after calling `startForeground`. Both launch events reread the stored preference and launch permission so a queued broadcast cannot reopen the app after opt-out or revocation.

## The app can resume with permission restored outside Settings

Revoking overlay access stops the service. When the activity resumes, the controller checks the live grant and the stored opt-in to recover monitoring, including when the user restored the grant directly in Android settings. This recovery starts monitoring without treating the activity resume as a charger event.

## Launch events and automatic connection are independent

A foreground start can connect to the saved bonded MAC without overlay permission. Boot and charger launch still require the launch opt-in and permission. Only a charger event with background work and auto-connect enabled can start Bluetooth in the background. Otherwise the visible connection entry handles transport admission. Missing adapters never suppress the launch.

## Boot and charger wakes share a single-use token

The exported Activity cannot trust the OPEN_APP action or a caller-supplied trigger. Only the controller knows which opt-in issued the latest process-local token. Consume the token before rechecking that opt-in and overlay access so restoring a permission cannot replay an old wake. Boot can restore charger monitoring without issuing a wake.

## Issuing a wake token does not clear a canceled connection

The foreground launch can reopen automatic admission only after the Activity accepts the validated wake. A stale or replayed wake must not undo a later cancellation.

## A start request is not confirmation of charger monitoring

Keep the saved opt-in if Android refuses the request or service initialization fails. Only the service can confirm readiness after foreground promotion, receiver registration, any required permission watcher and a current enabled snapshot. A sticky restart can have no intent. Never wait for confirmation inside the boot receiver's five-second window.

## A timeout permits a late confirmation until retry or opt-out

The ten-second deadline belongs to the process, independent of the Activity. Match readiness, cleanup and failure to the originating request. Retire it before an intentional stop so destruction cannot overwrite a reset or a newer attempt. A timeout alone does not prove that Android discarded the start.
