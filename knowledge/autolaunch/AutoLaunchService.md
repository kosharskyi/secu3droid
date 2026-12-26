## The boot and charger broadcasts need different lifetimes

Android delivers `BOOT_COMPLETED` to a manifest receiver after the first unlock. For apps targeting API 26 or later, `ACTION_POWER_CONNECTED` needs a runtime receiver. While opted in, a foreground service keeps that receiver available when the activity is gone. Android 10 and later also require a background activity launch exemption for this flow, which comes from the user-granted `SYSTEM_ALERT_WINDOW` permission.

## Write opt-out before allowing the foreground service to stop itself

Stopping a pending foreground service directly can race its required foreground promotion. The service observes the stored opt-out and stops after calling `startForeground`. Both launch events reread the stored preference and launch permission so a queued broadcast cannot reopen the app after opt-out or revocation.

## The app can resume with permission restored outside Settings

Revoking overlay access stops the service. When the activity resumes, the controller checks the live grant and the stored opt-in to recover monitoring, including when the user restored the grant directly in Android settings. This recovery starts monitoring without treating the activity resume as a charger event.

## Launch events and automatic connection are independent

A foreground start can connect to the saved bonded MAC without overlay permission. Boot and charger launch still require the launch opt-in and permission. A charger event can start Bluetooth in the background only under the existing background work policy. A presence event must match the selected MAC. With background work disabled, an in-memory launch token allows the resumed, unlocked activity to continue the originating request. A token grants no permission to bypass current settings or device identity checks.

## Bluetooth presence grants launch only

A matching presence event can open the app without auto-connect. Never attach a connection token in that case. Both power and presence continuations require effective auto-connect again when the activity resumes, in addition to their own launch setting and device checks.
