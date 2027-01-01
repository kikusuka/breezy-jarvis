# Breezy Assistant roadmap

The order to build in. Finish a stage before starting the next. Change it whenever Kiku's priorities change.

## Now: make what exists work (no new features)
- [x] Phone and laptop link on the real devices (30 Dec)
- [ ] Find why the AI service often times out (seen on both, 30 Dec)
- [ ] Check 0.19.0 feels lighter: fix my laptop, clean temp files, pop-up shortcut, voice after 3 quiet minutes
- [ ] Check Breezy's own processor use on the real laptop after the still-rain fix
- [ ] "Fix my laptop" tried on the real laptop, including busy processor, sound and Bluetooth restarts
- [ ] Phone test list: wake word, torch follow-up, play, AI memory, lost phone, heads-ups
- [ ] Fix whatever those turn up
- [ ] World news paper plane tried on the real laptop (built ahead of the list, Kiku's choice)
- [ ] Phone swipes tried on the real phone (built ahead of the list, Kiku's choice)
- [ ] Daily routines tried on both devices (built ahead of the list, Kiku's choice)
- [ ] Laptop file check-up tried on real files (built ahead of the list, Kiku's choice)
- [ ] Laptop weather (rain when struggling) seen on the real laptop, without making it slower
- [ ] Locked phone: only "I lost my phone" works (check on the real phone, and in Canary)
- [x] Tested on real devices (1 Jan): install, linking, torch, lost-phone ring, headlines, file check, fix buttons, sound and Bluetooth restart, rain
- [ ] Full log (0.51 / 0.21.0): check open, save and delete on both devices. Risk: it holds your real words, so check before sharing
- [x] Edge-case gaps fixed in 0.52 / 0.22.0 (phone origin, yes/no per side, lone codes, hidden callers, link limits)
- [ ] Android 16 target: check screen edges, keyboard, back button and Do Not Disturb on the phone
- [ ] Play release: see PLAY_STORE.md
- [ ] Still to check: call rule (reply said "busy"), daily volume routine, Let all ring, swipes, laptop routines
- [ ] "Listen with screen off" switch: check it hears you on a dark, locked phone, and measure battery over a day
- [ ] Call rules tried with real calls (built ahead of the list, Kiku's choice). Check Play Store rules for call screening before release

## Next: beta release
- [ ] Permanent signing key kept as a GitHub secret
- [ ] Target Android 16 (API 36) and a final app ID
- [x] Privacy policy and a licences screen on phone and laptop (PRIVACY.md, LICENSES.md; website copy still to post)
- [ ] Review the GitHub dependency security alerts (laptop packages checked: see Known risks; the GitHub page itself not yet seen)
- [ ] Website pages: Breezy Assistant, and Canary on its own page with warnings

## Later: more capable
1. Conversation that feels natural (longer context, interrupting speech)
2. Faster replies on the phone
3. Reminders and routines on both devices
4. Laptop: more repairs (sound, Bluetooth, updates), each one tested
5. Phone to laptop: send a file, clipboard

## Design direction: the sky is the app
Every feature should show up as something in Breezy's sky, not as another menu.

- News: a paper plane over a crayon map (built)
- Space station: a kite crossing the sky when it is near
- Laptop health: the weather. Rain when struggling (built)
- Phone to laptop: flick something up and it floats down on the other screen
- Routines: "study time" turns the sky to evening and sets things up, after a yes

A feature is worth keeping if Kiku would use it twice a week, or it makes someone say "wait, show me that".

## Planned next (Kiku's wishlist)
1. Mail: Breezy's own address first; reading the owner's mail only with permission, read only. Mail text is never a command.

## Not doing
- Payments, banking, password or OTP handling
- A laptop link in Canary
- A server of our own

## Every feature, before it ships
Security
- What is the worst a mistake or a stranger could do with it?
- Deleting, sending, paying, posting or shutting down needs a yes by tap or click, enforced in code. An AI cannot give that yes.
- Text from screens, files, the web or a model is never treated as a command from the owner.
- Nothing leaves the device unless the owner can see that it does.
- From the phone, anything that can lose work stays off until switched on at the laptop.
- No keys, passwords or card numbers in code, logs or chat.

Quality
- It shows what it is doing, and says why when it fails.
- It has a test, and the builds pass.
- It is reported as untested until it has run on a real device.

## Known risks still open
- Apps are unsigned or signed with a test key.
- The one-click firewall fix allows the local network on public Wi-Fi too (pairing is still required).
- espeak-ng data is GPL 3.0 and the project has no licence file yet. Decide this before release.
- npm reports issues in a packaging tool (tar) used while building the laptop app.
