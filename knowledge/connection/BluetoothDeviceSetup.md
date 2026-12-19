## System association and Bluetooth bonding can finish independently

Start persists the selected MAC only after the platform reports BOND_BONDED. A stored MAC from an older installation can connect directly. Enabling presence for that ECU may require a system chooser filtered to exactly that address.

## Classic presence requires an existing Bluetooth link

The OS can wake the companion service on a Classic link connection or matching BLE advertisement. A passive SPP-only adapter waiting for RFCOMM does not generate a powered-on event. Presence is available from API 31 and only for a system association.

## The manifest must keep the companion service disabled below API 31

The service extends a framework class introduced in API 31. Keep the default `bluetooth_presence_supported` resource disabled and enable it through `values-v31` so Android only loads the service where its superclass exists.

## Failure to read bonds must remain distinct from an empty list

Android can return an empty set while Bluetooth is off. Check adapter availability before reading bonds so Start can distinguish this case from a successful query with no paired devices.
