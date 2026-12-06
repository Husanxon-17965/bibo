# BIBO by Uzum: build guide for Claude Code

You are helping a hackathon team (Uzum Future Makers, Tashkent, 6 December 2026) build a working demo in about 2.5 hours. Read this whole file before writing code. Work through the steps in order, finish and test each one before starting the next, and commit after every step that works.

## 1. What we are building

Passengers on Tashkent city buses must tap a validator when they board, which is hard on a crowded bus. BIBO ("Be-In, Be-Out") lets them pay without moving:

1. When the bus doors close and the bus moves, a unit on the bus plays an **inaudible ultrasound tone**.
2. The passenger's phone, with the BIBO app running in the background, **hears the tone**.
3. The phone shows a **system notification** at the top of the screen, like an SMS: "Bus #67 · 2,500 UZS · Pay for this ride?" with buttons. The passenger confirms **without opening the app**.
4. The app charges the fare from a (demo) balance and shows a "Paid" notification.

The project has three parts:

| Part | What it is | Where it lives |
|---|---|---|
| Website | Product page with an "Install the app" button | `docs/index.html` (GitHub Pages) |
| Bus signal page | A web page that plays the ultrasound tone, used as the "bus" in the demo | `docs/bus.html` |
| Android app | The passenger app: onboarding, home, background listening, notifications | `android/` |

### The live demo we must make work

1. A teammate opens the website on her **Android** phone, taps **Install the app**, installs the APK.
2. She opens the app, registers, adds a demo card, turns on BIBO, then **leaves the app** (presses Home or locks the screen).
3. Next to her, another teammate opens `bus.html` on his phone, picks Bus #67 and taps **Doors closed · Bus moving**. His phone plays the tone.
4. Within a few seconds, **her phone shows a notification**. She taps **Confirm** on the notification. A "Paid 2,500 UZS" notification follows, and the ride appears in the app's history.

Everything else is secondary. If time runs short, protect this scenario.

## 2. Hard rules

- **No real payments, no real card processing, no backend server.** All money is a local demo balance stored on the phone. Show "Demo, no real money" in the card screen.
- Never ask for or store a full real card number. The add-card screen accepts a demo number and stores **only the last 4 digits**.
- The SMS code during registration is fake: show "Demo code: 1234" on screen.
- Keep the code simple and readable. No frameworks we don't need.
- Commit and push after every working step, with a message like `working: <what works now>`.
- If a step fails for more than 15 minutes, stop, revert to the last working commit, and try a simpler approach.

## 3. Tech choices

### Android app
- **Kotlin + Jetpack Compose**, single activity, `minSdk 26`, `targetSdk 34`, `compileSdk 35`.
- Package name: `uz.bibo.demo`. App name: `BIBO by Uzum`.
- Local storage: `SharedPreferences` with JSON (via `kotlinx.serialization` or `org.json`). No Room needed.
- Background listening: a **foreground service** of type `microphone` that reads the mic with `AudioRecord` and detects tones with the **Goertzel algorithm**.
- Notifications: `NotificationCompat` with a **high-importance channel** (so they appear as heads-up banners) and **action buttons** handled by a `BroadcastReceiver`.

### Building the APK (no Android Studio needed)
Build in **GitHub Actions**, because GitHub's runners already have the Android SDK. This avoids downloading several GB over the venue Wi-Fi.
- Workflow `.github/workflows/android.yml`: on every push to `main` that touches `android/**`:
  - `actions/checkout`, `actions/setup-java` (Temurin 17), `gradle/actions/setup-gradle` with a fixed Gradle version (8.9), then `gradle -p android assembleDebug` (no Gradle wrapper jar needed).
  - Rename the output to `bibo.apk` and publish it as a GitHub Release with tag `build-${{ github.run_number }}`, marked as latest (use `softprops/action-gh-release`, `permissions: contents: write`).
- Download link that always points to the newest build:
  `https://github.com/<owner>/<repo>/releases/latest/download/bibo.apk`
- **Signing:** create one debug keystore at `android/app/debug.keystore` (`keytool`, if a JDK exists locally, otherwise in a one-off workflow step committed back) and point `signingConfigs.debug` at it. Then every build has the same signature and updates install over the old version. If this isn't possible in time, the tester must **uninstall the old app before installing a new build**.
- If the Android SDK happens to be installed locally, `gradle -p android assembleDebug` works too.

### Website and bus page
- Plain **HTML, CSS and JavaScript** in `docs/`, no frameworks, no build step.
- Published with **GitHub Pages** from the `main` branch, `/docs` folder. The microphone and Wake Lock need **https**, which Pages provides.

## 4. Design

Match the team's design canvas:
- Brand purple **#7000FF** for main buttons and the balance card. Text-safe purple on white: **#6200DB**. On dark: **#B49BFF**.
- Light: background #FFFFFF, soft surface #F6F4FB, tint #EEE8FD, text #15121F, muted text #575368, border #E4E0EE, success #0B7A3B.
- Dark: background #0E0C15, card #1B1728, text #F3F1F8, muted #A9A4BB, border #2E2843, success #5DD58F.
- Fonts: Inter for text, Space Grotesk for headings and big numbers (website via Google Fonts; app can use the system font).
- Rounded corners 12 to 24 dp, buttons at least 48 dp tall, no emoji, no gradients.
- The app supports **light and dark mode** (follow the system setting).

## 5. Fares and business rules (use exactly these)

- First ride: **2,500 UZS**.
- Second ride within **60 minutes** of the first: **1,500 UZS** ("Transfer discount applied").
- Third and fourth rides within that same 60 minutes: **free**.
- Day pass: **11,500 UZS**, then every ride that day costs 0.
- **Pay for a companion:** each companion pays the same fare as the passenger for that ride. Total = fare × (1 + companions).
- **Low balance:** if the balance is too low, Uzum covers the fare. The balance may go down to **−5,000 UZS** ("Uzum covered this fare, repaid at your next top-up"). Below that, show "Balance too low, please tap the validator".
- **No double charge:** after a ride is paid for one bus, ignore the same bus's tone until it has been silent for 60 seconds.
- **Auto-confirm:** if nobody taps the notification, it confirms after **2 minutes** (setting: 20 s / 2 min / never, so we can shorten it on stage).
- **Dispute:** any ride in history can be disputed, which refunds it immediately in the demo.

## 6. The ultrasound signal

Keep it simple: **each bus is one frequency**.

| Bus | Route | Frequency |
|---|---|---|
| #67 | Chilanzar → Novza | 18,500 Hz |
| #11 | Novza → Chorsu | 19,000 Hz |

Bus page (`docs/bus.html`):
- Pick a bus, then two big buttons: **Doors open** (silence) and **Doors closed · Bus moving** (play the tone continuously until Doors open is pressed).
- Use the Web Audio API: an `OscillatorNode` (sine) through a `GainNode`, volume slider (default 0.5). Start audio only from a button tap (browser rule).
- Show a pulsing "Broadcasting signal" indicator and the frequency. Keep the screen on with the Wake Lock API where supported.
- A frequency override field (17,000 to 19,500 Hz) in case a phone speaker can't play 18,500 Hz.

Phone detection (Android service):
- `AudioRecord` at **48,000 Hz**, mono, 16-bit. Prefer `MediaRecorder.AudioSource.UNPROCESSED` if `AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED` is true, otherwise `VOICE_RECOGNITION`, otherwise `MIC`. Processed sources can filter out high frequencies.
- Read blocks of 2,048 samples. For each block, run **Goertzel** at each bus frequency and at reference frequencies 400 Hz either side.
- A block "hits" a bus if its power is at least **10× (10 dB)** the average of the two reference powers and above a minimum level.
- A bus is **detected** when at least 80% of blocks hit over a **2-second** window. This stands in for "doors closed and the bus is moving": the tone only plays then.
- Keep the thresholds in one `DetectionConfig` object so we can tune them quickly.
- A hidden **Signal test** screen (Settings) shows a live level bar for each frequency. We use it to tune on site.

## 7. App screens and features

### Onboarding (first launch only)
1. **Welcome:** "Pay for the bus without reaching the validator." Button: Get started.
2. **Register:** name, phone number (+998 format), then a code field with "Demo code: 1234".
3. **Add card:** card number (accept any 16 digits, store last 4 only), expiry, name on card. Label: "Demo, no real money". On save, set the balance to **48,000 UZS**.
4. **Turn on BIBO:** explain in plain words what happens ("Your phone listens for the bus signal only while BIBO is on. It never records or saves audio."), then request in order:
   - Microphone permission
   - Notification permission (Android 13+)
   - "Allow background activity": open battery optimization settings (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), with a note for Xiaomi, Samsung and others to set the app to "No restrictions"
   - Then start the foreground service and go to Home.

### Home
- Greeting with the user's name.
- **Balance card** (purple): balance, **Top up +20,000** (demo), card ending ••1234.
- **BIBO card:** on/off switch and status: "Listening for buses" or "Paused".
- **Companions:** "Travelling with someone?" with a − / + stepper (0 to 3). It applies to the next ride, then resets to 0.
- **Recent rides:** bus, route, time, amount, labels like "Transfer discount applied", "Companion ×1", "Uzum covered", "Refunded".
- Bottom navigation: Home, Rides, Fares, Settings.

### Rides
- Full history. Tapping a ride shows details and a **Dispute this ride** button, which refunds it and marks it "Refunded".

### Fares
- The fare rules in plain words, the current transfer window ("Next bus before 09:42 costs 1,500 UZS"), and a **Buy day pass 11,500** button.

### Settings
- Confirm mode: **Ask me** (default) or **Pay automatically**.
- Auto-confirm timer: 20 s / 2 min / never.
- Signal test screen (see section 6).
- Reset demo (clears everything and returns to onboarding).

### The notification flow (the core)
1. The service detects a bus. It calculates the fare with the rules in section 5, including companions.
2. It posts a **heads-up notification** on the high-importance channel "Bus payments":
   - Title: `Bus #67 · 2,500 UZS`
   - Text: `Chilanzar → Novza. Pay for this ride?`
   - Actions (max 3): **Confirm**, **Pay for 2** (adds one companion; hide if companions are already set), **Not my bus**
   - Tapping the notification body opens the app on a confirm screen showing the same options.
3. **Confirm** (or auto-confirm): deduct the fare, save the ride, replace the notification with `Paid 2,500 UZS · Bus #67` and text `Next bus before 09:42 costs 1,500 UZS`.
4. **Not my bus:** dismiss and ignore that bus until its tone has been silent for 60 seconds.
5. In auto-pay mode, skip the question and post the Paid notification directly, with a **Dispute** action.

The service's own persistent notification (required for a foreground service) says: "BIBO is on · Listening for buses". It has a **Pause** action.

### Android setup details (easy to get wrong)
- Manifest permissions: `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `WAKE_LOCK`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- Declare the service with `android:foregroundServiceType="microphone"`.
- Android 14+: a microphone foreground service **must be started while the app is on screen**. Start it from the activity when BIBO is turned on, never from a receiver or after boot.
- `PendingIntent`s need `FLAG_IMMUTABLE` (or `FLAG_MUTABLE` only where required).
- Use a partial wake lock in the service so listening continues with the screen off.
- If the service is killed, the BIBO card shows "Paused, tap to resume".

## 8. Website (`docs/index.html`)

Sections, in this order, matching the design canvas:
1. **Header:** logo mark + "BIBO by Uzum", links (How it works, Fares, Privacy), button **Install the app**.
2. **Hero:** "Pay for the bus without reaching the validator." Subtext about the notification you confirm without opening any app. Primary button **Install the app (Android)** linking to `releases/latest/download/bibo.apk`. A phone mockup showing the top notification.
3. **How it works:** 3 steps: doors close and the bus plays a signal; your phone hears it; confirm from the notification like an SMS.
4. **Install on Android:** 4 short steps: tap Install; allow your browser to install unknown apps; open the APK and tap Install; open BIBO and set it up.
5. **Fares:** 2,500 / 1,500 within an hour / free 3rd and 4th, plus the day pass.
6. **Privacy and trust:** never records audio; listens only while BIBO is on; refunds with one tap.
7. **Try the bus signal:** link to `bus.html`.
8. **Footer:** "BIBO by Uzum · Hackathon concept, Uzum Future Makers 2026".

Responsive: works on a phone screen first, then desktop. Light and dark via `prefers-color-scheme`.

## 9. Build order and checkpoints

Do these in order. Each step ends with a test and a commit.

**Step 1 (14:00–14:15) · Repo and pipelines**
- `git init`, create the folder structure, push to a new public GitHub repo with `gh repo create bibo --public --source=. --push`.
- Add `.github/workflows/android.yml` (section 3). Enable GitHub Pages from `/docs` with `gh api`.
- Test: a placeholder `docs/index.html` is live on Pages, and an empty Compose "Hello BIBO" app builds in Actions and appears as `bibo.apk` in Releases.

**Step 2 (14:15–14:30) · Bus signal page**
- Build `docs/bus.html` (section 6).
- Test: on a phone, the page plays the tone (a tone-analyzer app or the Android app's Signal test confirms it).

**Step 3 (14:30–15:00) · The core: detection + notification (ugly UI is fine)**
- Foreground service, Goertzel detection, the notification with Confirm / Not my bus, the Paid notification, saving rides and the balance.
- A temporary single screen with a Start BIBO button, permission requests and the Signal test bars.
- **15:00 checkpoint:** the full live demo from section 1 works end to end, with the app in the background. If not, cut scope and fix only this.

**Step 4 (15:00–15:45) · Real screens**
- Onboarding (register, add card, turn on BIBO), Home, Rides with dispute, Fares with day pass, Settings, light and dark theme.
- Fare engine: transfers, companions, low-balance credit, auto-confirm timer, "Pay for 2" action.

**Step 5 (15:45–16:15) · Website**
- Full `docs/index.html` (section 8) with the real download link.

**Step 6 (16:15–16:30) · Polish and freeze**
- Run the full demo 3 times on the real phones. Fix only bugs, add nothing new.
- **16:30: code freeze.** Record a 1–2 minute screen video of the demo as a backup.

## 10. Plan B (only if the APK route fails by 15:15)

Build `docs/passenger.html`: a web version of the passenger side.
- Listens with `getUserMedia` (set `echoCancellation`, `noiseSuppression` and `autoGainControl` to false) and an `AnalyserNode` (`fftSize` 8192) watching the bus frequencies.
- Registers a service worker and shows the notification with `registration.showNotification()` including **Confirm** and **Not my bus** actions.
- Limitation to state openly in the pitch: the browser must stay open with the screen on. The native app is what removes that limit.

## 11. Test checklist before the pitch

- [ ] Fresh install from the website on the Android phone works.
- [ ] Onboarding completes and the balance shows 48,000 UZS.
- [ ] With the app in the background and the screen locked, the tone triggers a notification within 5 seconds at 1 metre.
- [ ] Confirm from the notification deducts 2,500 and shows "Paid".
- [ ] A second ride within 60 minutes costs 1,500.
- [ ] "Pay for 2" charges two fares.
- [ ] No second notification while the same tone keeps playing.
- [ ] Not my bus dismisses without charging.
- [ ] Dispute refunds a ride.
- [ ] Dark mode looks right.
