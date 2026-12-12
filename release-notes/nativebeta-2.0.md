# HangOwler NativeBeta 2.0

- Ship the native Android app through the verified in-app Orion updater.
- Keep HangOwler App Lock independent of the phone screen lock, with PIN and password unlock options.
- Include the Device section for reviewing active sessions and signing out other devices.
- Verify the signed APK and update integrity before Android installation.

The Update Center state and in-app check/install actions are now wired to the verified Orion updater. This release is built and published only by the NativeBeta 2.0 release workflow.
- Add a manual refresh action to Device sessions so users can reload their active-device list.
- Keep release publication gated on Android compilation, unit tests, and signing-certificate verification.
