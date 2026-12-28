# Daily Care (test app)

For an adult with high blood pressure and diabetes who takes tablets (not insulin).
It records and reminds. It does not diagnose or advise on doses.

## What is in it
- Blood pressure, sugar, exercise and stress logs, with alerts for dangerous readings
- Tablet reminders with Taken / Skipped and a refill warning
- A daily message about long-term lifestyle effects
- One-minute breathing exercise
- Today's checklist, a weekly summary with a status for each measure, and a check-up tracker
- Trend charts, a report to share, doctor-set targets, a button to call 112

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
Data is stored only on the phone and is not backed up, so uninstalling erases it.
