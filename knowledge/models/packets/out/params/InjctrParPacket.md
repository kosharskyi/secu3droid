## Minimum-pulse conversion assumes ATmega1284

The supported ECU platform is ATmega1284. Its minimum-pulse discrete is fixed at 3.2 microseconds; deprecated MCU option bits must not switch it to 4 microseconds. Minimum pulse widths store eight timer ticks per count, while maximum pulse width and rate limits use one tick per count.

## All four injector timing words are signed sixteenths of a degree

Main and cranking timing for both banks decode as signed 16-bit words divided by 16. Preserve these fractional values in the packet when another field changes; the UI rounds only for its whole-degree editor, and writes use the protocol's half-away-from-zero rounding rule.

## Pulse-width rate limits use signed timer counts

Both rate-limit words are signed 16-bit counts of 3.2 microseconds per stroke. Maximum pulse-width words use the same timer discrete and are unsigned.

## Injector pulses-per-liter stays a physical Float

`fffConst` is an unsigned 16-bit fixed-point physical value (`word * 60000 / 65536`). Keep the decoded Float so unrelated parameter writes can reproduce its original word. `SensorsPacket` has a separate fixed app-side conversion constant; it is not this ECU parameter.

## Cylinder count is RX metadata and a TX stub

The received cylinder count remains available to derive injector-bank values, but outgoing parameter packets send zero in that byte. Keep the property for receive/UI calculations and emit the zero stub on TX.

## Editor pulse choices and derived-constant validation share the same rules

Use the packet's cylinder metadata with `validConfigurations()` and `validPulses(config)` for editor choices. The derived-constant calculation uses that same pulse validation; duplicating these rules in a ViewModel can allow a displayed choice that the packet rejects. Unsupported configuration codes remain stored, while their pulse choices are empty.

## Queue Fuel Injection commands as packed snapshots

`ParameterSession.write` captures the current wire bytes for asynchronous sending while keeping this mutable packet as the receive/edit model. Do not retain or enqueue the live packet instance: later edits must not change an already admitted command.

## Derived injector constants are explicit density-aware calculations

Received SD and MAF constants remain untouched by ordinary packet field edits. Call the packet's density-aware recalculation only for displacement/flow changes or for the affected bank after configuration/squirts changes. Keep the SD Float operation order and narrow the MAF Double result to Float before truncation; `mafloadConst` remains independent of fuel density.

## Test the desktop limits before converting to integer constants

Keep the Speed-Density multiplication in Float and the MAF division in Double narrowed to Float. A fraction above a limit must trigger the FLASH warning even if it rounds down to the limit. The live packet still truncates positive constants. For displacement, MAFLOAD uses Double until the desktop return to Float.
