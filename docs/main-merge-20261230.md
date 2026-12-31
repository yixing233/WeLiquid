# 2026-12-30 main integration

- Upstream baseline: `399cfbc` (2026-12-30 15:49:30 +08:00). Includes `c3c42cd` and `995c9de`.
- Use main's separate native quote card/composer implementation, payment/message glass, notification reply implementation, and reorganized settings. Do not combine the previous local quote margin/measurement experiments with the new composer.
- Retain local Moments comment cards: optional layout, author badge, grouped replies, neutral fallback without wallpaper, removal of timeline separators, and transparent image/emoji preview exclusions. The switch is in the Moments settings page and defaults to off.
- Retain layout-time update deferral for native/custom footers and window inset ownership. This is a defensive guard; the reported swipe-quote crash and viewport jitter still require device verification.
- Retain wallpaper source observer deduplication and safe detach handling.
- Resolve duplicate payment classification and test-double declarations introduced by overlapping changes.

Local pre-merge work is preserved in `e39f7c1`. Build artifacts and verification logs stay on F:. No measured frame-rate improvement is claimed by this integration.

Validation: Release assembly and lintVital passed. The regression suite passed through settings/window tests, then resumed from systembar tests after updating the View double for `isInLayout`; all remaining checks passed. Footer present/integration checks passed 533 + 491 assertions. APK alignment, signature, required entries and DEX checks passed (5,436,596 bytes, one DEX, no leaked libxposed API classes). Version: `1.0.0-20261230.main-merge10` / `612301510`.
