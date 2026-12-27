# Third-party notices and research references

## FocusTime (MIT)

The Android Gradle project layout, Gradle wrapper scripts/configuration, dependency version
combination and product-level inspiration were derived from
[rabindra789/FocusTime](https://github.com/rabindra789/FocusTime), licensed under the MIT License.
Its license text is preserved verbatim as `LICENSE-FocusTime-MIT.txt`.

The TimerEngine, TimerController, persistence format, foreground service, notifications,
lock-screen view, capsule overlay, Operit integration, bridge and ToolPkg in this repository are
implemented specifically for FocusIsle. No FocusTime user interface, artwork, watch faces, DND
logic or statistics code was copied.

## Gradle

The Gradle wrapper JAR and launcher scripts are distributed by the Gradle project under the
Apache License 2.0.

## Research references (no code copied)

- [melastore/stanza](https://github.com/melastore/stanza), GPL-3.0: reviewed its documented
  monotonic-wall-clock timer architecture and test ideas before implementing an independent
  state machine.
- [tigerduck-app/live-updates-compat](https://github.com/tigerduck-app/live-updates-compat),
  Apache-2.0: reviewed its notes on how different Android skins read Live Updates. FocusIsle does
  not embed that library and does not send vendor-specific extras; it uses AndroidX public
  notification APIs and its own fallback capsule.
- [AAswordman/Operit](https://github.com/AAswordman/Operit): public documentation for Workflow
  Intent triggers, ToolPkg manifest / registration / network / files APIs. The companion ToolPkg
  was written against those documented interfaces.

## AndroidX, Jetpack Compose, Kotlin and kotlinx.serialization

These runtime dependencies are obtained from Google Maven and Maven Central under their
respective open-source licenses (predominantly Apache License 2.0).
