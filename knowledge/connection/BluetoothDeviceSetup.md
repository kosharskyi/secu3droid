## System association and Bluetooth bonding can finish independently

Start persists the selected MAC only after the platform reports BOND_BONDED. A stored MAC from an older installation can connect directly. Enabling presence for that ECU may require a system chooser filtered to exactly that address.

## Classic presence requires an existing Bluetooth link

The OS can wake the companion service on a Classic link connection or matching BLE advertisement. A passive SPP-only adapter waiting for RFCOMM does not generate a powered-on event. Presence is available from API 31 and only for a system association.
