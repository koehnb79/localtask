# LocalTask Wear OS companion

This module is a Wear OS companion for the LocalTask Android app.

## Build

From `android/`:

```sh
./gradlew :app:assembleDebug :wear:assembleDebug
```

Install the updated LocalTask phone APK and the Wear OS APK. Pair the watch with the phone and launch LocalTask on both devices. The watch lists computers already saved in the phone app.

## Watch features

- List computers saved in the phone app and select one
- Read authenticated reachability, CPU and memory metrics
- Browse up to 15 processes
- Prepare and confirm a computer shutdown from the watch
- High-contrast dark UI with bright blue controls and a distinct red shutdown control

## Data flow and security

The watch sends small requests through the Wearable Data Layer. The phone's `WearBridgeService` resolves the selected profile from the encrypted `ProfileStore` and calls the existing certificate-pinned, authenticated `AgentClient`. The phone is the only component that handles the saved long-term access token and certificate fingerprint.

Shutdown uses the existing agent API's two-step workflow. The phone asks the selected agent to prepare a shutdown, then the watch displays the agent-provided computer name, target and warning. Only after the user confirms does the phone send the one-use confirmation ticket back to that same computer. The ticket expires after 60 seconds. The watch does not send arbitrary commands, and it never receives the saved agent token or certificate fingerprint.

The existing agent implements fixed native shutdown requests for:
- Linux: systemd/logind poweroff, subject to local policy and inhibitors
- macOS: System Events shutdown, subject to foreground-user and Automation permissions
- Windows: the Windows shutdown utility, without force-closing applications

Shutdown affects the entire computer and other signed-in users. Save work first. A successful API response means the OS accepted the request, not that shutdown completed. If the connection is lost during confirmation, check the computer before trying again; the watch does not automatically retry.

The same agent-side confirmation, permission and cooldown rules used by the phone app still apply. Keep the agent updated on all computers. Older agent versions will reject the computer-action API.

## Not yet validated

This source update has not yet been built or tested on a Wear OS emulator or physical devices. Confirm Gradle dependency resolution, phone/watch pairing, Data Layer message delivery, the shutdown confirmation flow, and behavior when the phone or desktop agent is offline before treating this as a release. No shutdown was performed during development.
