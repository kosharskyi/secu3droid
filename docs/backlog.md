# Backlog

## Trip meter

- Check the reported 10–15% discrepancy between the ECU fuel counter and the actual volume of fuel added to the vehicle. The firmware, Secu3Man and Secu3droid all use the same scale of 1,024 units per litre. Check the accuracy of instantaneous readings separately.
- Check which Android key events the steering wheel buttons generate in the vehicle. Verify that holding the assigned button for at least two seconds and then releasing it resets the trip meter. A short press must leave the trip meter unchanged.

## Auto-launch and automatic connection on real hardware

- Verify that the app launches after the first unlock following an Android reboot. Also test connecting a charger with the screen on and with the screen off.
- Cycle the ignition several times and verify that both the Bluetooth connection and the ECU data stream recover.
- Verify that USB takes priority when the adapter is connected before the app starts or during automatic Bluetooth connection attempts.
