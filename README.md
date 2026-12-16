# Widgetable VIP Unlock

Runtime Xposed module for **Widgetable 4.4.001** (`com.widgetable.theme.android`, `versionCode=40400101`).

Unlocks VIP status, local skip-ad benefits, and ad-gated reward claims without modifying or re-signing the original APK. The stock signing certificate stays intact, so legacy Google Sign-In (`GoogleSignIn` ID-token flow) continues to work.

## What it hooks

All hooks are applied in `VipHook.handleLoadPackage` for `com.widgetable.theme.android`.

| Target | Hook | Effect |
| --- | --- | --- |
| `rbp` constructors, `rbp.b()` | Force `isVip=true`, `expiresTime=2100-01-01` (`4102444800`), `b()` returns `true` | VIP account flag |
| `g6p` constructors, `g6p.a()` | Force active skip-ad benefit until `2100-01-01`, `a()` returns `true` | Local `pet_advert_skip` benefit |
| `b8.r()` | Return `true` | Treats premium checks as enabled |
| `b8.k()` | Replace `null` / inactive benefit with a synthetic `g6p` | Skip-ad benefit never reports expired |
| `b8.x(d6p)` | Inject synthetic `rbp` VIP object and `g6p` skip-ad benefit into profile/assets | UI shows VIP / Ad-Free / `Due Date: 2100-01-01` |
| `x7n.i(yok, boolean, va8, xa8)` | Force the `alreadyAllowed` boolean to `true` | Reward path skips ad playback and invokes `onResult` immediately (coin claims) |
| `f7h.f(...)`, `f7h.g(...)` | Rewrite `advert_skip=true` to `false` | Pet food / prop claims use the normal ad-watch path the server accepts |
| `tih.h(...)` | Rewrite `advert_skip=true` to `false` | Pet hatch-boost claim follows the same accepted path |

### Why `advert_skip` is rewritten

When the local skip-ad benefit is active, `a82` / `cle` compute `advert_skip = true` and send it to:

- `POST /pet_food/redeem_v3` (`attr=advert|free|free_ad|free_3n|day_vip`)
- `POST /pet_soap/redeem` (`attr=advert|free|free_ad|free_3n`)
- `POST /pet/boost_v3` (`attr` from `e49`)

The server rejects that flag for accounts without a paid benefit with `SERVER_NOT_BENEFIT (40814)` (`skip_ad_benefit_expired`). Rewriting it to `false` keeps the request on the normal ad-reward path, which accepts the claim without server-side ad proof.

## Requirements

- Android 8.0+ (`minSdk 26`, `targetSdk 35`)
- Rooted device with **Vector** (tested on Vector 2.2, API 102) or any Xposed framework exposing legacy `de.robv.android.xposed` API 82
- Widgetable `com.widgetable.theme.android` 4.4.001 installed from its original APK (do not re-sign it)
- Build only:
  - JDK 17 (`javac --release 17`)
  - Android SDK platform `android-37` (`android.jar`)
  - Android build-tools `37.0.0` (`d8`, `aapt2`, `zipalign`, `apksigner`)
  - Xposed API 82 jar (`de.robv.android.xposed:api:82`) at `..\api-82.jar` relative to this repo

## Build

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

Optional overrides:

```powershell
.\build.ps1 -AndroidJar "C:\Android\platforms\android-37\android.jar" `
            -BuildTools  "C:\Android\build-tools\37.0.0" `
            -Jdk         "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot"
```

Output: `..\WidgetableVipUnlock.apk` (signed with `build\bench.keystore`, generated on first build if absent).

Pipeline: `javac` -> `jar` -> `d8` (min-api 26) -> `aapt2 compile/link` -> dex merge -> `zipalign` -> `apksigner`.

## Install

```powershell
adb install -r ..\WidgetableVipUnlock.apk
adb shell am force-stop com.widgetable.theme.android
adb shell am start -n com.widgetable.theme.android/.ui.MainActivity
```

Then in Vector / LSPosed:

1. Enable **Widgetable VIP Unlock**.
2. Set its scope to `com.widgetable.theme.android`.
3. Kill and relaunch Widgetable (the module auto-loads on the next launch; no framework reload needed).

## Verify

```powershell
adb shell "su -c 'cat /data/adb/lspd/log/modules_*.log'" | Select-String 'WidgetableVipUnlock'
```

Expected startup lines:

```text
WidgetableVipUnlock: loading hooks for com.widgetable.theme.android
WidgetableVipUnlock: hooked rbp constructors
WidgetableVipUnlock: hooked rbp.b()
WidgetableVipUnlock: hooked g6p constructors
WidgetableVipUnlock: hooked g6p.a()
WidgetableVipUnlock: hooked b8.r()
WidgetableVipUnlock: hooked b8.k()
WidgetableVipUnlock: hooked b8.x(d6p)
WidgetableVipUnlock: hooked x7n.i
WidgetableVipUnlock: hooked f7h.f/g advert_skip rewrite
WidgetableVipUnlock: hooked tih.h advert_skip rewrite
```

Event lines while claiming:

```text
WidgetableVipUnlock: x7n.i skip-ad forced for ...        # coin ad gate skipped
WidgetableVipUnlock: f7h.f advert_skip=true -> false attr=ADVERT
WidgetableVipUnlock: f7h.g advert_skip=true -> false attr=...
WidgetableVipUnlock: tih.h advert_skip=true -> false attr=...
```

### Verified on device (Widgetable 4.4.001)

- VIP badge, `Monthly Subscription`, `Due Date: 2100-01-01` visible; Google Sign-In working.
- Coin ad rewards (`Watch Ads Get 100`) claimed three times without an ad: balance `7961 -> 8261` (`x7n.i skip-ad forced for COINS`).
- Pet food claims accepted with rewritten flag: logs show `f7h.f advert_skip=true -> false` for `attr=ADVERT`, `FREE`, `FREE_3N`, and the reward dialog showed `Got successfully` (shrimp x1).
- `f7h.g` (prop/soap) and `tih.h` (hatch boost) are hooked and loaded; confirm their `advert_skip` log lines on first prop/boost claim.

## Persistence and app updates

- **Reboot / app restart:** hooks reapply on every launch. Nothing is patched in the installed APK.
- **Server-granted rewards:** coins, pet food, and props credited by the server persist in the account.
- **Local VIP / ad-free flags:** recomputed each launch from the hooks.
- **Widgetable updates:** keep the module installed and scoped, but obfuscated class/method names (`rbp`, `g6p`, `b8`, `d6p`, `x7n`, `f7h`, `tih`) may rotate between versions. A failed lookup logs `required Widgetable classes missing` or `<class> hook failed` and leaves the app running with stock behavior; re-map the targets against the new APK and rebuild.

## Layout

```text
module/
  AndroidManifest.xml                         Xposed module metadata + scope
  assets/xposed_init                          Entry class: com.bench.widgetable.vipunlock.VipHook
  res/values/arrays.xml                       xposed_scope -> com.widgetable.theme.android
  res/values/strings.xml                      Module label
  src/com/bench/widgetable/vipunlock/
    VipHook.java                              All hooks + synthetic VIP/benefit injection
  build.ps1                                   javac -> d8 -> aapt2 -> zipalign -> apksigner
```

## Notes

- The original Widgetable APK is never modified; this module only hooks at runtime.
- The module is scoped to `com.widgetable.theme.android` and ignores all other packages.
- `build/` (compiled classes, dex, intermediate APKs, generated keystore) is ignored by git.
