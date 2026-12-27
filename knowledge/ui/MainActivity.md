## Only a connection success from Start can redirect Home to Dashboard

The same automatic Home request covers manual Connect, USB and automatic Bluetooth. Resolve it using the latest dashboard preference when consumed. An explicit Home request from Dashboard Back must always open Home, even while dashboard mode is enabled.

## MainActivity owns global message display, not logger error production

MainActivity consumes the singleton global message queue while RESUMED. SecuLogger publishes its localized logger error directly after LoggerSession has cleared the failed output; Activity does not inject or control the logger. Keep toast display and queue pacing in the Activity.

## Firmware notification intents carry no authority over a connection

The exported Activity accepts the notification action as a cold-start route hint only when no ordinary transport is running or connected. An old notification may outlive the process. It may open empty firmware tools but cannot supply a file, grant permission or replay a write.

## External power counts even when the battery is full

Use EXTRA_PLUGGED from the sticky ACTION_BATTERY_CHANGED broadcast so a charger already attached at startup or while stopped counts even at 100%. Only Connected independently keeps the screen on. USB attachment, waiting for ECU confirmation and transport retries do not qualify. The background work preference is independent of this window flag.

## Automatic Start requests must leave the editor on screen

An offline disconnect can be delivered on return from the system picker. Apply the firmware tools exemption to its editor, I/O remapping, firmware parameters and settings opened from firmware parameters. The shared settings route above live parameters still follows connection navigation. Popping to Start would destroy the only copy of unsaved edits before the document result reaches the editor.

## Opening a design must not replay the original launch

The singleTask Activity receives a fresh ACTION_VIEW in onNewIntent even if a different design was opened on cold start. Consume the launch URI once and suppress replay during Activity recreation. Providers may use an opaque content URI and application/octet-stream, so check the display name when the path and MIME type do not identify a design. The archive still needs full validation and user confirmation.

## A sleeping display can have no visible keyguard

On the API 35 tablet emulator a stopped singleTask activity stayed in Dozing with setTurnScreenOn alone when screen locking was disabled. Request keyguard dismissal even in this case. Clear the wake flag on focus or stop so pressing the power button does not reawaken the device.

## A visible locked dashboard authorizes telemetry only

The active restricted dashboard counts as foreground for connection policy but never authorizes ordinary navigation. Hide the previous content before covering Keyguard and reveal it only after the restricted composition commits. Keep this authorization across configuration changes only, never in saved task state.

## A wake intent counts as a fresh launch only after validation

For both cold and singleTask delivery, wait for the one-use boot or charger token and current consent before clearing connection cancellation. The resumed connection entry may have checked admission already. Refresh it when visible, or let the newly opened dashboard perform its own check. Ordinary resume and recreation must preserve cancellation. A wake request must never change the independent keep-screen-on policy.

## The gallery below the editor determines connection navigation

The editor route is shared. A connection can finish or drop while editing a design opened from Start, including while the system picker covers the Activity. Defer automatic navigation for that gallery and its editor until the user leaves them. Consuming a pending Connected request early would leave Start visible after Back with an already connected ECU.
