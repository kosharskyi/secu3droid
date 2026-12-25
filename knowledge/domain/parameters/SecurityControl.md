## iButton programming does not depend on the immobilizer flag

The desktop editor permits writing valid keys while the immobilizer is disabled. Keep key command admission independent of `useImmobilizer`; the flag remains an independently editable ECU setting.

## Credential snapshots are write-only and admission controls buffer clearing

`SecurityParamPacket.credentialsSnapshot()` temporarily mutates the received packet and redacts the credentials in `finally`. The ViewModel retains name and password text when validation fails or the source refuses admission, and clears it only when admission succeeds.

## Restore Security fields in place after refused sends

The received `SecurityParamPacket` carries inherited unhandled bytes that data-class `copy()` does not preserve. If session admission refuses an edit, restore only the changed scalar fields on the received instance; receive and reset remain passive.

## Bluetooth credentials and key edits share a descriptor but differ in persistence

The firmware consumes name and password as a transient module command. Bluetooth flags, module type and iButton keys belong to the ECU parameter block. Only the latter edits require EEPROM confirmation.

## FLASH edits validate both iButton drafts together

Manager accepts one to twelve ASCII hex digits per key, pads on the left and stores each six-byte value least significant byte first. An empty or invalid draft leaves the last admitted pair in place. A live edit still confirms one full twelve-digit key at a time.

## Baud-rate initialization belongs to the live Bluetooth toggle

The FLASH editor owns BT_FLAGS bits 0, 2, 3 and 4. Leave bit 1 intact even when toggling Bluetooth. The ECU command explicitly requests baud-rate setup on the same toggle.
