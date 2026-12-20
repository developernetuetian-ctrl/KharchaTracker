# KharchaTracker

Offline Android expense tracker that reads bank SMS. No INTERNET permission; SQLCipher-encrypted DB (key wrapped by the Android Keystore). UI follows the supplied dark "dashboard" mock (lavender accent, hero card, donut, category list, red FAB, 4-tab bottom bar).

**Status: all 5 stages written.** Only the pure-Kotlin `:parser` module (parser, rules engine, analytics, CSV/XLSX writer, regex suggester) has been compiled and tested here (60 tests). The Android `:app` module has **not been compiled** — open it in Android Studio and report build errors.

## Layout

```
parser/   Pure-Kotlin JVM module: SMS parser engine + patterns, rules engine, analytics (spikes, leaks, recurring,
          duplicates, balance gaps, budgets), CSV/XLSX writers, regex suggester. 60 unit tests, no Android needed.
app/      Hilt + Room(SQLCipher) + Compose + WorkManager. SMS receiver/importer, notification flow, all screens.
app/src/androidTest   Notification -> categorize UI test (UiAutomator).
```

## Screens (bottom bar: Home · History · Stats · Settings, red + for manual entry)

- **Home** (mock): period total with % vs last period, Manual vs SMS-tracked, income / net saved, pending banner + badge, donut, category breakdown (tap -> drill-down), budget bars, 5 latest. ☰ menu: Pending inbox, Rules & beneficiaries, Budgets, Cash tracker, Reconciliation, Export, Backup.
- **History**: search, filters (date range, head, payee, channel, amount, status), grouped by day; swipe right = categorize/split, swipe left = delete (confirm), ⋮ = edit.
- **Pending inbox**: newest first, one-tap suggested heads (from the same payee / card+amount history), "More…" sheet; **Unparsed** section: enter manually, or **create a parsing rule** (regex pre-built from the SMS, test button, re-parses all unparsed SMS).
- **Stats**: spending by head (donut + ranked, drill-down), month-over-month, daily/weekly trend, top 10 payees / largest, fixed vs variable, needs/wants/savings vs income, channels, small leaks, recurring payments, spikes (>1.5x 3-period average), duplicate warnings.
- **Budgets**: per head, alerts at 80% and 100%, suggestions from the last 3 periods. **Cash tracker**, **Reconciliation**, **Export** (CSV, XLSX with 5 sheets, PDF save/share), **Backup** (password-encrypted file, restore, scheduled to a chosen folder).
- **Settings**: theme, month start day (salary cycle), currency, reminder time, app lock (biometric/PIN), senders + parser choice + history import + test SMS, battery exemption, demo data (tagged "demo"), delete all data.

## Build and install

1. Android Studio (Ladybug or newer) -> **Open** this folder. It installs the Android SDK 35 and syncs Gradle (JDK 17).
2. Plug in the phone (USB debugging on) -> **Run**. Or `Build > Build APK(s)` and copy `app/build/outputs/apk/debug/app-debug.apk` to the phone.
3. Sideload: open the APK, allow "install unknown apps" for your file manager/browser.
4. **Restricted settings** (Android 13+, sideloaded): the SMS permission is greyed out. *Settings > Apps > KharchaTracker > ⋮ > Allow restricted settings*, then *Permissions > SMS > Allow*.
5. In-app: Settings -> add your bank sender ID -> Import (default 90 days). Or Settings -> Add demo data to try everything first.
6. Battery: *Settings > Apps > KharchaTracker > Battery > Unrestricted* (button in Settings and onboarding).

Tests:

```powershell
.\gradlew.bat -PparserOnly :parser:test        # 60 JVM tests, no Android SDK needed
.\gradlew.bat connectedDebugAndroidTest         # notification -> categorize UI test (device/emulator)
```

## Adding a bank parser / editing patterns

Patterns are regex strings in `parser/src/main/kotlin/com/kharcha/parser/BankParsers.kt` (`DefaultPatterns`). Or, with no code: Pending inbox -> Unparsed -> **Create parsing rule**.

1. `PatternRule(id, channel, defaultDirection, regex, priority)`. Named groups (letters/digits only): `amount cur date time payee ref account beneficiary mobile balance`. Only `amount` is essential (else the first `PKR/Rs <n>` is used). Case-insensitive; whitespace collapsed.
2. Higher `priority` first; specific before generic.
3. New bank: add a list, an `Info("id","Name")` in `BankParsers.available`, map it in `BankParsers.create`.
4. Add the real SMS to `ParserTest.kt` and run the JVM tests.

## Design notes

- Notifications: Android shows max 3 action buttons -> 2 most-used heads + **More…**.
- Payee-less card SMS: "Always categorize" learns **card last-4 + exact amount**.
- Backup = `sqlcipher_export` into an attached DB keyed with your password; restore copies tables back (same app/DB version required). The live DB uses TRUNCATE journal mode so ATTACH is reliable. **Verify backup/restore on your device before relying on it.**
- Cash-wallet entries are a breakdown only; the ATM withdrawal is already counted as spending.
- Reconciliation needs available-balance text in SMS; your current card SMS has none, so use the opening-balance summary.
- Fonts: the mock's display font (Space Grotesk) is not bundled; the system font is used.
- Schema exports go to `app/schemas/` (commit them). DB is v3 (v1->v2 rule card column, v2->v3 cash tables).

## Assumptions and open questions

- Only one real SMS format is known (card "ending with ####"). ATM, UBPS, IBFT, FUNDS TRANSFER and Raast patterns are guesses from fragments (tests marked SYNTHETIC). **Send real messages for each bank.**
- Amounts are stored in integer paisa. Two-digit years = 20xx. Dates are dd/MM.
- History import treats same sender + body within 2 minutes as a duplicate.
- Release builds are signed with the debug key for easy sideloading.
- Urdu: strings for onboarding are in `strings.xml`; most other UI text is still inline English and needs extracting before adding `values-ur`.
