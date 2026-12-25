## Timing and pulses-per-liter values stay physical until the editor opens

Fuel Injection values expose timing/cranking timing as signed fractional degrees and pulses-per-liter as its decoded fixed-point `Float`. UI selector/editor mapping rounds only the presented whole-number values; unrelated packet writes must keep the original fractional wire values.

## Firmware and map guards apply at command admission

`FuelInjectionControl` reads the parameter source’s current capabilities for each command. Fuel injection support gates all edits, SECU-3T blocks additional corrections, differential pressure, and injector row switching, and each bank's map flag blocks edits to that bank's main timing while leaving cranking timing editable.

## Configuration updates set a valid pulse count first

Use `InjctrParPacket.validConfigurations()` and `validPulses(config)` for choices and validation. When changing a bank configuration, retain its current pulse count if the new configuration permits it; otherwise assign the first valid count before updating the configuration so derived constants are recalculated from a valid pair.

## Fuel-derived injector constants wait for a successful density read

`FuelInjectionControl` reads the current atomic density pair from `ParameterSettingsPrefs` at command admission. Engine displacement, injector flow, configuration, and squirts edits are unavailable until the first successful read. Displacement or flow recalculates both banks; configuration or squirts recalculates only its selected bank. If the source refuses a change, restore its changed inputs and derived constants so a later unrelated edit cannot send an unadmitted calculation.

## FLASH and live injector calculations use different rounding and admission

The ECU control keeps wire truncation and its existing calculation scope. FLASH compares the raw Float against the SD and MAF limits before rounding, and reports any limit it applies. A changed bank depends on its own current fuel density. A displacement edit needs both valid banks for SD and updates the shared synthetic-load constant. A rejected edit restores all inputs and constants from the same snapshot.

## A cylinder change can invalidate both pulse lists

In FLASH the next accepted injection edit, even timing, must recalculate SD and MAF for both valid banks and the shared MAFLOAD. Browsing leaves them untouched. Wait for both densities before mutating the packet. Preserve an invalid bank's original words while the other bank is repaired, or changing the cylinder count could leave both selectors impossible to fix.

## Use the desktop pulse list before assigning a new bank configuration

When FLASH changes a configuration, retain the previous pulse count if allowed, otherwise use the middle entry of the new list. Manager has no seven-cylinder pulse list, including for full sequential. Leave loaded codes visible and permit unrelated fields, while blocking unsupported dependent calculations.
