## Verify resolved module versions, including transitive artifacts

Run `./gradlew :app:verifyThirdPartyLicenses` after dependency or font changes. Each release module coordinate belongs to one group in `app/src/main/assets/licenses/catalog.json`. Font IDs match resource basenames. Keep IDs stable across version changes because Navigation restores them. Review license changes against the exact AAR/JAR and POM, including inherited licenses, before replacing coordinates. The lint-only Dagger AAR and empty Guava compatibility artifact are excluded by exact version.

## Google SDK notices also live outside META-INF

The AAR root may contain `third_party_licenses.json` with byte ranges into `third_party_licenses.txt`. Recheck those ranges on updates. Google Play services and Firebase Analytics share the union of their notices, grouping identical texts under all applicable names. Transport and Firebase also supply Dagger and Tape notices. The SDK agreement comes from the terms URL in the published POM. Other Firebase modules carry Apache 2.0.

## Roboto Condensed needs both local documents

The upstream Google Fonts distribution supplies OFL while the bundled 3.008 font metadata cites Apache 2.0. Preserve both in order. The two DSEG faces share their upstream OFL file.
