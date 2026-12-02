# AGENTS.md — instructions for AI agents working on BusyCall

BusyCall is a **SIP softphone for keypad ("dumb") Android phones** that also
works on touchscreen phones. It is a **fork of
[baresip-studio](https://github.com/juha-h/baresip-studio)**: the backend
(SIP, audio, accounts, calls) is upstream's; **we build only the UI.**

**Read these first, in order:**
1. **[Flip-DumbPhoneGuide AGENTS.md](https://github.com/Ben-Showalter/Flip-DumbPhoneGuide/blob/main/AGENTS.md)**,
   the house rules for every keypad-phone app. They all apply here, except the
   three deviations in §3 below.
2. `PLAN.md`: what we're building and why.
3. This file: BusyCall-specific rules.

If a rule here conflicts with your habits, this file wins. If a human in the
task says otherwise, the human wins, and you update this file in the same PR.
When you learn a new device quirk, add it to **the guide** (its "Keeping this
guide alive" section), not only here.

---

## 0. The rules that matter most

1. **Don't write calling code. Don't rewrite the backend.** SIP, registration,
   audio, codecs, DTMF, call state, accounts, contacts lookup, call history and
   Telecom integration all come from the upstream backend (§2). If you're about
   to parse SIP, open a socket, or add a JNI call, stop: find the upstream
   function instead.
2. **Backend changes are small and recorded.** Any edit to an upstream file is
   the smallest change that works, is listed in `UPSTREAM.md` (file, why,
   upstream PR if offered), and never mixes with UI work in the same commit.
   Merging upstream releases must stay easy.
3. **One softkey only: Options.** It's on the right by default; the first MENU
   press (Sonim's left MENU key) moves it to the left for good (§4). The other
   softkey does nothing on every screen. Nothing may depend on it.
4. **Every action works three ways:** a physical key, D-pad focus + OK, and touch.
5. **A call can always be ended**, whatever END does on a given phone: the
   in-call screen always has an on-screen **End** button (the red centre of the
   D-pad ring, which OK presses). There is no Options menu in a call: the
   softkey is **Home** (owner's decision, 2026-11-20).
6. **No vendor special cases.** No `if (server is Grandstream)`. A setting other
   systems can use too, or a note in `docs/PBX-NOTES.md`.
7. **Options holds only what isn't on screen** (settings, lists elsewhere): never
   an item that repeats an on-screen button or key (owner, 2026-11-20).

## 0a. The name is not final

"BusyCall" is a working name. Keep a rename to a one-file change:

- The visible name appears only as `@string/app_name` (and strings that use it
  as a placeholder). Never hard-code it in layouts, Kotlin, or log tags.
- The link scheme (`busycall:`), the setup-page file name, and the GitHub repo
  used by the update checker are constants in `AppIdentity.kt`, nowhere else.
- **Never change `applicationId`** (`com.busycall.app`), even if the
  visible name changes. Phones would have to uninstall and lose their settings.
- If the scheme changes, the parser keeps accepting every old scheme.

## 1. Before you start a task

- [ ] Restate the acceptance criteria in the PR description.
- [ ] Find the screen in `PLAN.md §5` and in the previews. Not there? **Stop and
      ask.** Don't invent screens.
- [ ] Check whether upstream already does it (`grep` the backend) before writing
      anything that isn't UI.
- [ ] A new dependency needs a one-paragraph reason in the PR. **No Google Play
      Services or Firebase, ever** (guide §5).

## 2. Repository map

```
app/src/main/kotlin/
├── com/tutpro/baresip/      UPSTREAM BACKEND. Keep its package name so merges work.
│   ├── Api.kt               JNI into libbaresip
│   ├── BaresipService.kt    registrations, calls, audio, notifications
│   ├── UserAgent.kt Account.kt Call.kt CallHistory.kt Contact.kt Config.kt Codec.kt
│   ├── ConnectionService.kt InCallService.kt BootCompletedReceiver.kt …
│   └── (upstream *Screen.kt / MainActivity / Theme: DELETED; list them in UPSTREAM.md)
└── <our.package>/           OUR UI. Android Views only.
    ├── bridge/              The ONLY code that touches com.tutpro.baresip. Turns its
    │                        state (incl. Compose mutableStateOf) into StateFlows and
    │                        plain Kotlin types: NumberStatus, CallUi, ContactUi.
    ├── keys/                KeyRouter: the ONLY place that reads keycodes and scan codes
    ├── ui/                  FlipBaseActivity, footer, SystemBars, focus drawables, menus
    ├── home/ dialer/ contacts/ call/ calllog/ numbers/ settings/ blocking/
    │                        home/ is also the call log; calllog/ holds Call details
    └── update/              Self-update from GitHub Releases (from FlipWeather)
distribution/                libbaresip static libs + headers. Not in git: downloaded by
                             gradle/native-libs.gradle.kts from the release that
                             .github/workflows/native-libs.yml builds (BUILDING.md)
libbaresip-android/          upstream JNI glue (CMake). Don't edit.
docs/                        UX-SPEC.md, SPIKES.md, PBX-NOTES.md, DEVICES.md
UPSTREAM.md                  upstream version we're on + every change to upstream files
```

Rules:

- Our code is Kotlin package **`com.busycall.app`**; the Android `namespace` stays
  `com.tutpro.baresip`, so resources are `com.tutpro.baresip.R`. Importing that `R` is
  the one allowed `com.tutpro.baresip` import outside `bridge/`.
- Our resources are all prefixed `bc_` (and styles `Bc…`/`Theme.BusyCall`) so they never
  collide with upstream's.
- Screens are plain `android.app.Activity` (via `ui/FlipBaseActivity`), not AppCompat:
  nothing grabs MENU, and `configChanges` keeps them alive across a flip. "ViewModels" are
  plain Kotlin classes (not androidx `ViewModel`), constructed with a `Bridge` so tests pass
  `FakeBridge`.
- Only `bridge/` imports `com.tutpro.baresip.*`. Screens and ViewModels use
  `bridge/` types only.
- **No Compose UI anywhere in our code.** The backend's `compose-runtime` state
  types are allowed inside `bridge/` only.
- Only `keys/` uses `KeyEvent.KEYCODE_*` or `scanCode`.

## 3. Deviations from the guide (the only three)

| Guide | BusyCall |
|---|---|
| Left softkey = primary action | **Options is the only softkey.** Right by default, left after the first MENU press. The other softkey has no label and no job (consume it, do nothing). |
| Hide the system navigation bar on every screen | Hide it on **keypad** phones. On a phone with **no hardware number keys** (`configuration.keyboard != KEYBOARD_12KEY`), leave it visible: it's their only Back. |
| Unhandled CALL/END reach `super` | **CALL** is handled on the Dialer, Contacts, Home (the call log), Call details and call screens; elsewhere it reaches `super`. **END always reaches `super`**: on a call screen we hang up/decline first, then pass it on (PLAN §3.4). |

Do not add a fourth without the owner's say-so, recorded here.

## 4. Keys (on top of the guide §1)

The full key table is `PLAN.md §3.1`. In code:

- **`keys/KeyRouter`** turns raw events into logical keys: `Digit(c)`, `HoldZero`,
  `Call`, `End`, `Options`, `Back`, `Up`, `Down`, `Left`, `Right`, `Ok`,
  `OuterEnd`, `OuterSpeaker`, `Headset`. Screens react to logical keys only.
- Base it on the guide's `templates/FlipBaseActivity.kt`. Keep the guide's
  pairing rules: act on UP only for a DOWN this window saw, consume the UP of
  every DOWN you consume, consume the whole MENU press.
- **Options side (guide §1, automatic):** start with Options on the right
  (`SOFT_RIGHT`). On the **first `KEYCODE_MENU`**: open Options, set
  `Prefs.optionsOnLeft = true` and `Prefs.menuKeySeen = true`, and redraw every
  footer with "Options" on the left. No prompt. After that, MENU and
  `SOFT_LEFT` open Options; `SOFT_RIGHT` does nothing. Consume the whole MENU
  press (DOWN, UP, repeats) so AppCompat's panel never opens (Sonim XP3800).
  Settings › Advanced can still change the side by hand.
- **Dialer matching (PLAN §3.3):** digits match numbers **and** names by the
  letters on the keys (2=ABC … 9=WXYZ). **There is no letter-typing mode:**
  don't add an abc toggle, a text `inputType`, or a T9 keyboard. The number is a
  plain display (`TextView`) fed by the keypad through `FlipBaseActivity`, so no
  keyboard session ever starts (avoids the E4811 IME bug, guide §3). Matching runs on a
  background thread over a cached index (each name pre-converted to its digit
  string per word); never query ContactsProvider per keypress.
- **Digits from Home or a list open the Dialer on key UP** (guide: "Digits that
  open the dialer act on key UP").
- **Hold 0 for `+`: time it yourself** (guide: don't trust `isLongPress` on Kyocera).
  The same goes for **holding OK or CALL** to call from ★ (`FlipBaseActivity.usesCallHold`,
  700 ms; inside menus `Menus.show(onHold = …)`).
- **In a call, the D-pad is the ring:** ▲ Speaker · ◀ Mute · ▶ Hold/Resume/Swap ·
  ▼ Call options (Add a call · Transfer… · Park; Transfer with two calls) · OK = End (Park on
  a call to the park number). The screen claims those keys (`claimsKey`), so focus never moves.
- **Clear arrives as `BACK`.** In the number field: delete a digit while there is
  one; at an empty field, go back.
- **BACK never hangs up and never declines.** On an incoming call it silences the
  ringer. In a call it leaves the screen and an "On call · 03:42" bar stays on
  every screen until the call ends; OK on that bar returns to the call.
- **END:** if a call is ringing or active, decline/hang up on DOWN, then
  `return super.dispatchKeyEvent(event)` for both DOWN and UP. Never consume
  END. Outside a call, don't look at END.
- **On Kyocera, END arrives as HOME** (found by the Pure Speech HMDM dialer; upstream's calls
  are Telecom self-managed, so Android never treats END as "end call"). The call screens hang
  up / decline in **`onUserLeaveHint`** (`FlipBaseActivity.onLeftByKey`), only on keypad phones
  and only when BusyCall didn't open something itself (`startActivityForResult` marks those:
  the Home softkey, + Call, Transfer). Rule in `CallScreenRules.leavingEnds`.
- **Backstop: a call screen destroyed from outside ends its call** (the Pure Speech dialer's
  `onDestroy` finding: Kyocera's END can close the window without onKeyDown, onBackPressed or
  onUserLeaveHint). Our own closes go through `finish()`, which `FlipBaseActivity` marks;
  anything else → `onClosedFromOutside()` → hang up / decline (`CallScreenRules.closedEnds`).
- **END's scan code wins:** `KeyRouter` maps scan code 107 (Linux `KEY_END`) to `End` whatever
  keycode it arrives with, so END sent as BACK hangs up while **Clear (BACK) never does**.
  Never hang up on plain BACK. Settings › Key log shows what each key sent (`keys/KeyLog`,
  never which digit).
- **END in other apps is left alone** (owner, 2026-11-20). `keys/EndKeyService` (accessibility)
  only acts on a real `KEYCODE_ENDCALL` (ringing → decline, call screen → hang up), shows the
  last END/HOME it saw in Settings, and keeps BusyCall alive: while it runs, upstream's status
  notification is off (`Bridge.setKeptAlive`, UPSTREAM.md).
- **Opening BusyCall during a call shows the call** (owner, 2026-11-20): when BusyCall comes to
  the front (`FlipBaseActivity` start count 0 → 1), In call (or Incoming while ringing) opens
  unless it's already the screen (`CallScreenRules.onAppOpened`). Moving between BusyCall's
  own screens never jumps. **Every new outgoing call opens In call**, however it started
  (`CallRouter.onOutgoingCall`, an upstream hook, UPSTREAM.md).
- **On-screen keypad:** only on phones with no hardware number keys (§3). On a
  keypad phone the Dialer never draws it.
- **Outer END / outer Speaker** (scan codes in the guide's `docs/keys.md`): act
  only during a call or incoming call, and only with the screen on.
- **Unknown keys:** show the code on screen (guide §7). When a phone sends
  something new for CALL, END or a softkey, add it to `KeyRouter` with a comment
  naming the phone, and add it to the guide's `docs/keys.md`.

## 5. Touch support

- Every tappable view is also focusable, and every focusable view is tappable.
- Touch targets ≥ 40 dp tall at 240×320 (48 dp where there's room). Call,
  Answer, Decline and End call fill the full width.
- **On-screen dial pad**: only when there are no hardware number keys.
- **The footer "Options" label is a real button.**
- No swipe or gesture is ever required. Answer is a button, never a swipe.

## 6. Multiple numbers

- Every screen that shows or places a call shows **which number** it's on:
  "to Office · 104" (incoming), "from Office · 104" (in call), "Missed · to Home" (recents).
- Outgoing calls (owner, 2026-11-20): a **new call** (Dialer, Contacts) opens the
  **Call from…** picker on a short OK/CALL and uses the ★ default on a held OK/CALL
  (no picker with only one way to call; there is no ◀ ▶ Call-from row). A **call-back**
  (Home's call log, Call details) uses the number the call came in on, with no picker.
- An account that isn't registered is shown as such everywhere it appears, with
  the reason in plain words and Retry (guide §7). Never hide it.
- Name numbers by the user's label ("Office") first, the extension or number second.
- **"Phone (SIM)" is one more entry in the same list** (PLAN §5.2), not a SIP
  account. By default, calling from it only fires `ACTION_DIAL` with a `tel:` URI
  on key UP, and stops there.
- **BusyCall as the phone's dialer** (owner's decision, 2026-11-20): only when the
  user turns on Settings › "Use for phone (SIM) calls". Then BusyCall is the
  default phone app, and SIM calls run through **upstream's** InCallService and
  Mobile account (fork-only patch for Android 9, UPSTREAM.md), on BusyCall's own
  call screens. `CALL_PHONE` / `READ_PHONE_STATE` are asked only at that moment.
  Never write SIM call handling of our own, and always offer the way back
  (Android's default-apps screen).
- **Silent switch and business hours per number** (owner, 2026-11-26), Phone (SIM) included:
  outside the hours, or with the switch on, calls **ring silently** (Incoming screen and log as
  usual). No exceptions. The rule is `bridge/RingRule` (pure, tested); upstream asks through
  its `ringFilter` hook before `startRinging()` (UPSTREAM.md). Upstream rings SIM calls too
  (`IN_CALL_SERVICE_RINGING`), so a blocked SIM call never rings.
- **Forward SIM calls** (owner, 2026-12-02), under Phone (SIM): **the owner picks the carrier;
  never detect it** (Verizon · AT&T · T-Mobile · US Cellular · Another carrier… with typed
  codes; resellers listed under their network). GSM codes go out with `sendUssdRequest`
  (the dialer when refused); Verizon/US Cellular `*72` codes are always dialed. A carrier that
  doesn't answer the status question gets "Turn it off now" as the known starting point.
  **The switch never shows a state that isn't confirmed** by the carrier (or the owner after
  the dialer). Logic in `numbers/forward/ForwardViewModel` (pure, tested). Never log the codes:
  they hold a phone number.
- **Emergency numbers** (owner, 2026-11-20) go out on the phone network, never through
  Call from… or ★. Only with **no cell service at all** do they go out over a connected VoIP
  number, at once, with "Tell them where you are" on screen. The rule is
  `bridge/Emergency` (pure, tested); `placeCall` refuses an emergency number on a SIP number
  while there is cell service, and transfers to one are refused.

## 6a. Setup codes (PLAN §5.1)

- Every setup-code format is parsed in `numbers/setup/SetupCodeParser`, and
  nowhere else. A new format means a new parser branch plus a unit test with a
  real sample (passwords replaced).
- The parser returns the fields only; nothing touches the backend until the
  user presses **Save and connect** on "Setup code found".
- Never log a setup code, URL or field from it. Clear the clipboard after
  reading a pasted code. Never save camera frames.
- Provisioning URLs: **HTTPS only**, 10 s timeout, max 64 KB, shown as
  "Fetching setup from <host>…" with Retry on failure.
- The scan screen is our own Activity (D-pad: OK = rescan, BACK = cancel), not
  a third-party scanner app, and not Google ML Kit.
- **Scan QR setup code** always asks first: "Do you have a QR setup code
  ready?" (`AlertDialog.setItems`, guide §2): **Yes, scan it** / **No, help me
  set it up**. "No" opens Make a setup code (PLAN S7c), never the camera.
- The setup page in `assets/` is generated from `tools/setup-code/` by a Gradle
  task. Never hand-edit the asset copy.
- Saving to Download: MediaStore on API 29+, legacy path with
  `WRITE_EXTERNAL_STORAGE maxSdkVersion=28` below that. Replace an existing
  `busycall-setup.html`; show the exact saved path on screen.
- Hide "Scan QR setup code" on phones without a camera
  (`FEATURE_CAMERA_ANY`), and declare the camera `required="false"` (guide §5).

## 7. Contacts

- Read the phone's contacts through upstream's `Contact.kt` (via `bridge/`).
  Ask for `READ_CONTACTS` **and** `WRITE_CONTACTS` once, right after the phone
  service first starts (Home; owner's decision 2026-11-05) (upstream's
  `Config` falls back to its own list unless both are granted), with a toast
  giving the D-pad path if it's refused (guide §5). Without permission, the app
  still works with typed numbers and shows "Contacts are off — Options › Allow contacts".
- Match incoming numbers to contacts for the caller name.
- The Contacts list is short-to-medium and scrolled with the D-pad; 2–9 jump to
  the first name starting with that key's letters.

## 8. Calls, audio and the phone

Mostly upstream's job. What the UI must do:

- Incoming call: full-screen intent over a closed flip and the lock screen
  (guide §5 `USE_FULL_SCREEN_INTENT`); a one-line outer-display card on
  Kyocera ("Anna Becker · Office"): `ui/OuterDisplay`, ported from MatChat's working
  cover notifier (guide platform.md), only while the call rings.
- Don't show a ringing screen for a call that already ended; show it as missed.
- Earpiece by default. Speaker is a button, an Options item and the outer
  Speaker key.
- `configChanges` for the flip (guide §4): opening or closing it never
  recreates a call screen.
- Screen off during a call by timeout; many phones have no proximity sensor.

## 9. Screen and text rules

The guide §4 applies in full: 240×320 mdpi (and 320×240 landscape), body 16 sp,
labels 14 sp, metadata 11 sp, headers 18 sp, ≥ 7:1 contrast, dark background,
`minHeight` rows, one-line ellipsized labels, `isFakeBoldText` for bold, ≤ 150 ms
alpha-only animation.

BusyCall additions:

- **Long lists are recycled ListViews** (`ui/RowList`: Home's call log, Contacts, Blocked
  calls). The list keeps focus and moves its selection, so a D-pad step isn't a focus change
  (on Kyocera every focus change runs the keyboard manager's failing `getShwoingNowFlag`, which
  made lists sluggish). `Rows.fill` is only for short lists. Don't rebuild a list on a timer:
  Home re-reads the log only when `Bridge.recentsVersion()` changes (owner, 2026-11-20).
- **Text is larger than the guide's minimums** (owner, 2026-11-20): body 18 sp, labels 16 sp,
  metadata 14 sp, headers 20 sp (`bc_dimens.xml`); ring labels 12 sp so they fit.

- **Black with gray accents** (owner, 2026-11-20). Background `#000000`; title and
  softkey bars `#121214` with a 1 dp `#3A3A3E` divider; focus = 2 dp ring `#BDBDBD`
  over a `#2A2A2E` tint (the guide's `list_row_selector`, recolored); accent text
  `#D0D0D0`, `#E0E0E0`; footer hints `#C8C8C8`. Names live in `bc_colors.xml`
  (`bc_bar`, `bc_focus_ring`, `bc_focus_tint`, `bc_accent`, `bc_accent_soft`), never
  raw hex in layouts. `ui/PaletteTest` checks text stays ≥ 7:1.
- Color only where it means something: Call/Answer green `#1E7A34`, Decline/End red
  `#C62828` (always with an icon and a label), status dots, red for missed calls
  and errors.
- The launcher icon is BusyCall's own (`bc_ic_launcher`, the D-pad design).
- All strings in `strings.xml` with translator comments; placeholders, not
  concatenation.

## 10. Privacy and logging

- **Never log** passwords, SIP auth headers, full phone numbers, contact names or
  DTMF digits (they may be PINs). Mask numbers as `***1234`.
- Upstream has its own logging: keep its debug logging off in release builds, and
  check any upstream log line you touch.
- No analytics, no third-party crash reporting.

## 11. Testing — what your PR must include

| You changed | You must add |
|---|---|
| A ViewModel | JUnit test with `FakeBridge`, covering every branch |
| A layout | Screenshot at 240×320, normal and largest font scale |
| Keys, focus or a screen | Key-only traversal test **and** touch-only test |
| `keys/KeyRouter` | Unit test for the new code, naming the phone |
| `bridge/` | Test against a fake backend. Never a real PBX in CI. |
| An upstream file | Entry in `UPSTREAM.md`; the fork still builds and S1's smoke test passes |
| Anything | Lint, format and unit tests green |

Manual hardware tests (`PLAN.md §7`) go in the PR: which phone, which PBX, what passed.
Test on a 240×320 mdpi emulator with touch off, then on the real phone (guide checklist).

## 12. Definition of done

- [ ] Acceptance criteria met and restated in the PR.
- [ ] Works with keys only (traversal test) and touch only (touch test).
- [ ] Uses no softkey but Options.
- [ ] The guide's new-app checklist still holds.
- [ ] No calling code of our own; upstream edits recorded in `UPSTREAM.md`.
- [ ] `docs/UX-SPEC.md` updated if a screen, key or label changed.
- [ ] No TODO without an issue number; no unrelated formatting changes.

## 13. Things agents get wrong here (read twice)

- **Editing upstream to make the UI easier.** Adapt in `bridge/` instead.
- **Rebuilding upstream screens in Compose** because the code is right there.
  Views only.
- **Using the non-Options softkey "just this once."**
- **Asking before moving Options left.** The first MENU press moves it silently
  and also opens Options. No dialog.
- **Assuming END reaches the app.** It often doesn't. Keep the on-screen End (the
  ring's red centre).
- **Putting on-screen actions in Options**, or bringing back an Options menu in a call.
- **Consuming END** or bringing the app back after it. Hang up, then let the
  system do what END does (usually Home).
- **Waiting for `KEYCODE_ENDCALL` on Kyocera.** It may arrive as HOME or BACK, or just close
  the window: `onUserLeaveHint`, END's scan code, and the `onDestroy` backstop cover those.
  Never treat plain BACK as END (Clear sends BACK).
- **Leaving the app after the on-screen End button.** Only the END key leaves;
  the button returns to the previous screen (or to the other call, with two).
- **Hanging up on BACK.**
- **Forgetting which number.** Every call screen and log row names it.
- **Hiding the navigation bar on touch phones**, or showing the dial pad on
  keypad phones.
- **Silent failures.** Every failure gets plain words and Retry.
- **Writing your own call rejection.** Blocking decisions are BusyCall's (`bridge/CallFilter`);
  rejecting and logging the call is upstream's, through the `callFilter` hook (UPSTREAM.md).
  The one exception: phone (SIM) calls are also screened by Android's own
  `CallScreeningService` (`call/BlockScreeningService`, same `CallFilter` decision), so a blocked
  SIM call is rejected before Android rings; the bridge then logs it with upstream's `Blocked`.

## 14. When you're unsure

Stop and ask, with a specific question and a proposed default. Don't guess at:
a new screen, a key's meaning, a change to an upstream file, a new dependency,
or anything touching passwords or encryption.
