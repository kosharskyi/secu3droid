## The boot and charger broadcasts need different lifetimes

Android delivers `BOOT_COMPLETED` to a manifest receiver after the first unlock. For apps targeting API 26 or later, `ACTION_POWER_CONNECTED` needs a runtime receiver. While opted in, a foreground service keeps that receiver available when the activity is gone. Android 10 and later also require a background activity launch exemption for this flow, which comes from the user-granted `SYSTEM_ALERT_WINDOW` permission.

## Write opt-out before allowing the foreground service to stop itself

Stopping a pending foreground service directly can race its required foreground promotion. The service observes the stored opt-out and stops after calling `startForeground`. Both launch events reread the stored preference and launch permission so a queued broadcast cannot reopen the app after opt-out or revocation.

## The app can resume with permission restored outside Settings

Revoking overlay access stops the service. When the activity resumes, the controller checks the live grant and the stored opt-in to recover monitoring, including when the user restored the grant directly in Android settings. This recovery starts monitoring without treating the activity resume as a charger event.

## Launch events and automatic connection are independent

A foreground start can connect to the saved bonded MAC without overlay permission. Boot and charger launch still require the launch opt-in and permission. A charger event can start Bluetooth in the background only under the existing background work policy. With background work disabled, an in-memory launch token allows the resumed, unlocked activity to continue the originating request. A token grants no permission to bypass current settings or device identity checks. The resumed activity must recheck charger launch permission and effective auto-connect before using the token.

## Boot restores charger monitoring independently of opening the app

Even with startup launch off, BOOT_COMPLETED must restore the power receiver when charger launch is on. Startup launch alone must never start the service or request notification permission. Only charger launch authorizes a pending charger connection token.

## Only a live charger event can wake the display

The exported activity's OPEN_APP action is also used at boot. The wake extra must match the latest process-local charger token. Consume it once and recheck the charger opt-in, wake choice and launch permission. A wake can be valid without a Bluetooth address. It does not authorize background connection on its own.

## Issuing a wake token does not clear a canceled connection

The foreground launch can reopen automatic admission only after the Activity accepts the validated wake. A stale or replayed wake must not undo a later cancellation.
