# Compose screen and navigation conventions

- Define routes in a Compose `NavHost`. Screen composables report navigation intent through callbacks instead of owning a `NavController`.
- The ViewModel owns screen state and user actions. Render immutable state and report user intent through callbacks. Collect Flow-backed screen state with `collectAsStateWithLifecycle()` at the route boundary.
- App Compose state uses Flow and StateFlow rather than LiveData. Keep direct LiveData dependencies and Compose LiveData adapters out of the app. Some AndroidX lifecycle artifacts may still arrive transitively through other libraries, so inspect the dependency graph before adding exclusions.
- Recomposition must remain safe to repeat. Do not send ECU commands, navigate, show dialogs, or perform other one-shot effects from the body of a composable. Handle those actions from explicit callbacks or lifecycle-aware effect APIs when needed.
- `MainActivity` is a `ComponentActivity` whose content is the single root Compose `NavHost`. Keep platform result launchers in routes and register/unregister platform receivers with the route lifecycle.
- Give each route its own Hilt ViewModel scoped to its `NavBackStackEntry`. Use a navigation graph entry when a group of child destinations must share one session ViewModel.
- A modal navigation destination should keep the underlying route visible and lifecycle-capped. Use one dialog window and one modal surface.
- Use `SecuComposeTheme` and shared components in `ui/compose` for new screens.
- Every rewritten screen must include relevant Compose UI tests. Cover rendered persisted state, key user interactions and callbacks, validation or dialogs, and navigation/link semantics where applicable. Add a persistence integration test when the screen writes durable preferences.

The main navigation host starts at `START_ROUTE` or, in dashboard mode, `DASHBOARD_ROUTE`. Save the initial destination across recreation so editing this preference preserves the current back stack. Home remains a normal route under the Firmware dialog destination. Back from a feature route returns to its prior route. Home exit returns to Start and removes the Home route and its feature entries.
