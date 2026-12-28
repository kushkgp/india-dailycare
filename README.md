# Daily Care (test app)

For an adult with high blood pressure and diabetes who takes tablets (not insulin).
It records and reminds. It does not diagnose or advise on doses.

## What is in it
- Blood pressure, sugar, exercise and stress logs, with alerts for dangerous readings
- Tablet reminders with Taken / Skipped and a refill warning
- A daily message about long-term lifestyle effects
- One-minute breathing exercise
- Optional copy of the records in a Google Sheet, in your own Drive
- Today's checklist, a weekly summary with a status for each measure, and a check-up tracker
- Trend charts, a report to share, doctor-set targets, a button to call 112

## Save records to Google Drive (optional)
The records can be kept in a Google Sheet called **Daily Care data**, in a folder you choose.
The phone keeps a working copy, so the app works without internet and sends changes later.

1. In Google Drive, create a folder and copy its link.
2. On the phone, open **Settings > Google Drive** and tap **Copy key**.
3. On a computer, go to <https://script.google.com>, sign in with the same Google account and
   start a **New project**.
4. Replace everything in the editor with [`drive/Code.gs`](drive/Code.gs), then put your key in place of
   `PASTE-YOUR-KEY-HERE` and save.
5. Choose the `authorise` function and press **Run**. Allow the access it asks for. Google warns that
   the app is unverified because it is your own script: choose **Advanced**, then continue.
6. Press **Deploy > New deployment > Web app**. Set **Execute as: Me** and **Who has access: Anyone**.
7. Copy the address ending in `/exec`.
8. In the app, paste the folder link and that address, then tap **Connect**.

**Privacy.** "Anyone" means anyone who has both the address and your key can read the records, so share
neither. Do not use a shared folder. To cut off access, delete the deployment in the script editor.

**How it behaves.** One phone writes to the sheet at a time. Edits made in the sheet by hand are
overwritten at the next save. To move to a new phone, connect it and choose **Restore**.

## Run it on your phone (Android 8 or newer)
1. Install Android Studio, then choose **Open** and pick this repository folder.
2. Wait for the sync to finish. Accept the SDK download if it asks.
3. On the phone, turn on Developer options and USB debugging, then connect it.
4. Press **Run**.

Without Android Studio: push to this repository. The included workflow
builds an APK that you can download from the Actions tab.

## What has been checked
- The 16 rule tests pass (alert limits, reminder timing, tablet count, input checks).
- GitHub Actions builds the debug APK successfully.
- Emulator tests on Android 14 pass: screens, alerts, and one real tablet reminder.
  Pictures of the screens are on the `screenshots` branch.
- The Drive script passes checks against a simulated Drive. It has not run on real Google Drive.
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
