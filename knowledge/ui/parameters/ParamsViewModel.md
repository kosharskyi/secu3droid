## The parameter session owns request lifecycle; the ViewModel maps results to editors

`ParameterSession` owns connection-event invalidation, page-read jobs, cache validity, and pending EEPROM-save cancellation. The ViewModel translates typed events into editor updates and UI messages; `Invalidated` clears presentation state without exposing a connection/session number to Compose. Controls share the host’s injected source. Only the live session performs connection checks and queues ECU commands.

## UI page resources map to domain page IDs at the screen boundary

`ParameterPageCatalog` is the injected owner of resource-title ordering and lookup. Resolve the page to its domain ID before rendering and pass that ID into `ParameterPageContent` for retry and failure matching; the session should not depend on string resources or Compose navigation state.

## The parameter exchange component owns response matching and timeout policy

The ViewModel receives typed page results from `ParameterSource`. The live session delegates packet matching to `ParameterExchange`. Shared subscribe-before-send ordering and response deadlines belong to `EcuExchange`; `ParameterExchange` owns Functions fragments, EEPROM acknowledgment matching, and sensor-stream restoration.

## Firmware-derived parameter availability is exposed as one snapshot

Initialize UI capabilities from the source’s synchronous snapshot and collect its capability updates. The route and page screens consume that state; do not decode firmware flags in individual consumers. `GasDoseControl` and `ChokeControl` read the source’s current capabilities for command admission and observe updates to discard held movement; the ViewModel does not copy its presentation snapshot into either control. Choke rejects stale callbacks as soon as firmware removes Choke support, even before page navigation settles.

`CkpsControl` owns CKPS edits and reads live firmware for each command. The ViewModel only routes UI actions, maps the session's CKPS packet result into the control, and reports the control's Boolean send admission.

`MiscellaneousControl` similarly owns the mutable Miscellaneous packet, numeric validation, current firmware admission, and the EVAP range guard that must run even if the source accepts typed fields directly. Its nullable values state includes the validation flag and raw hop-angle/VSS Floats; the screen rounds only for integer presentation and editors.

`SecurityControl` owns the mutable Security packet, iButton parsing, command validation, source admission and transient credential snapshots. The ViewModel owns the write-only name/password buffers and partial key text, clearing credentials only after admission. Key programming is allowed while the immobilizer is off, matching desktop behavior; Bluetooth credentials still require `useBt`.

`StarterControl` owns Starter packet edits and live firmware admission. The ViewModel maps UI field choices to named control calls.

`AnglesControl` owns all packet edits and its session admission; the ViewModel only maps the six numeric rows and four switches to named commands. ZERO and ZERO_WITH_OCTANE are mutually exclusive on enable, and an OCTANE callback is rejected if raw ZERO became active after the editor opened.

`TemperatureControl` owns the packet, live firmware gates, fan hysteresis, and session admission. Integer editor fields use typed integer commands; packet timer values remain fractional until an explicit whole-second edit.

`CarburControl` owns Fuel Cutoff values, command validation, live firmware gates, and session admission. The ViewModel routes each editor and selector action to a named control command.

## Fuel Injection command admission belongs to its domain control

`FuelInjectionControl` checks `currentCapabilities` and passes the decoded settings to `ParameterSource.write`. The screen collects its nullable values flow directly; no second Loading/Data wrapper or packet mapping belongs in the ViewModel.


`IdlingControl` owns the IDLREG packet, named numeric/flag state, value validation, source admission and field guards. `ParamsViewModel` maps the existing P0/I0 positive and P1/I1 negative screen tags to named semantic commands; typed integer and Float entry points remain distinct.

`KnockControl` owns the Knock packet, named nullable values, numeric and selector-code validation, single-channel bit edits, raw-field rollback and admission. The ViewModel maps screen enums to its named APIs and reports only admitted commands. Localized selector arrays stay in the screen.

`AccelerationControl` owns the Acceleration packet, raw numeric values, selector validation, live FI/GD and field-specific admission, rollback and source admission. `ParameterPageContent` rounds only the cold multiplier's initial integer-editor value and routes accepted integers and slider values to typed control commands; it does not hold a second Loading/Data state wrapper.

`LtftControl` owns the LTFT packet, all 14 numeric edits, mode validation, live FI admission, rollback and source admission. Integer RPM editors and Float fields use distinct ViewModel methods. The screen maps localized mode labels and named domain values without a second Loading/Data wrapper.

`DbwControl` owns all ten DBW edits and source admission. The ViewModel maps DBW row enums to named Float commands. Refresh and the 14-byte DBW write / 16-byte read contract stay with `ParameterSession` and the packet codec.

`FunctionsControl` receives the complete `FunctionParameters` result only after `ParameterExchange` has assembled all name fragments and settings. The ViewModel forwards named edits and protocol selector codes.

`AdcCorrectionsControl` owns the received packet, named ADC state, finite range validation, firmware gates, raw-fallback rollback and source admission. The ViewModel maps `AdcNumber` UI fields to named edit methods.

`UniversalOutputsControl` owns all six outputs, the paired function, condition defaults and range checks, raw rollback and source admission. The ViewModel maps each UI action to a named control method.

`LambdaControl` owns the received Lambda packet, typed numeric edits, raw flag/channel preservation, sensor protocol codes, and source capability checks and edit admission. The ViewModel maps the screen's numeric and flag enums to named control methods.

## Paused-Activity command tests do not wait for Compose roots

Parameter command integration tests intentionally pause the host Activity to stop Toast consumption. Use `runOnUiThread` for ViewModel actions there: `runOnIdle` waits for a registered Compose root, which a paused host may no longer provide. Wait on the command's state or recorded writes instead.

## Only a confirmed iButton draft may enter a Security packet

Security writes include both keys even when editing a Bluetooth setting. Keep both drafts outside the packet until confirmation and consume the pending index before calling SecurityControl. Admission publishes the selected key locally and does not establish ECU acknowledgment or EEPROM persistence.

## Rotation forces a new Security read

The parameters host pauses the page session on configuration changes, which clears the loaded-page cache. Compare each key from the next read with its pre-rotation value before retaining that draft. A changed baseline replaces the draft. A fresh read invalidates confirmation even if the keys match, and session invalidation also clears the rotation snapshot. Keep key text in memory only.

## Queue admission is not ECU acknowledgement

Ordinary edits have no success Toast. Only explicit key and Bluetooth credential actions report queue admission. The session reports rejection and later transport failure separately.

## Initialize event consumers before starting the parameter session

The connection flow replays its current state synchronously during start. Even a disconnected launch can invoke Invalidated before the rest of the ViewModel constructor runs.

## Applying a local draft can finish across Activity recreation

The page can be paused or invalidated while the editor lock is held. Keep a successful local exit pending until the route returns to the editor. Clearing it during pause could cause a second apply against the revision just replaced. A busy document keeps the original draft for retry.

## Keep the typed FLASH key separate from its padded display form

The firmware draft receives the pair on every valid change. Replacing the text with the padded value during typing would leave no room for subsequent digits. Preserve the original input until validation because uppercasing can expand a non-ASCII ligature into valid hex digits.

## Only the session’s full confirmation permits exit

A successful EEPROM reply can leave either failed pages or newer edits. Use the same SaveFinished outcome for the message and the pending exit action. Consume the exit request even on partial success so a later toolbar save cannot navigate unexpectedly.
