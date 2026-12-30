# Daily Care (test app)

For an adult with high blood pressure and diabetes who takes tablets (not insulin).
It records and reminds. It does not diagnose or advise on doses.

## What is in it
- Blood pressure, sugar, exercise and stress logs, with alerts for dangerous readings
- Tablet reminders with Taken / Skipped and a refill warning
- A daily message about long-term lifestyle effects
- One-minute breathing exercise
- Optional copy of the records in a Google Sheet, through Google sign-in
- Today's checklist, a weekly summary with a status for each measure, and a check-up tracker
- Trend charts, a report to share, doctor-set targets, a button to call 112

## Save records to Google Drive (optional)
The records can be kept in a Google Sheet called **Daily Care data**, in a folder you choose.
The phone keeps a working copy, so the app works without internet and sends changes later.

**For the person using the app:** open **Settings > Google Drive**, tap **Connect Google account**,
choose an account and a folder. Nothing else is needed. The phone needs Google Play services.

The app asks only for the `drive.file` permission: the sheet it creates and what you pick.
One phone writes to the sheet at a time, and edits made in the sheet by hand are overwritten at the
next save. To move to a new phone, connect it to the same folder and choose **Restore**.

## Share live progress with family

Connect Google Drive and save once, then open **Progress > Share with family member**.
The app syncs before offering the spreadsheet link. Open the sheet and use Google's
**Share** option to give the intended family member viewer access if they do not already
have it. Send the link from the app. They can view the **Progress** tab in their browser
or Google Sheets without installing Daily Care. The shared message also includes a
Daily Care link. Opening it on Android asks the recipient to approve adding the member.
Google may show a file consent screen before the member is added. If the messaging app
does not make the Daily Care link clickable, use its Share option to send the message to
Daily Care. The browser link remains available as a fallback.

To add a member manually, open
**Family progress > Add family member**, select the shared spreadsheet with the same
Google account, and enter a name. Tap the member to see daily trends and activity for
the last week, month or six months. The view refreshes on opening, on returning to the
app and every minute while visible. It shows recorded readings, doses and the latest
recorded check-ups in the sheet. The owner's phone must sync for changes to appear.

The Progress tab shows daily averages for blood pressure, sugar and stress, exercise
minutes, and blood pressure and sugar charts. Updates appear after the owner's phone
syncs. The link opens the **entire** data spreadsheet, including tablet names and any
stress notes. Review who has access before sending it. The app does not grant access
automatically or make the sheet public.

## One-time setup for whoever builds the app
Google sign-in only works in a build that Google recognises.

**1. Signing key (GitHub).** Under **Settings > Secrets and variables > Actions**, add the secrets
`KEYSTORE_BASE64` (the `.p12` key file, base64 encoded) and `KEYSTORE_PASSWORD`. The key's alias must be
`dailycare`. Never commit the key. Then run **Build test APK** again from the Actions tab.

**2. Google Cloud.** At <https://console.cloud.google.com>:
1. Create a project.
2. Under **APIs & Services > Library**, enable **Google Drive API**, **Google Sheets API** and
   **Google Picker API**.
3. Open **Google Auth platform** and fill in the app name and contact email, with audience **External**.
4. Under **Data access**, add the scope `.../auth/drive.file`.
5. Under **Clients**, create an **Android** client with package name `io.github.kushkgp.dailycare`
   and the SHA-1 of your signing key.
6. Under **Audience**, press **Publish app**. While it stays in Testing, only listed test users can sign in
   and their access ends after seven days.

## Run it on your phone (Android 8 or newer)
1. Install Android Studio, then choose **Open** and pick this repository folder.
2. Wait for the sync to finish. Accept the SDK download if it asks.
3. On the phone, turn on Developer options and USB debugging, then connect it.
4. Press **Run**.

Without Android Studio: push to this repository. The included workflow
builds an APK that you can download from the Actions tab.

## What has been checked
- The 14 rule tests pass (alert limits, reminder timing, tablet count, input checks).
- GitHub Actions builds the debug APK successfully.
- Emulator tests on Android 14 pass: screens, alerts, and one real tablet reminder.
  Pictures of the screens are on the `screenshots` branch.
- Saving and restoring pass tests against a simulated Drive. Google sign-in and real Drive are untested.
- **Not checked yet:** a physical phone, reminders after a restart, and very large text.

## Phone test checklist
| Do this | Expect |
|---|---|
| Open the app the first time | Notice, then a notification permission request |
| Save BP 128/78 | Within your target |
| Save BP 135/85 | Above your target |
| Save BP 182/100 | Very high warning with Call 112 |
| Save BP 80/120 | Rejected as a typing mistake |
| Save fasting sugar 65 | Low sugar steps and a 15-minute recheck option |
| Tap the recheck option | A notification about 15 minutes later |
| Add a tablet 2 minutes from now, 6 in hand, 1 per dose | Notification with a Taken button |
| Press Taken | Home shows "taken", count drops to 5, refill warning appears |
| Set a reminder 5 minutes ahead and restart the phone | It still arrives |
| Log 30 minutes of walking | Weekly total goes up by 30 |
| Rate stress 4 three times | High-stress suggestion appears |
| Start breathing, then press Back | No crash |
| Open Progress after a few days of entries | This week compared with the week before |
| Set a date under Check-ups | Status and next due date appear |
| Share the report | Readings appear; stress notes do not |
| Use the largest phone font size | Nothing important is cut off |

For on-time reminders on Android 12 or newer, open **Reminders and targets** and tap
**Allow on-time reminders**. Some phones also need battery optimisation turned off for the app.

## Before anyone relies on it
A doctor should review the alert limits and messages. English only for now.
Unless Google Drive is connected, data is only on the phone, so uninstalling erases it.
