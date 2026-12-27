## Compose and system bars must use the same resolved preference

`RootNavigation` resolves System/Light/Dark and passes that value to both `SecuComposeTheme` and `MainActivity.applyAppearance`. XML night resources alone cannot reflect a user's forced appearance preference.

## Only Start and Dashboard in dashboard mode initiate foreground connections

Each eligible entry owns its USB prompt history and synchronizes the current device list on resume. MainActivity handles physical detach globally before notifying the entry, so automatic Bluetooth fallback sees the released USB slot. Attach intents and broadcasts trigger the same snapshot check. A failed query preserves the previous attachment. USB confirms the ECU through firmware, while Bluetooth reports Connected when the socket opens.

USB publishes `UsbAwaitingEcu` after an initial handshake timeout and `UsbReconnectingAwaitingEcu` after established connectivity loses liveness or its recovery handshake times out. Both show the ignition prompt; generic `UsbReconnecting` keeps the normal attachment hint. Map all three to connecting in shared indicators. Initial handshake timeout does not trigger navigation. An established loss first emits `Disconnected`, then a USB recovery status; that recovery status also returns to Start if the Activity resumes after missing the intermediate disconnect. A later cable detach emits a fresh `Disconnected` even after the earlier ECU loss was already handled.

USB lock is a computed manager snapshot. Read it when mapping connection-state events; confirmation is set or cleared before those events, so Home and Start do not need a separate lock stream.

## Foreground connection service policy belongs to the connection manager

The Activity forwards actual foreground/unlocked visibility; it does not inspect transport type or start/stop the service. `Secu3ConnectionManager` reacts directly to connection statuses and the shared background preference, while the injected `ServiceManager` issues Android commands. Home navigation and Activity recreation must not independently stop the service; an accepted user disconnect goes through the manager so its transport and logger cleanup stays coordinated.

While the Activity is resumed, destination changes also forward a neutral synchronization event to the manager. This applies preference changes when returning from Settings without making service policy depend on Home. The one `background_work` preference governs both USB and Bluetooth. Turning it off stops only the service while the Activity is visible; backgrounding does not itself change logger policy. Automatic logging starts only after a manager-admitted connection request, survives retry progress, and ends on STOPPED. With the option on, Connected and reconnect statuses request the service; Disconnected stops it, including the intermediate USB loss status before recovery. User-initiated initial attempts do not request it.

## Notification access stays a Settings-only user action

The Settings route asks for notification permission only after the user enables background work or selects the connection-notifications row. Rationale and permanent denial handling stay in Compose, while grant state is checked from Android again on resume. Notification request dialogs normally pause the Activity without stopping it; a real Home/lock transition still reaches the manager's background policy. A permission grant refreshes the existing service notification in place without restarting the connection.

## Android's attach chooser can grant USB access after the explicit permission result

The system may ask to open an already visible app independently of its permission dialog. A denied result releases the pending prompt slot but retains the attachment's prompt history. A subsequent system grant can be used on resume or a fresh attach event. Only the current entry can accept its prompt token.

## Manual Bluetooth preparation belongs to Start

Activity reports destination and foreground changes separately. Leaving Start cancels unfinished pairing, permission and Bluetooth preparation. Temporary backgrounding preserves pending pairing and permission requests and keeps an open paired-device sheet available for refresh on resume. Automatic connections use the saved bonded device directly and never open the picker.

## Connection navigation uses current state and route-aware automatic requests

`MainActivityViewModel` observes status changes for its lifetime but only evaluates navigation while the Activity is resumed and unlocked. After pause it reacts to the manager's latest state, so an intermediate background disconnect followed by recovery does not replay stale routes. Only Start accepts automatic Connected navigation. Resolve its target with the current dashboard mode, since the preference can change after the navigation graph was created. Opening Dashboard as the new root lets Back reach Home without returning to a connected Start. BT `Reconnecting` leaves the current destination intact; `UsbReconnecting` and `UsbReconnectingAwaitingEcu` request Start using the status alone. StartRoute must not independently navigate on Connected.

## Drain Activity navigation queues on the Lifecycle ON_RESUME event

Android calls `onPostResume()` before `ActivityPostResumed` moves AndroidX Lifecycle to `RESUMED` on API 29+. Queued navigation requests are gated on that state, so drain them from a lifecycle `ON_RESUME` observer; draining in `onResume()` or `onPostResume()` can leave permission-result work pending until another navigation callback occurs.

## Activity UI messages use destination-scoped queue entries

`UiMessageQueue` is presentation-only and is consumed by `MainActivity` while resumed. A non-null scope is the active Navigation Compose destination route; route changes discard messages for the previous route and reject late producers for inactive routes. A null scope is global and survives navigation. Queue entries survive Activity recreation through the Hilt singleton, but are acknowledged once `Toast.show()` is submitted; Android does not report whether a Toast was actually seen.

## Settings must load before themed navigation starts

RootNavigation waits for the first successful UserPrefs snapshot before choosing the app appearance or creating the navigation host. An initial storage failure shows an error while UserPrefs retries automatically; failures after startup keep the current appearance and routes visible with the same error until a read succeeds. Do not add a manual recovery action or seed the app theme from a duplicate preference default.

## Choose the initial route once per saved navigation stack

Wait for the first settings snapshot and save the start destination independently of later edits. Rebuilding the graph when dashboard mode changes would eject the user from Settings. A dashboard at the root of the stack needs explicit Back handling to reach Home when connected or Start otherwise. Dashboards opened from Home retain ordinary back-stack navigation.

## All dashboard routes share the same landscape window policy

The live gallery sits over the retained Dashboard entry. The offline gallery sits directly over Start. Both open the same editor, so keep the gallery immediately below it. The offline gallery owns its temporary theme while the live gallery shares the Dashboard theme. Only the live gallery can open the trip counter. Capture the original window policy once for the whole flow. Keep the landscape request across dashboard destinations. Dashboard routes must leave FLAG_KEEP_SCREEN_ON to MainActivity, even when restoring window state. Only the live dashboard and read-only preview hide the bars. Both gallery entries and the editor own bar visibility because preview is local to each route. Run the effect against the resumed entry so the outgoing screen cannot override the next one.

The offline gallery and its editor defer automatic connection navigation until Back returns to Start. For the live flow only dashboard mode defers navigation. With that mode disabled, a disconnect or terminal timeout returns to Start even from the live flow’s editor. Bluetooth retry progress alone keeps the current destination in either mode.

## Screen analytics follows restored navigation entries

Log only fixed route names when a Navigation Compose back-stack entry becomes current. Save the last tracked entry ID so Activity recreation does not duplicate the screen event. An event can be dropped if the app reaches its first route before Analytics observes the saved consent; it must never bypass the consent gate to compensate.

## Parameter settings stays above the retained parameter destination

Open Parameter Settings as a regular destination from the Parameters toolbar and pop it to return to the same pager entry and selected tab. The route remains available while disconnected because it edits local fuel-density preferences only.

## A visible dashboard can be paused while it still needs live readings

A system overlay can pause the Activity during screen capture. Collect at STARTED so the dashboard keeps its telemetry session and averaging windows until the Activity stops. Navigation transitions can leave an outgoing entry STARTED too, so gate collection on the current back stack entry as well. Keep connection navigation and window effects on their existing lifecycle rules.

## Restore an offline transfer before composing a connection entry

Choose firmware tools as the initial destination of a new task when a transfer or its result survives, including when dashboard mode is enabled. Composing Start or Dashboard even briefly can start automatic USB admission. Back after completion must reach Start even if the tools entry has no predecessor.

## Keep firmware tools under a separate editor entry

The retained tools entry owns its own selection and USB state. Opening the editor must push exactly one destination even on repeated taps. Pop back to that entry on exit, including when tools started as the root after a service notification.

## Only the live dashboard in dashboard mode can show an automatic trip summary

Opening the same route from Home with dashboard mode off must not activate the stored summary choice. Keep the live subscription running under the summary so the first packet can dismiss it. The summary uses the existing window policy even when an adapter remains Connected without sending packets.

## The app update must outlive the root graph entry

Start and Home can replace the entire graph with an inclusive pop. Use the Activity store for the shared update ViewModel and keep a single banner outside the NavHost. Keying the banner by destination restarts its animation and timeout. Only Start, Home and the live Dashboard may show it. Dashboard settings, editor and trip routes share the landscape window policy but are ineligible.

## Only the current entry can block the app update banner

Outgoing destinations can still be composed. Ignore their modal callbacks and reset the blocking flag for each new entry. Remove the overlay immediately on a blocked or ineligible route so its exit animation cannot intercept taps. An unseen release stays pending. A visible banner retains its deadline during configuration changes.

## Restore FLASH transfers on the tools entry

Tools owns the document ViewModel even when the editor, I/O remapping or firmware parameters are on top. Resolve all three against FIRMWARE_TOOLS_ROUTE. A retained service document tells a new task which image to adopt. Only an explicit edit action pushes the editor. A notification cannot reconstruct a document after process death.

## Parameter settings must retain the parameter entry

Keep the parameter ViewModel on its own entry, which carries the source selector and survives the shared settings destination. After process death a restored parameter route lacks the in-memory image and must unwind through the editor to tools.

## External design previews can arrive over any destination

The gallery picker and ACTION_VIEW share an Activity-scoped transfer ViewModel. Opening a file must not replace the current back stack or require a retained Dashboard entry. Keep PNGs out of saved instance state. Process death discards an unconfirmed preview.

## Only the live dashboard may be exposed over Keyguard

The settings button and Back must go through system authentication. Keep transfer previews, update banners, trip summaries, reset keys and all other destinations inaccessible until unlock. An external intent cannot confer or extend the window permission.

## Resolve gallery and editor parents only for the current entry

Navigation Compose can first compose a departing entry after a connection timeout has already popped the entire live flow. At that point the previous entry may be absent or belong to another destination. Check the controller's current entry before resolving the theme owner.

## Consume a dashboard wake once per live entry

Use the entry's saved state across rotation and trips to the gallery. A verified launch that pushes a dashboard already handled its wake. A cold automatic launch must wait for token validation even if the dashboard composes first. External document previews cannot authorize a wake.
