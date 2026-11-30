| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · **▸ Design & Integration** · [Source Code](../building.md) · [Architecture](../architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Resources

Haptics documentation for each platform and tool; each link names who publishes it. Which export format suits each target is in [Export Formats](README.md#export-formats).

## Android

- [Haptics with PWLE](https://source.android.com/docs/core/interaction/haptics/haptics-pwle) (Android Open Source Project)

The Haptics SDK renders PWLE, and Haptics Studio exports it as an [experimental feature](../../main#experimental-features).

## iOS

- [Core Haptics](https://developer.apple.com/documentation/corehaptics) (Apple)

## Meta Quest

- [Haptics design overview](https://developers.meta.com/horizon/design/haptics-overview/) (Meta)

## PlayStation

Sony's documentation for DualSense haptics is open only to registered PlayStation partners. DualSense haptics take PCM audio, and Haptics Studio exports rendered audio (`.wav`). That export is rendered through the Meta Quest Pro actuator profile and has not been tested on a DualSense. Haptics Studio cannot audition on PlayStation.

## Unity

- [Haptics SDK for Unity](https://developers.meta.com/horizon/documentation/unity/unity-haptics-sdk/) (Meta)

## Unreal Engine

- [Haptics SDK for Unreal](https://developers.meta.com/horizon/documentation/unreal/unreal-haptics-sdk/) (Meta)

## OpenXR

- [xrApplyHapticFeedback](https://registry.khronos.org/OpenXR/specs/1.1/man/html/xrApplyHapticFeedback.html) (Khronos)
- [XR_EXT_haptic_parametric](https://registry.khronos.org/OpenXR/specs/1.1/man/html/XR_EXT_haptic_parametric.html) (Khronos), an extension that is not ratified

## FMOD

- [Haptics Instrument](https://www.fmod.com/docs/2.03/studio/instrument-reference.html#haptics-instrument) (Firelight Technologies)

## Wwise

- [Haptic Clip Player](https://www.audiokinetic.com/en/public-library/2025.1.12_9287/?source=Help&id=haptic_clip_player_plug_in) (Audiokinetic)
