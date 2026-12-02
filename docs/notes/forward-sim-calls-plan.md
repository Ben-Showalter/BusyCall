# Plan: Forward SIM calls (built 2026-12-02, not tested on a phone yet)

Owner, 2026-12-02: a "Forward SIM calls" switch **under Phone (SIM)'s settings**, shown only
**after "Get status" has confirmed** the current state, with a note on why it's useful, and it
must **work with any carrier**.

**The main reason (owner):** stop robocalls to the mobile number. Android doesn't let an app
answer a SIM call and ask the caller to press 1, but a phone system can: forward the SIM calls
to a VoIP number that lands on an **IVR** (interactive voice response, the "press 1 to be
connected" menu) on the UCM. Real callers press 1 and BusyCall rings; robocalls don't, and stop
there. Setting up that IVR is in `docs/PBX-NOTES.md` ("Press 1 to connect").

## Where
Numbers › **Phone (SIM)** › its menu (Block calls…, Silence calls, Business hours…) gets
**Forward calls…**, a small screen:

```
┌ Forward SIM calls ─────────────┐
│ Stops robocalls: calls to your │  ← the note
│ mobile number go to your VoIP  │
│ number, where callers must     │
│ press 1 before BusyCall rings. │
│ Robocalls don't press 1. Also  │
│ works over Wi-Fi where signal  │
│ is weak.                       │
│                                │
│ [ Get status ]                 │
│ Status: not checked yet        │
└──────────────────────── Options ┘
```

Once the status is confirmed, the rest appears:

```
│ Status: Not forwarded          │
│ Forward: Off ▸                 │  Off · Always · When I can't answer
│ To: Office · (216) 555-0142 ▸  │  a BusyCall number with an outside number, or typed
```

- The switch and "To" stay **hidden until the status is confirmed**. Every change is
  confirmed the same way before the screen shows it.
- Home shows "SIM calls forwarded to …" while it's on.

## Any carrier: how the status gets confirmed
Carriers differ in two ways: which codes they use, and whether they can *report* forwarding.
BusyCall handles both without per-carrier code:

1. **Which codes.** Android says what kind of network the SIM is on
   (`TelephonyManager.phoneType`):
   - **GSM** (AT&T, T-Mobile and most of the world): `*21*number#` always, `*004*number#` when
     I can't answer (busy, no answer, no signal), `##002#` all off, status `*#21#`, `*#61#`,
     `*#62#`, `*#67#`.
   - **CDMA** (Verizon, US Cellular and similar): `*72number` always, `*71number` when I can't
     answer, `*73` off.
   - **Other codes:** Options › "Carrier codes…" lets anyone type their carrier's codes, for
     the rare carrier that differs.
2. **Confirming the status.** BusyCall runs the codes in the background with
   `TelephonyManager.sendUssdRequest()` (Android 8+), which hands back the carrier's answer as
   text, so nothing has to be read off the screen:
   - **Carrier can report it** (GSM): Get status asks, and shows the answer ("Not forwarded",
     "Forwarded to (216) 555-0142"), with the carrier's own words underneath. The switch then
     appears.
   - **Carrier can't report it** (CDMA, or a carrier that refuses the status code): Get status
     says so and offers **"Set it to Off now"**. BusyCall sends the Off code and waits for the
     carrier's OK, so the state is **known**: Off. The switch then appears, and from there on
     every change is sent and acknowledged, so BusyCall always knows the state.
   - **Carrier refuses background codes entirely:** BusyCall opens the phone's dialer with the
     code filled in. You press CALL, the carrier shows its own result, and you tap "It worked"
     or "It didn't". Slower, but it works on any phone and any carrier.
3. **Reading the answer.** Carrier answers differ in wording and language, so BusyCall reads
   them loosely: "not / disabled / deactivated" → Off, "registered / activated / successful"
   → done, any phone number → forwarded to it. Anything unclear is shown word for word with
   "Couldn't tell. Try Get status again", and the switch stays hidden.
4. **Errors** (no signal, carrier refused, no answer in 30 s): plain words and **Retry**.

Needs the phone permission (`CALL_PHONE`). BusyCall already has it when "Use for phone (SIM)
calls" is on; otherwise the screen asks once.

## Code (BusyCall only, no backend change)
- `numbers/ForwardActivity` (new screen) and `ForwardViewModel` (pure: code sets per network
  type and custom codes, reading carrier answers, which rows show, what's confirmed).
- `Bridge.runCarrierCode(code) → answer | refused | no answer`, wrapping `sendUssdRequest`;
  the dialer fallback through the existing ACTION_DIAL path.
- Prefs: last confirmed state and target, the custom codes. Home's forwarded line.
- Unit tests: codes for each type, sample carrier answers (GSM English and Spanish, CDMA
  acknowledgments, refusals), the "switch only after confirmed" rule.
- UX-SPEC (Phone (SIM) menu, the new screen), AGENTS §6.

## Verification (owner, E4810 on its carrier)
- Get status: either the carrier's answer, or the "can't report — set to Off now?" path; the
  switch appears only after one of them.
- Always → a call to the mobile number rings BusyCall; Off → it rings the SIM again.
- Home shows the forwarded line while it's on.

## Found on the E4810 (Verizon), 2026-12-02
Get status said "No answer from your carrier": Verizon shut down CDMA, so the phone reports GSM
and BusyCall sent `*#21#`, which Verizon doesn't answer. Now Verizon-style SIMs (by MCC-MNC)
get the `*72` codes, those are always dialed (they're real calls), and any carrier that
doesn't answer the status question gets "Turn it off now" as the known starting point.

