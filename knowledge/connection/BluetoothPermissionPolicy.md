## Bluetooth connections still require scan permission

On Android 12 and later, BtConnection cancels discovery before opening RFCOMM, which requires BLUETOOTH_SCAN even when connecting to a saved address. The system companion chooser requires Location Services to be enabled but needs no location grant for the app. Reading existing bonds on devices without the chooser requires neither Location Services nor location permissions.

## The API 31 legacy permission exception is limited to Xiaomi and POCO devices

Connection requests include legacy `BLUETOOTH` on API 31 only when the manufacturer or brand is Xiaomi, the brand is POCO, or the model contains POCO. Android 12's adjacent releases do not receive this exception; matching uses case-insensitive device strings.
