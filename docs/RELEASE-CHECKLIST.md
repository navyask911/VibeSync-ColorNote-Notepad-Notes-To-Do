# Android Release Readiness Checklist

**Scope:** Android only. iOS remains manual/skipped and unverified. Desktop remains deferred.  
**Release signing:** Existing signed-release workflow and signing configuration are unchanged.  
**Support:** admin@vibesyncro.com

## 1. CI and build gates

- [ ] PR validation on the final commit: Android debug APK assemble succeeds.
- [ ] KVM hardware acceleration verification succeeds.
- [ ] Android SQLCipher / FTS5 instrumentation succeeds with no failures, errors or skipped tests.
- [ ] Existing Phase 4 baseline is preserved: 81 tests across 12 suites (AndroidVault 6, AndroidWidgets 7, Editor 6, EncryptedRepository 3, Feed 9, Monetization 13, NavigationRouting 6, NavigationShellRender 3, Phase3Step1 11, PortableBackup 10, SqlCipherFts5Smoke 1, Step3 6).
- [ ] Phase 5 welcome/import, RTL, compact banner and ad-request-extras tests pass.
- [ ] `verifyAndroidPrivacyDependencies` passes on debug and release runtime classpaths. Review the resolved module list emitted in CI.
- [ ] Confirm no workflow changes or iOS gate changes are included in the release PR.
- [ ] Retain test XML, merged manifest, dependency inventory and run links in the release evidence.

## 2. Privacy, SDK and network review

- [ ] Recheck [PRIVACY-AUDIT.md](PRIVACY-AUDIT.md) against the exact release source and AAB.
- [ ] Confirm note titles/bodies, checklists, search, reminders, filenames and backup content never appear in Billing, UMP or ad request payloads.
- [ ] Perform a controlled physical-device network capture using synthetic notes. Review Free and Premium-first startup, local edits/search/reminders/widgets, local import/export and backup/restore.
- [ ] Confirm Premium-first startup performs no UMP call, GMA initialization or ad request. Distinguish Google Play Billing entitlement checks from advertising traffic.
- [ ] Inspect the resolved Android runtime graph for analytics, tracking, telemetry and crash-reporting SDK additions. Compare all changes against the approved SDK list.
- [ ] Verify the release AAB uses `InitializationConfig.Builder.disableSdkCrashReporting()`; the Android test must assert GMA's default uncaught-exception handler is disabled. This does not waive other GMA diagnostic/interaction disclosures.
- [ ] Verify exact GMA Next-Gen 1.7.0 and UMP 4.0.0 data disclosures. Complete [PLAY-DATA-SAFETY.md](PLAY-DATA-SAFETY.md) against the production AAB; do not submit a tier-specific declaration for one package.
- [ ] Ensure `PRIVACY.md` and the Play Data Safety form agree with the final shipped SDK configuration.
- [ ] Confirm no note data is included in logs, crash reports, support attachments or analytics events.

## 3. Android physical-device and OEM QA

Test at least one current device from each OEM family, recording model, Android version, build fingerprint, app version and date. OEM menus change by release and region; treat the paths below as likely guides, not universal paths.

### Biometrics and hardware-backed storage

- [ ] Test app lock on a physical device with enrolled strong biometric authentication.
- [ ] Test master-PIN fallback, wrong PIN, background timeout and cold-start lock behavior.
- [ ] Test per-note Vault unlock and locked-widget masking.
- [ ] Record Android Keystore security level (TEE or StrongBox) from the actual device. Verify encrypted entitlement persistence across restart. Test a device without hardware-backed storage and confirm the fail-closed behavior.
- [ ] Test credential invalidation and reinstall/restore behavior where practical.

### Widgets

- [ ] Samsung One UI: add/configure/resize/remove/re-add Quick Sticky, Single Note and Checklist widgets; edit a note and toggle checklist items; test after process restart and reboot. Check Battery and device care → Battery → Background usage limits; Sleeping/Deep sleeping can suppress background execution. Add VibeSync to Never sleeping apps only as a user-controlled diagnostic/workaround when appropriate.
- [ ] OnePlus OxygenOS: test each widget, update after editor changes, launcher resize, process restart and reboot. Review Settings → Apps → Auto launch where available; vendor/model versions differ.
- [ ] Xiaomi HyperOS: test each widget, updates after app edits/actions, restart/reboot, and battery saver. Review Settings → Apps → Permissions → Background autostart where the device exposes it. HyperOS versions/regions may label this differently.
- [ ] Pixel / near-AOSP: test each widget, pinning, update after edits/actions, resize, reboot and restart without OEM auto-start controls.
- [ ] On every OEM, test stale widget state after process death, locked-note masking, launcher refresh behavior, rapid checklist toggles, 4×2/4×4 scrolling and widget removal cleanup.

Current widget metadata sets `updatePeriodMillis=0`; updates are event-driven through explicit local widget refreshes and AppWidgetManager calls. Android's periodic widget updates cannot be scheduled more frequently than every 30 minutes, so the app should not rely on frequent periodic refresh. A launcher can still defer or coalesce event-driven widget rendering; physical OEM testing is required.

### Exact alarms and notifications

- [ ] Android 12+: verify the Alarms & reminders special access check and request UX.
- [ ] Android 13+: verify POST_NOTIFICATIONS permission separately from exact-alarm access.
- [ ] Android 14+: test fresh install and backup/restore cases where SCHEDULE_EXACT_ALARM is denied; confirm the app checks `canScheduleExactAlarms()` and responds to the permission-state-changed broadcast.
- [ ] Verify reminders after reboot, time change and timezone change.
- [ ] Verify notification channels, lock-screen privacy, sound/vibration, snooze and Mark Done.
- [ ] Test Doze, battery saver, standby, force-stop, app hibernation and OEM background restrictions. Do not promise unconditional delivery to the exact second.
- [ ] Confirm a reminder without exact-alarm access is clearly reported and does not crash or silently switch to remote scheduling.

VibeSync uses `SCHEDULE_EXACT_ALARM` because reminders are a user-facing but secondary productivity feature. Do not replace it with `USE_EXACT_ALARM` without a separate Play-policy review: `USE_EXACT_ALARM` is automatically granted and restricted to qualifying core alarm/calendar use cases. The current user-granted special-access model is more appropriate; keep the `canScheduleExactAlarms()` gate.

OEM reminders:
- Samsung: verify Battery and device care → Battery → Background usage limits. Sleeping and Deep sleeping may restrict background activity; do not add user devices to exceptions without explaining the battery trade-off.
- OnePlus: check Auto launch controls if rescheduling after reboot is blocked.
- Xiaomi: check Background autostart and battery restrictions.
- Pixel: verify special app access, notification permission, Doze and app standby. No OEM autostart whitelist is expected.

### Layout, accessibility and localization

- [ ] Compact/narrow phone widths: verify one Home Feed banner stays in its dedicated row above bottom navigation and never overlays feed content.
- [ ] Open the IME on the note editor and checklist editor. Confirm no banner appears on editor routes and no banner overlaps keyboard toolbars, floating editor actions or input controls.
- [ ] Verify list/grid feed, navigation labels and top-bar title truncation with long text and large font scale.
- [ ] Verify RTL mirroring for Urdu, Arabic, Persian and Hebrew in each of Privacy Clarity, Cyber Secure and Safety Warmth.
- [ ] Review all 52 locale tags. The current catalog supplies English strings with English fallback; it is not a 52-language translation release. Do not advertise full localization until translation review is complete.
- [ ] Check contrast, content descriptions, focus order, TalkBack and switch access for the three themes.

### Backup and migration

- [ ] Import real ColorNote 7.x/8.x `.doc` and 9.1 `.backup` files from physical devices. Test correct and incorrect master passwords, wrong default password, corrupt/truncated samples and large archives.
- [ ] Confirm the source files are not modified and that account/settings records are not imported.
- [ ] Test supported JSON, TXT and Markdown files plus local folder import.
- [ ] Test encrypted VibeSync backup/restore on internal storage and SD card using SAF.
- [ ] Test merge/replace, duplicate conflicts, Vault-locked note downgrade/restore behavior and password clearing.
- [ ] Test scheduled due markers across Doze, reboot, app restart and OEM battery restrictions. Confirm user must re-enter the backup password to write the archive; no password or derived key is persisted.
- [ ] Test TXT, Markdown and PDF local exports.

## 4. Real Google Play Billing and AdMob / UMP QA

- [ ] Configure Play subscription `vibesync_premium_annual` with an auto-renewing annual `P1Y` phase and infinite recurring mode.
- [ ] Configure ₹299/year India reference pricing and storefront-specific localized prices.
- [ ] Test real purchase, pending purchase, cancellation, renewal, refund/revocation, restore and account switching using Play test tracks / authorized testers.
- [ ] Verify purchase signature, product, package, purchased state and acknowledgement.
- [ ] Test 365-day offline entitlement continuity, stale-cache expiry and hardware-Keystore-unavailable fail-closed behavior.
- [ ] Supply production AdMob application ID, banner unit ID and Play Console RSA public key externally. Keep all publisher secrets out of Git.
- [ ] Test UMP consent and privacy-options UI for relevant regions, consent denied/restricted states, and cached consent.
- [ ] Verify a single anchored adaptive banner only on the main Home Feed, no content on ad requests and the `npa=1` extra.
- [ ] Verify Premium-first startup skips UMP and GMA; verify an in-process Free-to-Premium upgrade removes the banner and stops subsequent app-created banner requests (the SDK cannot be unloaded once initialized).
- [ ] Complete the exact-version Google Play Data Safety and privacy-policy review.

## 5. App-ads.txt and store listing

- [ ] Replace the placeholder publisher ID in [app-ads.txt.template](app-ads.txt.template) using the publisher ID from AdMob Console.
- [ ] Publish the final file as `https://vibesyncro.com/app-ads.txt` at the root domain.
- [ ] Confirm the developer website in Google Play uses the exact same domain.
- [ ] Fetch the deployed URL over HTTPS and confirm plain text response; verify the AdMob console reports the file as found/authorized after its crawler refresh.
- [ ] Finalize store copy from [STORE-LISTING.md](STORE-LISTING.md); ensure feature, price, ad and privacy claims match the final binary and console product.
- [ ] Publish the live privacy policy URL and keep it consistent with the package's SDK data handling.
- [ ] Submit the Data Safety form and retain a dated copy of the final answers.

## 6. First signed Android release run

The existing **Android Signed Release** workflow supports manual `workflow_dispatch`; do not change its triggers, secrets, signing block or cleanup logic as part of this checklist.

- [ ] Confirm the four Actions secrets are configured: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- [ ] Configure the Actions variables `VIBESYNC_ADMOB_APP_ID`, `VIBESYNC_ADMOB_BANNER_UNIT_ID` and `VIBESYNC_PLAY_BILLING_PUBLIC_KEY`; these must be production values, not Google test IDs. The workflow checks their presence before decoding the signing keystore.
- [ ] Confirm `versionName` is `1.0.0` and `versionCode` is `1`; verify version code `1` has not already been used in Play Console before dispatch. Do not increase it without checking Play Console history.
- [ ] The current release build does not enable R8 minification or resource shrinking. Treat initial signed outputs as release-validation candidates until minification is separately configured and tested against SQLCipher, Billing and Compose.

### Test-only signed device-smoke build (not a store release)

- [ ] Only when production AdMob IDs / Play Console RSA public key are not yet available, dispatch the workflow from `main` with `release_context=test` and `allow_test_ads=true`.
- [ ] Confirm the artifact is explicitly labeled `TEST-ADS-DEVICE-SMOKE` and contains Google's pinned test app/banner IDs.
- [ ] The test build has an empty Billing public key. Purchase signature verification returns no verified purchase; real purchase/restore flows remain untested. Do not interpret the absence of purchase verification as a successful test purchase.
- [ ] Never upload test-ad artifacts to Play Console. For a production/store build, retain the default `release_context=production`, `allow_test_ads=false`, production AdMob variables and real Play Console public key. The Gradle production guard remains mandatory.
- [ ] Trigger `Android Signed Release` manually with `workflow_dispatch` only after all above gates are accepted.
- [ ] Confirm the workflow reports a successful signed APK and AAB build and the temporary keystore cleanup step completes.
- [ ] Download the APK and verify signing:

```sh
apksigner verify --verbose --print-certs app-release.apk
```

- [ ] Verify the AAB's JAR signing and certificate:

```sh
jarsigner -verify -verbose -certs app-release.aab
keytool -printcert -jarfile app-release.aab
```

- [ ] Compare the signer certificate SHA-256 fingerprint against the publisher's approved Play upload certificate. Do not expose keystore or key passwords in logs.
- [ ] Inspect the release merged manifest and SDK inventory; verify production AdMob IDs and no test IDs.
- [ ] Upload to an internal Play testing track first. Confirm install, update signature continuity, Billing purchase/restore and ad behavior before staged rollout.

## 7. Explicitly deferred

- iOS build, tests, privacy audit and store disclosures: deferred; do not enable the iOS CI job in this Android pass.
- Desktop SQLCipher bridge, persistence, widgets and release: deferred.
- No Phase 6 work is authorized by this checklist.

## Official platform and publisher references

- [Android alarm scheduling and exact-alarm permissions](https://developer.android.com/develop/background-work/services/alarms) — compare user-granted `SCHEDULE_EXACT_ALARM` with auto-granted, Play-policy-limited `USE_EXACT_ALARM` and check permission before scheduling.
- [Android 14 exact-alarm permission changes](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms) — fresh installs targeting API 33+ do not receive SCHEDULE_EXACT_ALARM pre-granted.
- [Android AppWidget update behavior](https://developer.android.com/develop/ui/views/appwidgets/advanced) — periodic update minimum and event-driven update guidance.
- [Samsung Sleeping apps support](https://www.samsung.com/us/support/answer/ANS10003442/) — current Background usage limits and Never sleeping apps guidance (menu names vary by One UI release).
- [OnePlus OxygenOS 14 manual](https://service.oneplus.com/content/dam/support/user-manuals/common/OxygenOS_14.0_User_Manual.pdf) — Auto launch controls (manual's page/section may move between releases).
- [Xiaomi Background autostart support](https://www.mi.com/global/support/faq/details/KA-497677/) — representative Settings path; model/region differences apply.
- [Google AdMob app-ads.txt instructions](https://developers.google.com/admob/android/next-gen/app-ads) — publisher line, root-domain publication and crawler verification.
- [GMA Next-Gen Play Data Safety disclosure](https://developers.google.com/admob/android/next-gen/privacy/play-data-disclosure) — versioned SDK disclosure; review again before every release.
- [Google Play Data Safety form guidance](https://support.google.com/googleplay/android-developer/answer/10787469) — app developers are responsible for third-party SDK collection declarations.
