## Service destruction has no authority over the connection

The service only maintains its foreground notification and performs local cleanup. It does not inject the connection manager or report destruction to it. Connection statuses and the background preference determine service commands in `Secu3ConnectionManager`; stopping or replacing an Android service instance must never stop a transport through a reverse callback.

## A pending foreground start must complete before a stop

Android can terminate the process if `stopService()` arrives after `startForegroundService()` but before the service calls `startForeground()`. `ServiceManager` serializes commands, defers a stop during that window, and cancels the deferred stop if another start is requested. Only a successful foreground transition for an explicit start completes the pending command. A system restart with a null intent does not acknowledge a pending app request.

## Destruction may belong to the previous start

A completed stop command releases the running state immediately so a USB retry can start the service before Android delivers the old instance's onDestroy. Service callbacks run serially on the main thread. Destruction clears a confirmed running state but must preserve an outstanding start and any deferred stop.
