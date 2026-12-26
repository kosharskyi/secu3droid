## System association and Bluetooth bonding can finish independently

Start persists the selected MAC only after the platform reports BOND_BONDED. A stored MAC from an older installation can connect directly.

## Old presence registrations can exist even for passive adapters

Android registered observation before any ECU event arrived. Only unregister it for an old opt-in. Android requires REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE even to stop observation. Preserve the system association used by the picker and the existing bond. A transient failure leaves cleanup pending for a later resume.

## Failure to read bonds must remain distinct from an empty list

Android can return an empty set while Bluetooth is off. Check adapter availability before reading bonds so Start can distinguish this case from a successful query with no paired devices.
