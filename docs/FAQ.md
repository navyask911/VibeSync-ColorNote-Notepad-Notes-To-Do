# VibeSync — Frequently Asked Questions

## Is my data in the cloud?

No. VibeSync is designed to store notes, checklists, tags, and reminders locally on your device. There is no cloud note storage in the product design. Backups and exports are user-controlled.

## Do you track me?

VibeSync does not add a separate product-analytics or crash-reporting product and does not upload note content to build a usage profile. The Free tier uses AdMob for one Home Feed banner. GMA itself may process app interactions, diagnostic signals, identifiers and IP-derived approximate location as described by Google's SDK disclosure and the [Privacy Policy](../PRIVACY.md). Premium-first startup skips UMP/GMA and makes no ad request; Google Play Billing still refreshes subscription information.

## Do free users see ads?

Yes. Free users see only one adaptive banner at the bottom of the main feed. There are no interstitials or full-screen ads during editing, checklist work, or reminders/alarms.

## What does Premium unlock?

Android Premium uses Google Play subscription SKU `vibesync_premium_annual`. ₹299/year is the India reference price; the region-neutral upgrade sheet displays the localized annual price returned by Google Play. It unlocks:

- Ad-Free Premium-first operation, with no UMP/AdMob initialization or app-created ad requests.
- Unlimited custom hex accent themes and expanded typography controls.
- Individual note AES Vault lock creation; existing locked notes remain unlockable for Free users.
- 90-day local version history.
- Formatted PDF export and scheduled local backups.

The Play Console base plan must be an annual auto-renewing offer. Scheduled local backup still requires the user to re-enter the archive password to write the encrypted archive.

## Can I import from ColorNote?

Yes. Android supports the offline importer for ColorNote 7.1, 7.2, 8.1 and 9.1 backup formats, compatible local JSON interchange, UTF-8 TXT and Markdown folders. The first-launch welcome has a one-tap “Import from ColorNote” entry that opens the same local-only file picker. Real device backup samples still require physical-device QA.

## Does VibeSync need an account?

No account is required for the core local notes and checklist experience.

## Do reminders need an internet connection?

No remote scheduler is planned. Reminders use the operating system's local notification facilities. The operating system may require notification permission and may apply its own delivery and background limits.

## How long do deleted notes remain in Trash?

The target retention period is 30 days. After that, eligible Trash items may be permanently deleted from the local database.

## How long is Premium version history retained?

Premium local version history is designed for 90 days. It stays on the device and is not uploaded.

## Can I back up and move my notes?

VibeSync is planned to provide user-controlled backup and restore. The user chooses when and where to export a backup. Moving a file to a third-party storage destination is an action by the user and is governed by that destination's terms.

## Which platforms are planned?

Android, iOS, and Desktop for Windows, macOS, and Linux.

## Which languages are planned?

52 languages, with English as the fallback. Runtime language switching is part of the product target.



## What does Android Premium unlock?

Android Premium uses Google Play subscription SKU `vibesync_premium_annual`. ₹299/year is the India reference price; the app displays the localized price and billing period returned by Google Play elsewhere. Premium adds Ad-Free operation, custom hex accent themes, expanded typography, per-note Vault lock creation, 90-day local version history, formatted PDF export and scheduled local backups.

Core notes, checklists, views, links, offline voice input, reminders, widgets, Trash, manual encrypted backup/restore, ColorNote import and TXT/Markdown export remain Free. Existing locked notes remain unlockable after a downgrade.

## Why does Android now need internet access?

The INTERNET permission is used by Google Play Billing and the Free-tier AdMob/UMP consent path. Note content, search queries, checklists, reminders, Vault data and backup files are not sent to these services. Premium-first startup skips UMP and AdMob.

## Why is a scheduled backup not completely unattended?

The WorkManager worker records a local due marker. It cannot produce the password-encrypted archive without the backup password. VibeSync does not save the password or its derived key, so the user must re-enter the password in the app to complete the backup.

## Can a Free user unlock a note created while Premium was active?

Yes. New individual-note Vault lock creation is Premium-gated, but the unlock path for existing locked notes remains available to Free users so a downgrade does not strand protected notes.



## Does an annual renewal reset the offline Premium cache?

Yes. A successful Google Play ownership query refreshes the protected 365-day annual offline-continuity cache from that verification time. The original purchase timestamp is not used as a renewal timestamp. If Play remains unavailable beyond that estimated annual period, the cached entitlement expires and becomes UNKNOWN until ownership can be checked. Because VibeSync does not run a billing backend, later cancellations/refunds/revocations cannot be known while the device remains offline.


## Does every Android device support the offline Premium entitlement cache?

No. Premium entitlement persistence requires a hardware-backed Android Keystore key (TEE or StrongBox). If the device exposes only software-backed Keystore, VibeSync fails closed and does not grant Premium on that device. Verify hardware-backed Keystore support on the target physical device before publishing.
