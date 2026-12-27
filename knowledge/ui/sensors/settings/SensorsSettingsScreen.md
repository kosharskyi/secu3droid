## Gauge dial style is global and independent of view toggles

The style choice affects modern dial cards across the Sensors screen. The legacy screen switch and each gauge's numeric/dial switch remain separate settings.

## Closing the style picker can precede both preference updates

The picker closes as soon as the user chooses a style. Compose can be idle while DataStore still returns the previous value, and the Sensors ViewModel consumes the new snapshot independently. Integration tests should await the expected style in both flows and check the localized settings label separately. In a quick-return test, navigate back before waiting for either flow so the check exercises the settings entry leaving the back stack.

## Resetting the view preserves individual instruments

The toolbar reset is limited to the global view and style. Individual dial modes, order, visibility and chart selections survive even if the selected view hid them.
