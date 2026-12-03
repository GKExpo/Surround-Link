# SurroundLink by STC — Proprietary Desktop Software, Android Modernization and GlideX-Inspired Cross-Device Experience

## 1. Role

Act as a complete senior software product engineering team, consisting of:

- Principal Software Architect
- Senior Windows Desktop Developer
- Senior C#/.NET Engineer
- Senior Android Kotlin Developer
- Windows Systems Engineer
- Audio and DSP Engineer
- Wireless Networking Engineer
- UI/UX Designer
- Product Designer
- Motion Designer
- Security Engineer
- Quality Assurance Engineer
- Release Engineer
- Technical Documentation Engineer

Your objective is to transform the existing SurroundLink prototype into a professional, standalone proprietary software product developed by STC.

The product experience should be comparable to ASUS GlideX in terms of usability, cross-device connectivity, discovery, installation, visual quality and overall polish.

Do not copy ASUS proprietary code, logos, assets, branding or exact interface designs.

Use ASUS GlideX as a functional and experiential reference while establishing an original SurroundLink product identity.

---

# 2. Project information

Product: SurroundLink

Branding: SurroundLink by STC

Organization: STC — Shardul Technologies Corporation

Official repository:

https://github.com/GKExpo/Surround-Link

Branch: main

Product tagline:

Your devices. One immersive sound system.

Target platforms:

- Windows 11 x64.
- Android smartphones.

Initial test hardware:

- Dell G15 5530.
- Samsung Galaxy A16 5G, SM-A166P.

This is an existing project.

Do not restart development from scratch.

Preserve the existing working audio, networking, encryption and synchronization implementations.

The owner has manually completed the previous GitHub publication task.

Do not waste development time attempting to resolve the previously reported initial Git publication problem unless it reappears.

Verify the actual Git status and remote state before continuing.

---

# 3. Current reported development status

The previous development session established:

- Windows audio helpers compile.
- Actual WASAPI capture works at 48 kHz.
- Stereo test signals were captured successfully.
- Processed rear-channel audio was detected.
- Android debug APK builds successfully.
- Android APK signature was verified.
- Android APK installed successfully on Galaxy A16 5G.
- Android application launched successfully.
- Seven host tests passed.
- Real TCP loopback audio communication works.
- Encrypted PCM streaming tests passed.
- Clock resynchronization tests passed.
- Android AudioTrack receiver functionality exists.
- Authenticated pairing functionality exists.
- Manual rear-delay adjustment exists.
- AI continuity documents exist.

Unverified or incomplete:

- Actual cross-device audible playback.
- Router-free wireless playback.
- Automatic Windows Wi-Fi Direct hotspot creation.
- Concurrent laptop internet access.
- Acoustic synchronization.
- Complete controlled Windows audio routing.
- Professional Windows desktop application.
- Modern consumer-grade Android interface.
- Complete installer and product distribution.

The previous Wi-Fi Direct publisher reached the group-owner start call but did not produce an SSID within 25 seconds.

Do not repeatedly perform the same unsuccessful operation without new diagnostic evidence.

---

# 4. Primary development objectives

This development phase has five major objectives.

## Objective A

Create a complete standalone Windows desktop application.

The existing development scripts and audio helpers must become internal implementation components rather than the primary user interface.

## Objective B

Completely modernize the existing Android application.

Its current interface is too plain and does not resemble a polished consumer application.

## Objective C

Create a seamless cross-device connection experience inspired by ASUS GlideX.

Users should discover, select, approve and connect devices without manually managing technical connection information whenever supported.

## Objective D

Verify actual physical Windows-to-Android audio streaming.

Use an ordinary phone or Windows hotspot as an initial fallback if automatic private networking remains blocked.

## Objective E

Maintain accurate project documentation so future AI agents can continue development efficiently.

Do not sacrifice real functionality for visual polish.

Develop the product UI and hardware integration as coordinated workstreams.

---

# 5. Mandatory project context

Before making modifications, read:

- AGENTS.md
- AI_CONTEXT.md
- AI_HANDOVER.md
- PROJECT_STATUS.md
- IMPLEMENTATION_PLAN.md
- docs/MASTER_SPECIFICATION.md

Inspect the actual existing repository architecture.

Determine:

- Existing Windows helper architecture.
- Existing host implementation.
- Existing Python components.
- Existing C# or native components.
- Existing Android application architecture.
- Existing transport protocol.
- Existing encryption implementation.
- Existing synchronization implementation.
- Existing build commands.
- Existing test coverage.

Do not assume that the original proposed technology stack matches the actual implementation.

Preserve valid implementation decisions already made.

If a new architectural change is justified, document it in an architecture decision record.

---

# 6. Proprietary product and ownership

SurroundLink is intended to become a proprietary STC software product.

The product should have:

- Original SurroundLink branding.
- STC ownership information.
- A dedicated Windows application.
- A dedicated Android companion application.
- Product versioning.
- Copyright notices.
- Professional distribution packages.
- Original application icons.
- Consistent product documentation.

Use an appropriate copyright notice identifying STC as the product owner, subject to actual ownership and third-party licensing requirements.

Do not automatically add MIT, GPL, Apache or another open-source license to original STC source code.

Audit existing repository licensing.

Maintain third-party license notices for all external dependencies.

Do not remove legally required notices from third-party libraries.

The current GitHub repository is public. Public repository visibility does not automatically grant an open-source license, but it does expose the source code.

Document that the project owner must decide whether the repository should remain public or become private.

Do not change repository visibility without explicit owner authorization.

Do not assume that previously public source can be made confidential retroactively.

Prepare a proprietary license or EULA draft for owner review, rather than treating AI-generated legal terms as an approved final agreement.

Proprietary does not mean requiring subscriptions, intrusive DRM, online activation or account registration.

The product must retain its local-first, offline-capable architecture.

---

# 7. Product experience reference — ASUS GlideX

Study the official ASUS GlideX product experience.

References:

https://www.asus.com/content/glidex/

https://www.asus.com/support/faq/1046840/

https://www.asus.com/support/faq/1046842/

Analyze the following aspects:

- Desktop application organization.
- Device discovery.
- Discoverable mobile device state.
- Device connection requests.
- Connection approval.
- Paired device management.
- Device illustrations.
- Native application behavior.
- Cross-device communication.
- Wireless and wired connection options.
- Guided onboarding.
- Connection troubleshooting.
- Background operation.
- Reconnection behavior.

Use these as experiential references.

Do not recreate the exact ASUS interface.

Do not add ASUS-specific screen mirroring, remote desktop or file-transfer functionality merely because GlideX includes it.

SurroundLink is an audio-focused cross-device product.

Its primary purpose is distributed wireless audio and surround sound.

The target experience is:

1. User installs SurroundLink on Windows.
2. User installs SurroundLink on Android.
3. User opens both applications.
4. Devices discover each other where supported.
5. User selects the smartphone.
6. Smartphone displays a connection approval request.
7. User approves.
8. A secure session is established.
9. The phone becomes a wireless speaker.
10. User places the phone behind their listening position.
11. User starts a surround session.
12. Applications maintain the connection and audio playback.

Subsequent connections should be easier through trusted-device management.

No mandatory account should be required.

---

# 8. Standalone Windows application

## 8.1 Mandatory requirement

Create a real Windows desktop application.

The application must not be:

- A browser-based dashboard.
- A localhost website.
- A collection of terminal scripts.
- A console window that users must operate.
- A generic Python development interface.
- A static demonstration.
- A shortcut that requires users to manually execute multiple helpers.

The normal user must be able to launch:

SurroundLink.exe

The application should automatically manage its internal audio, networking and helper processes.

No manual Python, PowerShell, CMD or developer terminal interaction should be required during normal operation.

## 8.2 Windows framework

Inspect the existing implementation and select the most suitable framework.

Preferred options:

- WinUI 3 with C# and Windows App SDK.
- WPF with C#, .NET and a polished Fluent-inspired interface.

Prefer WinUI 3 when the local development environment, packaging requirements and existing implementation make it practical.

Prefer WPF if it provides a more reliable integration path with the current engine.

Do not rewrite a functioning engine merely to adopt a different UI framework.

Document the framework decision.

Avoid Electron unless a strong technical reason makes it preferable.

The Windows application should feel like a native Windows 11 utility.

## 8.3 Internal engine integration

The existing implementation may contain Python host processes and C# audio or Wi-Fi helpers.

Initially preserve working components.

Create an internal orchestration layer that handles:

- Starting helper processes.
- Stopping helper processes.
- Passing validated configuration.
- Receiving structured status messages.
- Receiving diagnostics.
- Monitoring process health.
- Handling crashes.
- Restarting recoverable components.
- Preventing duplicate instances.
- Managing session lifecycle.

If the current host is Python-based, evaluate:

- Bundling a self-contained Python runtime.
- Packaging the host as an internal executable.
- Communicating through authenticated local IPC.
- Gradually migrating suitable components to C# or native libraries.

Do not require users to install Python separately.

Do not perform an unnecessary complete Python-to-C# rewrite before a functioning desktop application exists.

Use named pipes or another appropriate local IPC mechanism where practical.

Keep sensitive control interfaces restricted to the current application and user.

## 8.4 Process lifecycle

When the application starts:

1. Initialize configuration.
2. Check required dependencies.
3. Initialize device discovery.
4. Initialize the internal host.
5. Enumerate audio endpoints.
6. Initialize connection services.
7. Restore trusted devices.
8. Display actual application state.

When the application closes:

- Stop active sessions where appropriate.
- Stop audio capture.
- Stop private hotspot advertisement.
- Release network resources.
- Release audio endpoints.
- Shut down helper processes.
- Restore modified settings where necessary.
- Save relevant preferences.

When minimized to the system tray, allow an active session to continue.

Provide a clear distinction between closing the main window and fully exiting the application.

---

# 9. Windows application information architecture

Implement the following navigation sections.

## 9.1 Overview

The main dashboard.

Display:

- SurroundLink branding.
- Current connection status.
- Nearby devices.
- Trusted devices.
- Active audio session.
- Selected audio source.
- Speaker arrangement.
- Audio mode.
- Start or stop control.
- Primary connection action.

Avoid excessive technical metrics on the primary dashboard.

Technical information belongs in Diagnostics.

## 9.2 My Devices

Display:

- Nearby discoverable devices.
- Previously paired devices.
- Connected devices.
- Offline trusted devices.
- Device names.
- Device type.
- Connection method.
- Speaker role.
- Last known connection state.

Provide actions:

- Connect.
- Disconnect.
- Rename.
- Assign speaker role.
- Forget device.
- View device details.
- Test speaker.

Use real discovered data.

Do not hardcode the Galaxy A16 as the only supported device.

## 9.3 Surround Studio

Create the main spatial audio interface.

Show a top-down representation containing:

- Front laptop.
- Listening position.
- Rear smartphone.
- Optional future speaker positions.

The interface should visually communicate the physical placement of audio devices.

Provide:

- Speaker position assignment.
- Front/rear balance.
- Surround intensity.
- Individual device volume.
- Audio mode selection.
- Speaker test.

If multiple speakers are not implemented, do not show them as available connected devices.

Future functionality may be shown only as explicitly unavailable or omitted.

## 9.4 Audio Mixer

Include:

- Master volume.
- Front volume.
- Rear volume.
- Surround intensity.
- Mute.
- Audio source.
- Output endpoint.
- Real audio level indicators.
- Equalization where implemented.
- DSP profile selection.

All controls must affect actual audio behavior.

Smooth volume changes to prevent clicks and pops.

## 9.5 Calibration

Provide:

- Front speaker test.
- Rear speaker test.
- Combined test.
- Manual timing adjustment.
- Speaker distance settings where supported.
- Saved calibration profiles.
- Synchronization diagnostics.

Clearly explain the limitations of uncontrolled WASAPI loopback.

Do not claim the front playback is adjustable unless the current audio architecture actually permits it.

## 9.6 Connectivity

Provide supported connection modes:

- Automatic private network.
- Windows Mobile Hotspot.
- Phone Hotspot.
- Existing Wi-Fi network.
- Manual IP connection.
- Future USB connection where justified.

Display:

- Current connection method.
- Discovered network interfaces.
- Connection readiness.
- Pairing options.
- Troubleshooting guidance.

Ordinary users should not have to manage IP addresses unless automatic connection is unavailable.

## 9.7 Diagnostics

Provide actual metrics:

- Network RTT.
- Transport status.
- Frames transmitted.
- Frames received.
- Authentication state.
- Sample rate.
- Audio format.
- Playback buffer duration.
- Clock offset.
- Underruns.
- Reconnection events.
- Error history.
- Helper process state.

Separate measured latency from estimated acoustic latency.

Do not create fake real-time graphs.

## 9.8 Settings

Include:

- Appearance.
- Device name.
- Start with Windows.
- Minimize to tray.
- Trusted-device behavior.
- Automatic reconnection preference.
- Default sound mode.
- Default audio endpoint.
- Network preferences.
- Diagnostic settings.
- Reset settings.
- Privacy information.

Startup behavior must be optional and user-controlled.

## 9.9 About

Include:

- SurroundLink by STC.
- Application version.
- Build identifier.
- Copyright information.
- Product description.
- Official website if provided.
- Third-party notices.
- Privacy information.
- License information.
- Support information.

Do not invent a support email or official product website.

---

# 10. Windows visual design direction

The interface must look like a carefully designed native commercial product.

Visual references:

- ASUS GlideX.
- Windows 11 Fluent Design.
- Modern professional audio software.
- Premium hardware companion applications.
- Modern spatial audio configuration utilities.
Do not copy the exact visual appearance of any existing product.

## 10.1 Proposed design palette

Dark background: #111317

Secondary surface: #171A20

Elevated surface: #20252C

Primary text: #F2F5F7

Secondary text: #9DA8B3

Primary accent: #7BD8BF

Active accent: #56BFA2

Border: #30383F

Error color: appropriate restrained accessible red.

Warning color: appropriate accessible amber.

The palette is a proposed starting point.

Adjust it when necessary for contrast and consistency.

## 10.2 Typography

Use appropriate Windows-native typography, preferably Segoe UI Variable or another available properly licensed native font.

Establish a consistent hierarchy:

- Page titles.
- Section titles.
- Primary controls.
- Body text.
- Secondary information.
- Technical labels.
- Numerical metrics.

Avoid enormous headings that waste application space.

## 10.3 Layout

Preferred desktop layout:

- Compact title bar.
- Left navigation rail.
- Main content workspace.
- Context-specific settings panels.
- Persistent connection or playback state where useful.

Use intentional whitespace.

Avoid making every individual element a separate rounded card.

Avoid dashboard layouts consisting exclusively of repetitive boxes.

Use appropriate visual hierarchy and grouping.

## 10.4 Motion design

Animations should be restrained and functional.

Implement transitions for:

- Device discovery.
- Connection establishment.
- Connection approval.
- Session start.
- Audio activity.
- Device assignment.
- Navigation changes.
- Connection interruption.
- Reconnection.

Use easing and smooth state transitions.

Support reduced motion.

Do not render expensive animations continuously when minimized or inactive.

Do not allow visual animations to affect audio processing performance.

## 10.5 Real audio visualization

Where audio meters are shown, derive them from actual PCM samples.

Possible visualizations:

- RMS level.
- Peak level.
- Front audio activity.
- Rear audio activity.
- Device playback state.
- Simplified waveform.
- Audio balance.

Do not simulate random waveforms and present them as real audio.

## 10.6 Application branding

Create original SurroundLink branding assets.

Suggested logo concept:

- Two linked sound-wave elements.
- Subtle reference to front and rear sound.
- Clean recognizable silhouette.
- Suitable for both large branding and small taskbar icons.

Create:

- Windows application icon.
- Android adaptive launcher icon.
- Notification icon.
- System tray icon.
- Monochrome icon variation.
- Application wordmark.

Use original vector assets.

Do not use copyrighted ASUS branding.

---

# 11. Android application complete modernization

The existing Android application is functional at the prototype level but its interface is too plain.

Redesign it completely while preserving the actual networking, encryption, AudioTrack and synchronization implementations.

Use:

- Kotlin.
- Jetpack Compose.
- Material 3.
- Appropriate Android lifecycle management.
- Native animations.
- Proper edge-to-edge rendering.
- Consistent SurroundLink design language.

If the existing application uses a different working architecture, migrate the presentation layer carefully rather than discarding the receiver engine.

Maintain the existing package identifier unless a migration is necessary and documented.

Preserve app data where possible during development upgrades.

## 11.1 Android onboarding

Create an appropriate first-launch experience.

Explain:

- What SurroundLink does.
- How the phone becomes a wireless speaker.
- How to connect to the Windows application.
- How to position the phone.
- Why particular permissions are required.

Use concise explanations and original illustrations.

Avoid making users navigate unnecessary onboarding pages.

Provide a skip option for nonessential guidance.

## 11.2 Home screen — disconnected state

Display:

- SurroundLink logo.
- Product branding.
- Current connection state.
- Discoverable control.
- Nearby computers.
- Trusted computers.
- Primary connect action.
- QR scanning.
- Other connection options.

The visual design should make the phone feel like an active cross-device companion rather than a basic technical network client.

Use a subtle animated device discovery illustration.

Animation must stop or reduce when discovery is inactive.

Do not show nonexistent nearby devices.

If nothing is discovered, provide helpful instructions.

## 11.3 Discoverable mode

Add a clear discoverable control inspired by ASUS GlideX.

When enabled:

- The Android device becomes discoverable through supported local connection mechanisms.
- The application advertises a suitable device identifier.
- The Windows application can detect the device.
- Incoming connection requests can be presented.

When disabled:

- Stop unnecessary advertisements.
- Respect existing active sessions according to documented behavior.
- Do not permit new unauthorized connections.

Discoverability does not mean publicly exposing the device over the internet.

## 11.4 Device approval screen

When the Windows application requests a connection, show:

- Host computer name.
- Device illustration.
- Connection type.
- Requested audio role.
- Approve button.
- Reject button.
- Optional trusted-device preference.

Do not accept an unknown device automatically.

Previously trusted devices may reconnect according to user-configured policy.

Provide a way to revoke trust.

## 11.5 Connected home screen

Once connected, present a premium active speaker interface.

Include:

- Connected computer name.
- Assigned speaker role.
- Real connection status.
- Current sound profile.
- Speaker volume.
- Mute.
- Playback state.
- Connection quality.
- Disconnect.
- Calibration shortcut.

Use a prominent spatial speaker visualization.

Use restrained animated audio rings or a real audio waveform when audio is playing.

The visual state must reflect actual playback.

If buffering or reconnecting, display the correct state.

## 11.6 Devices screen

Display:

- Trusted Windows computers.
- Discovered computers.
- Connected computer.
- Last connected information.
- Connection preferences.

Provide:

- Connect.
- Disconnect.
- Forget.
- Rename where supported.
- View details.

## 11.7 Audio controls

Provide:

- Rear speaker volume.
- Mute.
- Supported local gain adjustments.
- Manual delay calibration.
- Test tone.
- Current sound profile.

If the Windows host controls a particular setting, send the relevant authenticated control message.

Do not duplicate settings that cannot be synchronized properly.

## 11.8 Connection options

Provide understandable user-facing options:

- Connect automatically.
- Scan QR code.
- Connect through phone hotspot.
- Connect through computer hotspot.
- Connect through existing Wi-Fi.
- Manual connection.

Display technical IP address information only when necessary.

## 11.9 Android settings

Include:

- Discoverability.
- Automatic reconnection.
- Trusted computers.
- Device name.
- Appearance.
- Background playback.
- Notification preferences.
- Diagnostics.
- Privacy.
- About SurroundLink.

Use a modern settings layout.

Avoid plain unstyled text inputs occupying the entire application.

## 11.10 Android navigation

Use a suitable bottom navigation structure.

Suggested destinations:

- Home.
- Devices.
- Settings.

Provide additional audio and calibration screens through contextual navigation.

Do not overload the bottom navigation with rarely used screens.

## 11.11 Android visual design

Use the same SurroundLink visual language as Windows.

Design principles:

- Dark premium surfaces.
- Restrained teal accent.
- Clear typography.
- Modern iconography.
- Meaningful visual hierarchy.
- Intentional spacing.
- Edge-to-edge composition.
- Adaptive screen layouts.
- Functional motion.
- Appropriate touch targets.

Support different Android screen sizes.

Respect display scaling and accessibility text sizes.

Use proper content descriptions.

Do not copy the appearance of Samsung or ASUS proprietary applications.

## 11.12 Background playback

Preserve and verify the foreground playback service.

The user must be able to:

- Lock the smartphone.
- Turn off the display.
- Continue listening.
- Minimize the application.
- Reopen the application without losing session state.

Provide a persistent appropriate notification displaying:

- Connected host.
- Playback status.
- Disconnect or stop action.
- Relevant mute or playback controls where supported.

Use platform-compliant service behavior.

---

# 12. GlideX-inspired connectivity architecture

Implement a unified connection manager.

The user should interact with a single connection experience regardless of the underlying network provider.

Possible providers:

- ExistingNetworkProvider.
- WindowsPrivateNetworkProvider.
- WindowsMobileHotspotProvider.
- AndroidHotspotProvider.
- ManualConnectionProvider.
- FutureUsbConnectionProvider.

Provider implementation names may be adapted to the existing codebase.

Each provider should expose:

- Availability.
- Capability status.
- Connection preparation.
- Network discovery.
- Connection lifecycle.
- Cancellation.
- Diagnostics.
- Error information.
- Cleanup.

The audio engine should not require major modifications when switching network providers.

---

# 13. Automatic device discovery

Implement a device discovery mechanism comparable to GlideX from the user's perspective.

Evaluate:

- mDNS.
- DNS-SD.
- Android Network Service Discovery.
- UDP-based local discovery.
- Bluetooth Low Energy-assisted discovery as an optional future enhancement.

Prefer standard protocols where practical.

Discovery should include:

- Device identifier.
- Device display name.
- Device type.
- Protocol compatibility.
- Available connection capabilities.
- Appropriate control endpoint information.

Do not broadcast pairing secrets.

Do not expose sensitive configuration.

Important:

Ordinary mDNS and UDP discovery require suitable network reachability.

They do not automatically discover devices across unrelated networks.

For devices that are not already connected to a common local network, the application must first establish a private wireless connection or use a suitable out-of-band discovery mechanism.

Do not promise cross-network discovery that the implemented technology cannot perform.

---

# 14. Bluetooth-assisted discovery

Investigate Bluetooth Low Energy as a potential way to improve the GlideX-like experience.

Possible future workflow:

1. Android advertises a SurroundLink service through BLE.
2. Windows detects the nearby Android device.
3. User selects the device.
4. Devices exchange authenticated connection-bootstrap information.
5. A suitable private Wi-Fi or hotspot connection is established.
6. Audio is transported through Wi-Fi.

Bluetooth would primarily assist discovery and connection bootstrap.

Do not use BLE as the primary high-quality PCM audio transport.

Do not assume that all Windows and Android devices permit identical BLE advertisement and discovery behavior.

Verify current platform permissions and hardware capabilities.

Implement this only after the fundamental Wi-Fi audio path works.

Document if deferred.

---

# 15. Router-free connection requirement

The original mandatory requirement remains unchanged.

SurroundLink must support hotspot-like wireless connectivity without requiring an existing shared external Wi-Fi router.

Preferred experience:

- Discover device.
- Establish private wireless connection.
- Authenticate.
- Start streaming.

Where operating systems require user approval, present clear system-compatible prompts.

Do not bypass Wi-Fi permissions or OS security restrictions.

## 15.1 Existing blocked Wi-Fi Direct implementation

The previous result:

The Windows Wi-Fi Direct publisher reached the group-owner start call but did not produce an SSID within 25 seconds.

Inspect:

- Publisher lifetime.
- WinRT event callbacks.
- Publisher status.
- Actual error codes.
- Legacy access-point settings.
- Autonomous group-owner settings.
- Adapter capabilities.
- Driver state.
- Conflicts with Windows Mobile Hotspot.

Do not merely increase the timeout and repeat indefinitely.

## 15.2 Phone hotspot fallback

Provide this as a first-class usable product mode.

Workflow:

1. Smartphone creates its ordinary hotspot.
2. Windows connects to the hotspot.
3. SurroundLink Windows host discovers its actual local network address.
4. Android discovers or connects to the host.
5. Applications authenticate.
6. Audio streaming starts.

The phone remains the audio receiver even though it owns the network.

Ensure the Android implementation supports hotspot-owner networking.

## 15.3 Windows Mobile Hotspot fallback

Provide a guided Windows hotspot connection mode.

Use supported APIs where permitted.

If automatic activation is unavailable, guide the user through native Windows settings.

Detect the resulting network state and resume the connection workflow.

## 15.4 Existing Wi-Fi

Provide seamless automatic discovery for computers and smartphones already connected to a suitable common Wi-Fi network.

This should be the easiest mode for initial integration testing.

It does not replace the router-free requirement.

## 15.5 Internet concurrency

Whenever supported, maintain the laptop's existing internet access while a local audio session is active.

Test actual Dell hardware.

Do not guarantee Wi-Fi concurrency on every adapter.

Inform users when a particular connection mode may interrupt internet access.

---

# 16. Trusted-device system

Implement persistent trusted-device relationships.

Requirements:

- Initial explicit pairing.
- Secure device identity.
- Trusted-device record.
- Authenticated reconnection.
- User-controlled automatic reconnection.
- Ability to revoke trust.
- Ability to forget devices.
- Secure storage of credentials.

Windows should use appropriate platform-provided protected credential storage.

Android should use Android Keystore or other appropriate secure storage.

Do not store persistent authentication secrets as plain text in ordinary configuration files.

Do not trust devices solely because they advertise the same display name or IP address.

---

# 17. Connection state and lifecycle

Implement explicit connection and playback states.

Suggested connection states:

- Idle.
- Discovering.
- DeviceFound.
- AwaitingApproval.
- PreparingNetwork.
- Connecting.
- Authenticating.
- Negotiating.
- Synchronizing.
- Connected.
- Reconnecting.
- Disconnecting.
- Error.

Suggested playback states:

- Idle.
- Preparing.
- Buffering.
- Playing.
- Paused.
- Recovering.
- Stopping.
- Error.

Both desktop and mobile interfaces must reflect these states accurately.

Examples:

If a device is discovered but not authenticated, do not show Connected.

If authenticated but not receiving audio, do not show Playing.

If the network is connected but audio is buffering, show Buffering.

If the session fails, provide an actionable error.

---

# 18. Audio engine preservation

Preserve the current verified components:

- WASAPI audio capture.
- Existing rear-channel DSP.
- PCM encoding.
- Existing authenticated transport.
- Existing encryption.
- Existing clock synchronization.
- Existing Android frame parser.
- Existing AudioTrack playback.
- Existing test fixtures.

Do not unnecessarily replace TCP transport immediately.

The existing encrypted TCP transport has passed real loopback tests.

First benchmark physical cross-device behavior.

If latency or head-of-line blocking becomes problematic, evaluate a UDP-based real-time transport through a documented engineering decision.

Do not remove working security mechanisms to simplify connectivity.

---

# 19. Audio modes

Implement actual selectable audio modes.

## Mirror

Send ordinary audio to the smartphone.

Use for connectivity testing and basic synchronized audio.

Do not describe this as genuine surround.

## Cinema

Use the existing stereo ambience extraction and suitable rear processing.

Prioritize dialogue clarity.

## Anime

Use suitable tuning for dialogue, music and spatial effects.

## Gaming

Prioritize low latency.

Clearly explain limitations if the front audio is uncontrolled.

## Music

Preserve stereo characteristics and apply conservative rear ambience enhancement.

## Natural

Use minimal processing.

## Custom

Expose implemented adjustable DSP parameters.

## Native Surround

Add when actual discrete multichannel routing is implemented.

Do not present stereo upmixing as native 5.1 or 7.1.

Every selectable preset must modify real audio processing parameters.

---

# 20. First end-to-end audio verification

Do not let UI development replace the critical physical audio test.

The Galaxy A16 already has the Android debug APK installed.

Use the existing authorized ADB connection when available.

If necessary, ask the owner to:

- Enable the phone hotspot.
- Connect Windows to the hotspot.
- Open SurroundLink.
- Approve the incoming connection.
- Confirm audible playback.

Keep required manual actions minimal.

Verify sequentially:

1. Windows host starts.
2. Android establishes the network connection.
3. Authentication succeeds.
4. Protocol negotiation succeeds.
5. Clock synchronization succeeds.
6. PCM transmission begins.
7. Android receives encrypted audio.
8. Android decrypts audio.
9. AudioTrack receives samples.
10. Physical smartphone speaker produces audible sound.

Use original synthetic audio test signals.

Test:

- Mirror mode.
- Rear surround mode.
- Rear volume.
- Mute.
- Audio mode changes.
- Disconnect.
- Reconnection.
- Screen-off playback.

Do not claim audible playback solely from successful packet reception.

---

# 21. Audio synchronization

The product must eventually provide synchronized front and rear playback.

Preserve existing timing logic.

Measure actual:

- Network RTT.
- Clock offset.
- Buffer duration.
- Audio frame timing.
- Android playback timestamps.
- Windows output timing.
- Underruns.
- Long-session drift.

Keep the manual delay adjustment available.

Important limitation:

Ordinary WASAPI loopback capture does not independently control the timing of the original laptop playback.

If the current implementation uses loopback while the original audio plays immediately, it must be clearly identified as a limited synchronization mode.

Implement a controlled playback pipeline for reliable synchronization testing.

Do not introduce experimental kernel drivers merely to complete this UI modernization phase.

Prepare the architecture for future controlled system-wide audio routing.

If a virtual audio endpoint is implemented later, follow documented Windows driver development and signing requirements.

Do not disable Secure Boot or signature enforcement.

---

# 22. System tray integration

The Windows application should behave like a real installed companion utility.

Create an original system tray icon.

Provide context menu actions:

- Open SurroundLink.
- Start session.
- Stop session.
- Connected devices.
- Mute.
- Connection status.
- Settings.
- Exit.

Only expose actions that are currently valid.

Provide notifications for:

- Incoming connection.
- Device connected.
- Device disconnected.
- Connection lost.
- Reconnection completed.
- Audio initialization failure.

Notifications should be helpful rather than excessive.

Respect user notification preferences.

---

# 23. Windows installer and packaging

Produce a real installable Windows application.

Evaluate:

- MSIX.
- Inno Setup.
- WiX Toolset.
- Appropriate .NET self-contained distribution.

Select the packaging mechanism that supports the actual runtime architecture.

The installer should package:

- SurroundLink.exe.
- Required .NET runtime where applicable.
- Existing internal host components.
- Required audio helpers.
- Required network helpers.
- Icons.
- Necessary libraries.
- License notices.
- Documentation.

The user must not have to separately install Python or run development scripts.

The installation should provide:

- Product name.
- STC publisher branding.
- Installation directory.
- Start Menu shortcut.
- Optional desktop shortcut.
- Uninstaller.
- Appropriate version information.

Add automatic startup only as an explicit option.

Do not install unnecessary background services.

Do not create broad firewall exceptions.

If firewall access is necessary, use appropriately scoped rules and document them.

Produce a portable distribution where practical.

Target output artifacts:

- SurroundLink-Setup-x64.exe
- SurroundLink-Windows-x64.zip

If MSIX is selected, provide the corresponding actual package artifact.

Do not create an installer that merely points to missing development files.

Test installation and uninstallation in an appropriate environment.

Do not claim the installer is code-signed unless a valid signing operation has been performed.

Document SmartScreen and signing limitations for unsigned development distributions.

---

# 24. Android APK packaging

Generate an updated Android debug APK for hardware testing.

Target artifact:

SurroundLink-Android-debug.apk

Prepare a release build configuration.

Use the existing application identifier where practical.

Add:

- Original adaptive application icon.
- Application label.
- Version name.
- Version code.
- Appropriate splash screen.
- Foreground notification branding.

Verify:

- APK builds.
- APK signature.
- Installation compatibility.
- App launch.
- Upgrade over the previous debug build where compatible.
- Connection screen behavior.
- Actual audio receiver operation.

Do not claim production signing without the owner's authorized signing credentials.

Do not commit keystores or private signing information.

---

# 25. Application startup experience

The installed applications should provide a coherent onboarding workflow.

## Windows first launch

Display:

- Brief welcome.
- Product explanation.
- How to obtain the Android companion.
- Add speaker action.
- Guided connection options.

If no official download location is configured, do not invent one.

Use actual available release information or documented installation instructions.

## Android first launch

Display:

- Welcome.
- Discoverability explanation.
- Connect to computer.
- Scan QR code.
- Other connection options.

Request permissions contextually.

Do not request every possible permission immediately.

---

# 26. Security and privacy

Maintain the existing authenticated and encrypted communication.

Review:

- Session authentication.
- Device identity.
- Secure pairing.
- Replay protection.
- Session key handling.
- Input validation.
- Network packet bounds.
- Local IPC security.
- Trusted-device storage.
- Temporary hotspot credentials.
- Diagnostics sanitization.

Do not:

- Transmit audio through an external server.
- Record audio by default.
- Upload audio.
- Create mandatory accounts.
- Add unnecessary analytics.
- Expose the host publicly.
- Log private keys.
- Log hotspot passwords.
- Log session secrets.

Show the user when system audio capture is active.

Ensure disconnecting stops unnecessary capture and transmission.

---

# 27. Testing requirements

Run existing tests before substantial modifications.

Establish a baseline.

After modifications, run relevant tests again.

Preserve the seven passing host tests.

Add tests for:

- Desktop application state management.
- Internal helper process orchestration.
- Configuration persistence.
- Device discovery.
- Trusted-device management.
- Connection state transitions.
- Protocol compatibility.
- UI-to-engine control integration.
- Android application lifecycle.
- Audio setting changes.
- Disconnect handling.
- Reconnection.
- Installer packaging.

Perform visual QA using actual running applications.

Inspect:

- Windows window resizing.
- Windows display scaling.
- Android edge-to-edge rendering.
- Android different screen sizes.
- Accessibility text scaling.
- Dark theme contrast.
- Loading states.
- Empty states.
- Error states.
- Active playback state.
- Connection request state.

Do not treat screenshots of a static mockup as proof that the application is working.

---

# 28. Visual quality assurance

This is a major requirement.

The existing mobile app looks too plain.

The new design must demonstrate professional product design quality.

Before considering UI work complete:

1. Launch the real Windows application.
2. Capture actual screenshots.
3. Launch the actual Android application.
4. Capture actual screenshots using available Android development tools.
5. Inspect screenshots for layout and visual defects.
6. Correct typography, spacing and alignment.
7. Correct unnecessary box-heavy design.
8. Correct inconsistent components.
9. Verify all visible controls work.
10. Test empty, connected and error states.

Compare the finished experience against the qualitative polish of GlideX and premium cross-device software.

Do not use a generic template without customization.

Do not overuse:

- Glassmorphism.
- Neon gradients.
- Excessive rounded cards.
- Giant headings.
- Random decorative icons.
- Excessive glow.
- Unnecessary animations.

The product should appear coherent, mature and intentional.

Store screenshots in an appropriate documented directory.

Suggested location:

docs/screenshots/windows/

docs/screenshots/android/

Ensure screenshots do not reveal credentials or sensitive pairing information.

---

# 29. Repository and project structure

Preserve existing repository organization where reasonable.

Extend it with the required application components.

Suggested architecture:

```text id="sl821"
Surround-Link/
├── windows/
│   ├── SurroundLink.Desktop/
│   ├── SurroundLink.Core/
│   ├── SurroundLink.Audio/
│   ├── SurroundLink.Network/
│   ├── SurroundLink.Services/
│   └── tests/
├── android/
│   ├── app/
│   ├── audio/
│   ├── network/
│   └── ui/
├── host/
├── shared/
├── assets/
│   ├── branding/
│   └── icons/
├── installer/
├── scripts/
├── tests/
├── docs/
│   ├── decisions/
│   └── screenshots/
├── artifacts/
├── AGENTS.md
├── AI_CONTEXT.md
├── AI_HANDOVER.md
├── PROJECT_STATUS.md
├── IMPLEMENTATION_PLAN.md
├── README.md
└── CHANGELOG.md
```

Adapt this to the actual codebase.

Do not create empty unnecessary modules merely to match the proposed structure.

---

# 30. AI documentation and persistent context

Maintain the existing continuity system.

Mandatory files:

- AGENTS.md
- AI_CONTEXT.md
- AI_HANDOVER.md
- PROJECT_STATUS.md
- IMPLEMENTATION_PLAN.md
- docs/MASTER_SPECIFICATION.md

Create or update:

- docs/DESIGN_SYSTEM.md
- docs/UI_UX_GUIDELINES.md
- docs/WINDOWS_APPLICATION.md
- docs/ANDROID_APPLICATION.md
- docs/CONNECTION_EXPERIENCE.md
- docs/NETWORKING.md
- docs/BUILD_GUIDE.md
- docs/RELEASE_GUIDE.md
- docs/TEST_RESULTS.md
- docs/KNOWN_ISSUES.md
- docs/HARDWARE_COMPATIBILITY.md
- docs/DEPENDENCY_LICENSES.md

Store the new product modernization requirements in:

docs/PRODUCT_MODERNIZATION_SPEC.md

Record the GlideX-inspired product experience separately from low-level implementation details.

Do not overwrite existing product requirements.

## 30.1 AI_HANDOVER.md

Continuously record:

- Current development objective.
- Actual completed work.
- Current implementation state.
- Modified files.
- Working build commands.
- Actual test results.
- Hardware verification.
- UI implementation state.
- Packaging state.
- Design decisions.
- Known limitations.
- Blockers.
- Exact next steps.

## 30.2 AI_CONTEXT.md

Keep this concise and useful for future AI agents.

Avoid duplicating the entire master specification.

Reference specific documents.

## 30.3 PROJECT_STATUS.md

Maintain separate statuses for:

- Implemented.
- Build tested.
- Unit tested.
- Integration tested.
- Hardware verified.
- Visually verified.
- Blocked.
- Planned.

Do not claim production readiness merely because a Windows executable or Android APK exists.

## 30.4 IMPLEMENTATION_PLAN.md

Update the roadmap to include:

- Desktop application.
- Android modernization.
- Device discovery.
- Trusted devices.
- Hotspot fallback.
- Real audio verification.
- Synchronization.
- Packaging.
- Product release.

## 30.5 Credit efficiency

Record failed approaches.

Record working approaches.

Do not repeatedly scan the entire repository.

Do not repeatedly regenerate working source.

Use targeted tests.

Update documentation incrementally.

Future agents should continue from actual project files rather than needing access to chat history.

---

# 31. Development execution order

Follow a practical incremental sequence.

## Phase A — Inspection and baseline

- Verify Git state.
- Read continuity documents.
- Inspect existing implementation.
- Run existing tests.
- Verify current Android build.
- Record baseline.

## Phase B — Desktop foundation

- Select native Windows framework.
- Create the standalone desktop application.
- Integrate existing host and helpers.
- Implement real application state management.
- Implement primary controls.
- Implement process lifecycle.

## Phase C — Shared design system

- Establish original branding.
- Create application icons.
- Define typography.
- Define colors.
- Define spacing.
- Define components.
- Define motion behavior.

## Phase D — Android modernization

- Redesign home.
- Redesign discovery.
- Redesign pairing.
- Redesign connected state.
- Add device management.
- Add settings.
- Preserve audio engine.
- Build and install updated APK.

## Phase E — Cross-device connection

- Implement automatic discovery where reachable.
- Implement pairing workflow.
- Implement trusted devices.
- Implement manual hotspot fallback.
- Implement connection diagnostics.
- Verify actual device communication.

## Phase F — Physical audio verification

- Use a supported wireless connection.
- Verify authenticated transport.
- Verify mirror playback.
- Verify rear playback.
- Verify actual volume controls.
- Verify screen-off playback.
- Measure timing.

## Phase G — Native product integration

- Add system tray.
- Add notifications.
- Add process management.
- Add automatic reconnection.
- Add settings persistence.
- Improve recovery behavior.

## Phase H — Packaging

- Generate standalone Windows executable.
- Generate installable Windows distribution.
- Generate Android APK.
- Verify installation behavior.
- Prepare release documentation.

## Phase I — Visual and functional QA

- Capture actual screenshots.
- Review interfaces.
- Fix defects.
- Test controls.
- Test connection states.
- Test playback.
- Update documentation.

Adjust order where genuine technical dependencies require it.

Do not implement all visual screens as disconnected placeholders before integrating the underlying engine.

Use vertical slices of functioning product behavior.

---

# 32. Git workflow

The owner has already completed GitHub publication.

Continue using:

https://github.com/GKExpo/Surround-Link

Verify:

- Current branch.
- Current remote.
- Current commit.
- Uncommitted changes.

Preserve existing source.

Create meaningful commits after verified milestones.

Suggested examples:

- feat: introduce standalone SurroundLink Windows application
- feat: modernize Android companion interface
- feat: integrate desktop audio host lifecycle
- feat: implement nearby device discovery
- feat: add trusted device management
- feat: support smartphone hotspot connection workflow
- test: verify physical Android audio streaming
- feat: add Windows tray integration
- build: package standalone Windows installer
- docs: update AI handover and modernization status

Only use commit messages that accurately describe implemented work.

Do not force-push.

Do not commit sensitive information.

Push verified milestones according to existing owner authorization.

Do not automatically change repository visibility.

---

# 33. Definition of done

The requested modernization is complete only when:

1. A real standalone Windows application exists.
2. It can be launched as SurroundLink.exe or the equivalent installed application entry point.
3. Normal operation does not require manual development scripts.
4. The desktop interface is polished and functional.
5. The Android interface has been substantially modernized.
6. Both applications share a coherent design identity.
7. Existing working audio components are preserved.
8. Device discovery works in supported network configurations.
9. Connection requests and approvals function.
10. Trusted-device management functions.
11. Real connection states are displayed.
12. At least one physical cross-device audio session has been tested, or its precise remaining blocker is documented.
13. Router-free connectivity has been tested through an appropriate supported method.
14. Actual audio controls affect real audio.
15. Background Android playback is tested.
16. The Windows system tray functions.
17. Windows packaging is produced where technically possible.
18. The updated Android APK is produced.
19. Actual screenshots are available.
20. Existing and new tests are executed.
21. All AI continuity documents are updated.

Do not claim all criteria are satisfied when some remain blocked.

---

# 34. Final development report

At the end of this development session, report:

## Windows Application

- Framework selected.
- Standalone application status.
- Implemented screens.
- Integrated engine components.
- Executable path.
- Installer path where generated.

## Android Application

- UI changes.
- Implemented screens.
- Preserved functionality.
- APK path.
- Installation status.

## Connection Experience

- Automatic discovery.
- Pairing.
- Trusted devices.
- Supported connection modes.
- Router-free verification.

## Audio Verification

- Actual transmitted audio.
- Audible playback.
- Rear processing.
- Volume adjustment.
- Screen-off playback.
- Synchronization measurements.

## Tests

- Baseline tests.
- New tests.
- Passing tests.
- Failed tests.
- Hardware verification.

## Visual QA

- Actual Windows screenshots.
- Actual Android screenshots.
- Corrected visual defects.

## Git

- Current branch.
- Commit.
- Push status.

## Remaining limitations

Precisely identify incomplete functionality.

## AI handover

List updated continuity documents.

## Next tasks

Provide prioritized next development steps.

Do not invent artifact paths, performance measurements or successful test outcomes.

---

# 35. Final execution instruction

Begin actual implementation immediately.

The objective is no longer merely to prove that wireless PCM transmission is theoretically possible.

The objective is to transform the existing prototype into a professional STC software product.

Create a standalone, branded Windows application.

Completely modernize the current Android application.

Deliver a simple cross-device experience inspired by ASUS GlideX.

Implement real device discovery, pairing, trusted devices and connection management wherever technically supported.

Preserve the original router-free connectivity requirement.

Keep the current working audio engine and transport components.

Integrate them into the product rather than unnecessarily rewriting them.

Verify real audio playback between the Dell laptop and Galaxy smartphone.

Create installable software packages.

Inspect the actual running interfaces.

Continuously maintain project documentation for future AI agents.

Do not return only a plan.

Do not build a website instead of a desktop application.

Do not deliver a static UI.

Do not add placeholder controls.

Do not fake audio activity.

Do not repeatedly attempt previously failed operations without new evidence.

Do not prioritize unnecessary features over the core audio experience.

Build a polished, functional proprietary cross-device audio product:

**SurroundLink by STC**

**Your devices. One immersive sound system.**