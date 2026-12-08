# Rolltally

A shared dice roller for tabletop groups. Everyone at a table sees every roll the moment it
happens, nobody can edit a roll once it is thrown, and the Stats screen will tell you whether your
d20 is actually fair.

CS 4720 Mobile Application Development — final project, solo. Android, Kotlin, Jetpack Compose,
Firebase Auth and Cloud Firestore.

---

## What it does

Sign in, then either create a table or join one with a five-character code. A table is a group:
everyone in it shares one live roll log. You pick a character name per table, so the same account
can be Thornbeak in one campaign and Maple in another.

| Screen | What's on it |
|---|---|
| **Login** | Email and password. Sign in or create an account. |
| **Tables** | Every table you own or have joined, with your role and player count. Create, join by code, leave, delete. |
| **Roll** | Die chips, a count and modifier stepper, free-typed dice notation, advantage and disadvantage, shake to roll, and the table's live feed. |
| **Table** | The join code, the roll log and chat merged into one feed, with reactions. |
| **Stats** | Whether the die looks fair, the most and least rolled face, a histogram of every face, and a luck leaderboard. |
| **Settings** | Shake sensitivity, haptics, default die, what counts as a critical hit, and light/dark theme. |

**Dice notation.** The notation field parses what you type: `2d6`, `d20+5`, `4d6kh3`,
`2d20kl1-2`. `kh`/`kl` keep the highest or lowest *n* dice, which is how advantage and
disadvantage actually work — roll two, keep one.

---

## Building it

Open the project in Android Studio and press Run. Or from the command line:

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Tooling versions, all pinned in `gradle/libs.versions.toml`:

| | |
|---|---|
| Gradle | 9.5.0 (wrapper included) |
| Android Gradle Plugin | 9.3.3 |
| Kotlin | 2.2.10 |
| Compose BOM | 2026.02.01 |
| Firebase BOM | 33.7.0 |
| compileSdk / targetSdk | 37 |
| minSdk | 24 |
| Java target | 11 |

### Firebase

`app/google-services.json` is committed, so the app points at a working Firebase project out of
the box. That file is not a secret — it is a project identifier, and all access control lives in
the security rules. If you point it at your own Firebase project instead, you need three things:

1. **Authentication** → Email/Password enabled. Skipping this is the one failure that looks like a
   bug in the app: account creation returns `CONFIGURATION_NOT_FOUND`.
2. **Cloud Firestore** created in production mode.
3. **The rules in `firestore.rules`** pasted into Firestore → Rules → Publish. The defaults deny
   everything, so nothing works until you do.

No composite indexes are needed. Every query is either a single-field equality or an ordered read
of one subcollection, which Firestore indexes automatically.

### Testing the shake

The emulator has no accelerometer, so feed it one:

```bash
adb -s emulator-5554 emu sensor set acceleration 0:30:0
adb -s emulator-5554 emu sensor set acceleration 0:9.8:0
```

The first line is the shake, the second puts gravity back. Extended Controls → Virtual sensors →
Move does the same thing by hand.

---

## How it's put together

Twenty-two Kotlin files in one flat package, plus the generated theme.

```
Screens      MainActivity  AuthGate  LoginScreen  TablesScreen
             AppScaffold  RollScreen  TableScreen  StatsScreen  SettingsScreen
State        RollViewModel  TableViewModel  TablesViewModel
             StatsViewModel  SettingsViewModel     Dice (pure Kotlin, no Android)
Data         AuthRepository  TableRepository  RollRepository
             MessageRepository  ReactionRepository  SettingsRepository
Sources      Firebase Auth   Cloud Firestore   DataStore   Accelerometer
```

Three rules hold the whole thing together:

- **Screens draw state and raise events.** Nothing in the Screens layer imports Firebase. Each one
  reads a single immutable `UiState` from a `StateFlow` and calls ViewModel functions.
- **ViewModels own every action** and survive rotation. They also own the Firestore snapshot
  listeners, and remove every one of them in `onCleared` — a leaked listener keeps billing and
  fires into a dead screen.
- **Repositories are the only files that know a backend exists.** They are `object` singletons.
  Swapping Firestore for something else would touch six files and no screens.

The accelerometer deliberately breaks the layering. Registering a sensor has to be tied to the
screen being visible *and* the app being in the foreground, and a ViewModel has no lifecycle to
tie it to — so the listener lives in a `DisposableEffect` inside `RollScreen` and calls the same
function the Roll button does. The button and the shake cannot drift apart, because they are one
code path.

### Data model

```
tables/{tableId}
    name, joinCode, ownerUid, lastActivityAt
    memberUids: [uid, ...]                     <- rules check this; array-contains queries it
    members:    { uid: { characterName } }

  tables/{tableId}/rolls/{rollId}
      rollerUid, rollerName, label, notation,
      dice[], kept[], modifier, total, isCrit, isFumble, createdAt
  tables/{tableId}/messages/{messageId}
  tables/{tableId}/reactions/{targetId}_{uid}
```

---

## Decisions worth explaining

**A roll can never be altered.** The rules allow `create` and deny `update` to everyone, forever.
That is the reason this is a Firestore app and not a calculator — the whole point is other people
trusting the number. It is also why reactions live in their own collection instead of as a field
on the roll: reacting would otherwise be an update.

**`rollerName` is copied onto every roll** rather than looked up. Firestore has no joins, so the
alternative is one extra read per row to render a feed. The copy also freezes the name at roll
time, so the log still reads correctly after someone renames a character or leaves the table.

**`isCrit` is stored, not computed.** The crit threshold is a user setting. Worked out when a roll
is *read*, the same roll would show as a critical hit on one phone and not another.

**Stats keep no running totals.** Every number on the Stats screen is recounted from the roll log
on the device. That costs a little arithmetic and buys two things: the stats and the history can
never disagree, and there is no counter a client could inflate by writing a bigger number to it.

**Fairness counts every face thrown**, including the dice that advantage threw away — fairness is
a property of the die, not of what the roll used. The verdict comes from a chi-square
goodness-of-fit test against a flat distribution at p = 0.05, and the screen shows none of that
arithmetic, because "looks fair" is the answer to the question being asked. There is no verdict at
all until each face is expected about five times (100 throws on a d20), and a non-standard die
reports no check rather than a verdict read off the wrong threshold.

**Erasing stats doesn't delete anything.** It writes a timestamp to DataStore and counts only
rolls after it. Deleting rolls would contradict the immutability rule above and would punch holes
in other players' feeds.

**Deleting a table sends one request per document** instead of a batched write. Each roll deletion
evaluates an `isOwner()` lookup, and a batch only gets about twenty document reads in total — so
a batch silently failed on any table with real history.

---

## Known limitations

- **Stats read a capped window** of the most recent 500 rolls in a table. Past that, older rolls
  stop counting. Real aggregation belongs in a Cloud Function, which this project does not use.
- **Stats are per table.** There is no lifetime view across every table you have played in. The
  data would support one — a collection group query filtered to your own uid — but it needs its
  own index and its own security rule, and it was cut rather than carried half-finished.
- **Any signed-in user can read any table document.** Join-by-code has to find a table before you
  are a member of it, so `tables` allows read to anyone authenticated. Table names and join codes
  are therefore not private between accounts. Rolls, messages and reactions are members-only.
- **Erase is per-install.** The marker lives in DataStore on one device, so erasing on your phone
  does not erase on a second device, and reinstalling the app brings the old numbers back. It also
  applies to every table at once, which is not obvious from a button inside one table.
- **The shake detector is a plain threshold** on accelerometer magnitude with a cooldown. No
  gyroscope, no filtering beyond smoothing, and the right sensitivity differs by device — hence
  the setting.
- **Your own roll can sort oddly for a second.** `createdAt` is a server timestamp, which reads as
  null locally until the write confirms, so the local ordering settles a beat after you roll.
  Other devices receive it already stamped.
- **No password reset and no account deletion.**
- **Deleting a table is client-side and not atomic.** Interrupt it mid-way and some rolls or
  messages are left behind with no parent.
- **Crit labels are per-roller.** Two players with different crit settings will genuinely disagree
  about whether the same 19 was a critical hit, because each roll stores the thrower's own rule.
- **No automated tests.** `Dice.kt` has no Android imports specifically so it can be unit tested
  on the JVM, but the tests are not written.

---

## Use of AI

I used Claude (Anthropic) extensively on this project: for architecture guidance, for generating
and refactoring the Kotlin and Compose code, for writing the Firestore security rules, and for
auditing the codebase for dead code and missing pieces. I specified every feature and design
decision, chose the data model and the fairness test, ran and debugged the app on an emulator,
diagnosed the failures myself where it mattered, and reviewed everything that went in.

I am responsible for all of the code submitted here and can explain any part of it.
