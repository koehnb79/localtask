# LocalTask Wear OS companion

This module is an early, read-only Wear OS companion for the LocalTask Android app.

## Build

From `android/`:

```sh
./gradlew :app:assembleDebug :wear:assembleDebug
```

Install the updated LocalTask phone APK and the Wear OS APK. Pair the watch with the phone and launch LocalTask on both devices. The watch lists computers already saved in the phone app.

## Data flow and security

The watch sends small requests through the Wearable Data Layer. The phone's `WearBridgeService` resolves the selected profile from the encrypted `ProfileStore` and calls the existing `AgentClient`. The phone is the only component that handles the saved access token and certificate fingerprint.

The current bridge permits only:
- `computers`: list saved computer names and local IDs
- `overview`: check authenticated reachability and read system metrics
- `processes`: read the process list

All other actions are rejected. The watch cannot terminate processes or request power actions in this preview.

## Not yet validated

The source has not yet been built or tested on a Wear OS emulator or physical devices. Confirm Gradle dependency resolution, phone/watch pairing, Data Layer message delivery, process-list rendering, and behavior when the phone or desktop agent is offline before treating this as a release.
