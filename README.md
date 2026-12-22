# Secu3droid

[![License](https://img.shields.io/badge/License-GPL%20v3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
[![Android](https://img.shields.io/badge/Platform-Android-green.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-purple.svg)](https://kotlinlang.org)

**Secu3droid** is a powerful Android client for the **Secu-3 engine control unit (ECU)**. It allows enthusiasts and professionals to monitor, configure, and manage their Secu-3 units directly from their mobile devices.

---

## 🚀 Features

- **Multi-Interface Connectivity**: Connect via **Bluetooth** or **USB** serial interfaces.
- **Real-time Dashboard**: Monitor engine parameters (RPM, MAP, Temperature, etc.) using interactive gauges and indicators.
- **On-the-go Configuration**: Change Secu-3 unit settings and maps without needing a laptop.
- **Data Logging**: Keep track of engine performance and diagnostic data.
- **Modern UI**: Built with Jetpack Compose, Material 3, and Navigation Compose.
- **Persistent settings**: App settings are stored in Preferences DataStore, with automatic migration of supported settings from older SharedPreferences stores.

## 📸 Screenshots

The screenshots use sample ECU data. Select an image to view it at full size.

| Dashboard |
|:---:|
| [![Dashboard screen](docs/screenshots/dashboard.png)](docs/screenshots/dashboard.png) |

| Home | Sensors | Parameters |
|:---:|:---:|:---:|
| [![Home screen](docs/screenshots/home.png)](docs/screenshots/home.png) | [![Sensors screen](docs/screenshots/sensors.png)](docs/screenshots/sensors.png) | [![Parameters screen](docs/screenshots/parameters.png)](docs/screenshots/parameters.png) |

| Diagnostics | Settings |
|:---:|:---:|
| [![Diagnostics screen](docs/screenshots/diagnostics.png)](docs/screenshots/diagnostics.png) | [![Settings screen](docs/screenshots/settings.png)](docs/screenshots/settings.png) |

## 🛠 Tech Stack

- **Language**: [Kotlin](https://kotlinlang.org/)
- **UI Framework**: [Jetpack Compose](https://developer.android.com/jetpack/compose) with Material 3
- **Dependency Injection**: [Hilt](https://dagger.dev/hilt/)
- **Database**: [Room](https://developer.android.com/training/data-storage/room)
- **Preferences**: [Preferences DataStore](https://developer.android.com/topic/libraries/architecture/datastore)
- **Networking**: [Retrofit](https://square.github.io/retrofit/) & OkHttp
- **Serialization**: Gson
- **Navigation**: [Navigation Compose](https://developer.android.com/develop/ui/compose/navigation)
- **Hardware Interaction**: Bluetooth API & `usb-serial-for-android`
- **Dashboard**: Compose-based gauges and indicators backed by the Room database

Optional usage analytics is disabled by default. See [what data it collects](docs/usage-analytics.md) before enabling it in Settings.

## 🤝 Contributing

Contributions are welcome! Please feel free to submit a Pull Request or open an issue for bugs and feature requests.

## 📄 License

This project is licensed under the **GNU General Public License v3.0**. See the [license](license) file for details.

---
*Maintained by [Vitalii Kosharskyi](https://github.com/kosharskyi)*
