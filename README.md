# WeChatPlus

WeChatPlus is an Android LSPosed module project.

## Current development target

- WeChat 8.0.80 (versionCode 3202)
- Modern libxposed API 102
- Android module minimum SDK 27; target SDK 35

## Implemented in this development build

- WeChat 8.0.80 (3202) anti-recall hook based on the MIT-licensed `yylsping/wechat-anti-recall` implementation.
- The hook preserves the original message locally when another participant recalls it and adds a native-style recall notice with a clickable locator.
- Self-recall handling is left to WeChat's native behavior.

## Not yet implemented

Exact message timestamps, persistent recall history integration, image-specific handling, and fully functional independent settings are still under development. The current settings screen contains placeholders for some of these items; do not treat those switches as working features yet.

## Build

GitHub Actions builds the debug APK with `gradle assembleDebug` and uploads the `WeChatPlus-debug` artifact.

## Third-party notices

The anti-recall implementation is derived from `yylsping/wechat-anti-recall`, distributed under the MIT License. The corresponding license text is included at `THIRD_PARTY_LICENSES/wechat-anti-recall-MIT.txt`.


## WCX-derived Moments forwarding

Moments repost media resolution and native context-menu handling are adapted from WCX and
distributed under GPL-3.0. See `THIRD_PARTY_NOTICES.md`, `LICENSE`, and
`THIRD_PARTY_LICENSES/WCX-GPL-3.0.txt` for attribution and license terms.
