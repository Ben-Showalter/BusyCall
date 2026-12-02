# Plan: Forward SIM calls (not built yet)

Owner, 2026-12-02: a "Forward SIM calls" switch, **under Phone (SIM)'s settings**, that only
appears **after "Get status" has confirmed** what the carrier has set, with a note on why it's
useful.

## Where
Numbers › **Phone (SIM)** › its menu (with Block calls…, Silence calls, Business hours…) gets
**Forward calls…**, which opens a small screen, **Forward SIM calls**:

```
┌ Forward SIM calls ─────────────┐
│ Send calls to your mobile      │  ← the note
│ number to a VoIP number, so    │
│ they ring BusyCall over Wi-Fi  │
│ or data, with call screening   │
│ and business hours. Useful     │
│ where cell signal is weak, or  │
│ to keep one number for work.   │
│                                │
│ [ Get status ]                 │
│ Status: not checked yet        │
└──────────────────────── Options ┘
```

After **Get status** has an answer from the carrier, the rest appears:

```
│ Status: Not forwarded          │
│ Forward: Off ▸                 │  Off · Always · When I can't answer
│ To: Office · (216) 555-0142 ▸  │  a BusyCall number with an outside number, or typed
```

- The switch and "To" stay **hidden until the status is confirmed**; after any change BusyCall
  checks again and shows the carrier's answer ("Forwarded to (216) 555-0142").
- "When I can't answer" = busy, no answer and unreachable (GSM `*004*number#`).
- Home shows "SIM calls forwarded to …" while it's on, so it's never forgotten.

## How (no backend change)
- Android 9 has no public API to change forwarding, but `TelephonyManager.sendUssdRequest()`
  (API 26) runs the carrier codes **in the background and returns the carrier's answer as
  text**, so BusyCall can confirm both the status and each change:
  - Get status: `*#21#` (always) and `*#61#`/`*#62#`/`*#67#` (the conditional ones).
  - Always: `*21*number#` / off `#21#`. When I can't answer: `*004*number#` / off `##004#`.
- Needs `CALL_PHONE`, which BusyCall already asks for when "Use for phone (SIM) calls" is
  turned on; without it, the screen asks for it first.
- The carrier's answer text differs by carrier and language: BusyCall reads it loosely
  ("not forwarded", "disabled", a phone number → forwarded to it, "registration successful"),
  and always shows the carrier's own words under the status.
- **Verizon and other CDMA-style carriers** use `*72number` / `*73` and **can't report the
  status**. There, Get status says so in plain words and the switch shows only after the owner
  confirms "I've checked: it's on / off" (carrier codes picked from the SIM, changeable in the
  screen). Open question: confirm which carrier the E4810 is on.
- Errors (no signal, carrier refused, no answer in 30 s): plain words and **Retry**.

## Code
- `numbers/ForwardActivity` (new screen) + `ForwardViewModel` (pure: codes per carrier type,
  parse the carrier's answer, which rows to show).
- `Bridge.runCarrierCode(code, callback)` wrapping `sendUssdRequest` (bridge is Android-facing).
- Strings, UX-SPEC (Phone (SIM) menu, the new screen), unit tests for codes and parsing with
  real sample answers (from the owner's phone).

## Verification (owner, E4810)
- Get status shows the carrier's answer; the switch appears only then.
- Always → a call to the mobile number rings BusyCall; Off → it rings the SIM again.
- Home shows the "forwarded" line while it's on.
