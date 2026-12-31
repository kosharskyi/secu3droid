## Keep display cutout padding below the parameter tabs

Apply horizontal and bottom safe-drawing insets to the pager. Padding the parent column leaves a strip beside both the toolbar and the tabs on phones with a landscape camera cutout. Measure the pager after padding so its size reflects the visible form.

## Connection status gates page controls before session cleanup finishes

When the connection is not `Connected`, render the connection status instead of page contents, hide the numeric editor and disable Save. The ViewModel independently clears packet holders and pending operations, but that coroutine cleanup must not be the only barrier against a queued UI action after disconnect. Reconnection reactivates only the settled, visible page; adjacent precomposed pages must not read the ECU.

## Resource-backed tabs map to stable domain page IDs

`ParameterPageCatalog` owns the ordered resource-title and `ParameterPage` mapping. The route asks the ViewModel to filter that mapping with the exact collected capability snapshot; pass the resolved ID to the session and retain the resource only for rendering, test tags, and pager keys. `ParameterPageContent` selects its form by the resolved `ParameterPage`, so resource IDs never decide which domain page is rendered.

## Conditional pages and field capabilities share one derived snapshot

The ViewModel derives one immutable domain capability snapshot from the manager's nullable firmware flow and session DBW confirmation. The route uses that same snapshot to filter UI-owned page specs and to render all dependent screens. Clearing firmware on session loss must update both together; null retains permissive field previews, hides optional pages except Choke in its base position, and keeps Lambda channel selection disabled.

## Pager motion does not end the settled page's read session

Keep the active page activation while a horizontal pager gesture is in progress, including boundary overscroll or a canceled swipe. A vertical child scroll, overscroll, or nested fling can also toggle pager `isScrollInProgress` without changing its settled page, so scrolling is not an activation boundary on either axis. Manual-command predicates still become false during movement. Compare stable settled page keys so appending the confirmed DBW page does not deactivate the current page. Status and lifecycle changes stop UI activity; the domain component independently consumes every connection transition and restarts its selected page after recovery, even when Compose does not render an intermediate loss. Do not add a connection/session number as an effect key.

## Newly offscreen parameter forms wait until pager idle

Keep the currently visible pages and the full `currentPage..targetPage` range composed immediately. Defer only a page that is first entering the beyond-viewport area during motion, then latch it rendered after its connected form content has actually been composed. This moves expensive form construction off the drag path while preserving adjacent-page continuity and immediate rendering during long tab jumps; retain a full-size empty slot so pager geometry does not change.

## Shrinking or empty tab lists clamp pager-derived indices locally

The catalog can change when firmware capabilities change, so the pager's retained current or settled index may temporarily exceed the new list. Clamp both presentation indices at the screen boundary; for an empty list the only valid fallback is zero, and no page content may activate. Keep this policy local to `ParametersScreen` rather than exporting a generic selection helper.

## Disposing the composition does not necessarily end EEPROM tracking

Settings and LTFT maps leave the parameter back stack entry alive. Clear the editors when leaving for those routes but retain pending writes and EEPROM state. A host pause cancels the wait for confirmation and the corresponding navigation intent. Only an explicit save from the exit dialog may navigate on a complete confirmation.

## Use one connection emission for live readiness and toolbar status

Collect the live connection once. Two independent collectors can briefly leave a stale active page after the toolbar observes a disconnect. An editor without ECU actions uses its own readiness, including for page activation and numeric dialogs. Its toolbar and Back handler must ignore the live EEPROM state.

## Firmware Back must reach the working document from both entry points

Handle system Back as well as Up for local edits, including while application is pending. A bare navigation pop would clear the child ViewModel and lose the draft. Initial local unavailability is a binding interval and carries no ECU connection status.

## Failed-page labels must outlive the visible tab list

A capability change can hide a failed page while the same ECU session remains active. Resolve the exit warning against the complete page catalog. Match badges by title resource key because tab indices can move. A page read may have replaced the edited values, so the warning asks the user to check and resend them.
