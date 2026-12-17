# AetherFlow

The Android home activity owns navigation and system interactions. The launcher identifies an app by user serial and flattened component, so personal and work installations stay separate. Platform services run only when enabled. Display data is ephemeral. Settings and layout records belong to the app and export through the document picker.

## Module boundaries

The design system defines ink, type and spacing. Liquid Glass samples the same wallpaper used on the home screen, with separate unfiltered type. Sakuga provides touch feedback. Feature modules consume these libraries and delegate Android actions to the activity. Rust receives batches through one UTF-8 JNI entry with explicit success and failure envelopes. Executable fixtures define the shared contract. Android and Rust use the same test inputs.

## Verification

Build evidence, runtime checks and scope limits are separate. The feature matrix records unavailable capabilities. A host test cannot certify a frame budget, a vendor GPU or an OEM default home transition.
