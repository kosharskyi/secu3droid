## Only a connection success from Start can redirect Home to Dashboard

The same automatic Home request covers manual Connect, USB and automatic Bluetooth. Resolve it using the latest dashboard preference when consumed. An explicit Home request from Dashboard Back must always open Home, even while dashboard mode is enabled.

## MainActivity owns global message display, not logger error production

MainActivity consumes the singleton global message queue while RESUMED. SecuLogger publishes its localized logger error directly after LoggerSession has cleared the failed output; Activity does not inject or control the logger. Keep toast display and queue pacing in the Activity.
