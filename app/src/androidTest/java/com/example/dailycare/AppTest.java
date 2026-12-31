package com.example.dailycare;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withTagValue;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.dailycare.core.Plan;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.time.LocalTime;
import java.time.ZoneId;

/** The phone checklist, run on an emulator. */
@RunWith(AndroidJUnit4.class)
public class AppTest {
    private Context context;
    private ActivityScenario<MainActivity> scenario;

    @Before
    public void cleanStart() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .grantRuntimePermission(context.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        }
        shell("appops set " + context.getPackageName() + " SCHEDULE_EXACT_ALARM allow");
        for (Db.Medicine m : Db.get(context).medicines()) Reminders.cancelMedicine(context, m.id);
        SQLiteDatabase db = Db.get(context).getWritableDatabase();
        db.delete("reading", null, null);
        db.delete("medicine", null, null);
        db.delete("dose", null, null);
        Reminders.prefs(context).edit().clear().putBoolean("welcomed", true).commit();
        Drive.config(context).edit().clear().commit();
        for (Family.Member m : Family.members(context)) Family.remove(context, m.id);
        Family.store(context).edit().clear().commit();
        context.getSystemService(NotificationManager.class).cancelAll();
    }

    @After
    public void close() {
        if (scenario != null) scenario.close();
    }

    @Test
    public void firstLaunchShowsNotice() {
        Reminders.prefs(context).edit().putBoolean("welcomed", false).commit();
        launch();
        onView(withText("Before you start")).inRoot(isDialog()).check(matches(isDisplayed()));
        dialogButton("I understand");
        onView(withText("Daily Care")).check(matches(isDisplayed()));
    }

    @Test
    public void bloodPressureAlerts() {
        launch();
        shot("1-home");
        saveBp("128", "78");
        dialogShows("Within your target");
        dialogButton("OK");
        saveBp("135", "85");
        dialogShows("Above your target");
        dialogButton("OK");
        saveBp("182", "100");
        dialogShows("Very high blood pressure");
        dialogShows("Call 112");
        shot("2-very-high-bp");
        dialogButton("OK");
        saveBp("80", "120");
        assertEquals(3, Db.get(context).readings(Db.BP, 0, 10).size());
    }

    @Test
    public void lowSugarOffersRecheck() {
        launch();
        tap("Sugar");
        type("Sugar reading", "65");
        tap("Save");
        dialogShows("Low sugar");
        dialogShows("Remind me in 15 min");
        shot("3-low-sugar");
        dialogButton("Remind me in 15 min");
    }

    @Test
    public void exerciseAddsToWeek() {
        launch();
        tap("Exercise");
        type("Time spent", "30");
        tap("Save");
        onView(withText("30 of 150 minutes in the last 7 days")).check(matches(isDisplayed()));
    }

    @Test
    public void repeatedHighStressSuggestsSupport() {
        launch();
        tap("Stress and breathing");
        for (int i = 0; i < 3; i++) press("Stress 4, High");
        onView(withText(containsString("Stress has been high"))).check(matches(isDisplayed()));
        shot("4-stress");
        tap("Start");
        back();
        onView(withText("Daily Care")).check(matches(isDisplayed()));
    }

    @Test
    public void addTabletAndMarkTaken() {
        launch();
        tap("My tablets");
        type("Name and strength", "Metformin 500");
        type("Times (24-hour)", "00:00");
        type("Tablets per dose", "1");
        type("Tablets in hand (optional)", "6");
        tap("Save tablet");
        back();
        press("00:00 Metformin 500, due");
        dialogButton("Taken");
        onView(withContentDescription("00:00 Metformin 500, taken")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText(containsString("5 days of tablets left"))).perform(scrollTo())
                .check(matches(isDisplayed()));
        shot("5-tablet-taken");
    }

    @Test
    public void everyScreenOpens() {
        Db.get(context).addReading(Db.BP, 135, 85, 72, "");
        Db.get(context).addReading(Db.BP, 128, 80, 70, "");
        Db.get(context).addReading(Db.SUGAR, 110, 0, 0, "Fasting");
        launch();
        tab("Progress");
        shot("6-trends");
        back();
        tab("History");
        shot("7-history");
        back();
        tab("Settings");
        shot("8-settings");
        tap("Save targets");
        back();
        onView(withText("Daily Care")).check(matches(isDisplayed()));
    }

    @Test
    public void picturesOfEntryScreensAndDarkMode() throws Exception {
        Db.get(context).addReading(Db.BP, 128, 78, 72, "");
        Db.get(context).addReading(Db.SUGAR, 112, 0, 0, "Fasting");
        Db.get(context).addMedicine("Metformin 500", "08:00,20:00", 1, 30);
        launch();
        tap("Blood pressure");
        shot("9-enter-bp");
        back();
        tap("Sugar");
        shot("10-enter-sugar");
        back();
        tap("Exercise");
        shot("11-exercise");
        back();
        tap("My tablets");
        shot("12-my-tablets");
        scenario.close();
        shell("cmd uimode night yes");
        try {
            launch();
            shot("13-home-dark");
        } finally {
            shell("cmd uimode night no");
        }
    }

    @Test
    public void checklistTicksOffWhatIsDone() {
        Db.get(context).addReading(Db.SUGAR, 110, 0, 0, "Fasting");
        Db.get(context).addReading(Db.EXERCISE, 30, 0, 0, "Walking");
        Db.get(context).addReading(Db.STRESS, 2, 0, 0, "");
        launch();
        onView(withText("3 of 5 done")).perform(scrollTo()).check(matches(isDisplayed()));
        shot("14-checklist");
    }

    @Test
    public void weeklySummaryShowsStatus() {
        for (int i = 0; i < 3; i++) Db.get(context).addReading(Db.BP, 135, 85, 0, "");
        Db.get(context).addReading(Db.SUGAR, 60, 0, 0, "Fasting");
        launch();
        tab("Progress");
        onView(withContentDescription("Blood pressure: Watch")).perform(scrollTo())
                .check(matches(isDisplayed()));
        shot("15-week");
        onView(withContentDescription("Sugar: Talk to your doctor")).perform(scrollTo())
                .check(matches(isDisplayed()));
    }

    @Test
    public void trendsCoverAWeekMonthOrSixMonths() {
        Db db = Db.get(context);
        long now = System.currentTimeMillis();
        long day = 24L * 60 * 60 * 1000;
        int[] daysAgo = {100, 70, 40, 20, 12, 3, 0};
        for (int i = 0; i < daysAgo.length; i++) {
            db.addReading(now - daysAgo[i] * day, Db.BP, 150 - 3 * i, 95 - 2 * i, 0, "");
            db.addReading(now - daysAgo[i] * day, Db.SUGAR, 150 - 5 * i, 0, 0, "Fasting");
        }
        launch();
        tab("Progress");
        // A month to begin with.
        onView(withText(containsString("0 of 4 in target"))).perform(scrollTo()).check(matches(isDisplayed()));
        shot("22-trends-month");
        tap("1 week");
        onView(withText(containsString("mg/dL from 2 readings"))).perform(scrollTo()).check(matches(isDisplayed()));
        tap("6 months");
        onView(withText(containsString("mg/dL from 7 readings"))).perform(scrollTo()).check(matches(isDisplayed()));
        shot("23-trends-six-months");
        onView(withText("Dashed lines are your targets.")).perform(scrollTo());
        shot("24-chart-six-months");
        tap("1 month");
        onView(withText("Dashed lines are your targets.")).perform(scrollTo());
        shot("25-chart-month");
    }

    @Test
    public void checkupDateCanBeRecorded() {
        launch();
        tap("Check-ups");
        press("Set date done: HbA1c (3-month sugar)");
        dialogButton("OK");
        onView(withContentDescription("HbA1c (3-month sugar): Up to date")).perform(scrollTo())
                .check(matches(isDisplayed()));
        shot("16-checkups");
    }

    @Test
    public void recordsSurviveARoundTripThroughSheetTabs() throws Exception {
        Db db = Db.get(context);
        db.addReading(Db.BP, 135, 85, 72, "");
        db.addReading(Db.STRESS, 4, 0, 0, "=1+1 busy day");
        long id = db.addMedicine("Metformin 500", "08:00,20:00", 0.5, 30);
        db.recordDose(id, 20000, 480, true);
        Checkups.setLast(context, com.example.dailycare.core.Progress.Check.HBA1C, 20000);
        Reminders.prefs(context).edit().putInt("sys", 135).putBoolean("on_SUGAR", false).commit();
        String before = Drive.snapshot(context).toString();

        SQLiteDatabase raw = db.getWritableDatabase();
        raw.delete("reading", null, null);
        raw.delete("medicine", null, null);
        raw.delete("dose", null, null);
        Reminders.prefs(context).edit().clear().putBoolean("welcomed", true).commit();

        Drive.restore(context, new org.json.JSONObject(before));
        assertEquals(before, Drive.snapshot(context).toString());
    }

    @Test
    public void driveScreenOffersGoogleSignIn() {
        launch();
        tab("Settings");
        press("Google Drive, Not connected");
        onView(withText("Connect Google account")).check(matches(isDisplayed()));
        shot("17-drive");
    }

    @Test
    public void savesToDriveAndRestoresOnANewInstall() throws Exception {
        FakeDrive fake = new FakeDrive();
        DriveSheets.Transport realTransport = Drive.transport;
        Drive.Tokens realTokens = Drive.tokens;
        Drive.transport = fake;
        Drive.tokens = (c, email) -> "token";
        try {
            Db db = Db.get(context);
            db.addReading(Db.BP, 135, 85, 72, "");
            db.addReading(Db.STRESS, 4, 0, 0, "=1+1");
            db.addMedicine("Metformin 500", "08:00,20:00", 0.5, 30);
            Drive.choose(context, "folder1", "Health", "someone@example.com");

            assertEquals(false, Drive.check(context).hasData);
            assertNull(Drive.save(context, false));
            assertEquals(true, Drive.check(context).mine);
            assertEquals(false, fake.sheets.containsKey("Sheet1"));
            String before = Drive.snapshot(context).toString();

            // A reinstall has a new identity and no records, and must not wipe the sheet.
            Drive.config(context).edit().remove("writer").commit();
            SQLiteDatabase raw = db.getWritableDatabase();
            raw.delete("reading", null, null);
            raw.delete("medicine", null, null);
            assertEquals(false, Drive.check(context).mine);
            assertNotNull(Drive.save(context, false));

            Drive.restore(context, Drive.load(context));
            assertEquals(before, Drive.snapshot(context).toString());
            assertNull(Drive.save(context, true));
        } finally {
            Drive.transport = realTransport;
            Drive.tokens = realTokens;
        }
    }

    @Test
    public void changesAreSavedWithoutPressingSaveNow() throws Exception {
        FakeDrive fake = new FakeDrive();
        DriveSheets.Transport realTransport = Drive.transport;
        Drive.Tokens realTokens = Drive.tokens;
        Drive.transport = fake;
        Drive.tokens = (c, email) -> "token";
        try {
            Drive.choose(context, "folder1", "Health", "someone@example.com");
            Drive.config(context).edit().putBoolean("enabled", true).commit();

            Db.get(context).addReading(Db.BP, 128, 78, 70, "");
            waitForRows(fake, 2);
            // A later change is saved too.
            Db.get(context).addReading(Db.SUGAR, 110, 0, 0, "Fasting");
            waitForRows(fake, 3);
            Drive.flush(context).get();
            assertEquals(false, Drive.pending(context));
        } finally {
            Drive.disconnect(context);
            Drive.flush(context).get();
            Drive.transport = realTransport;
            Drive.tokens = realTokens;
        }
    }

    @Test
    public void familyCanViewSharedRecords() throws Exception {
        FakeDrive fake = new FakeDrive();
        DriveSheets.Transport realTransport = Drive.transport;
        Drive.Tokens realTokens = Drive.tokens;
        Drive.transport = fake;
        Drive.tokens = (c, email) -> "token";
        try {
            // The person sharing.
            Db db = Db.get(context);
            for (int i = 0; i < 3; i++) db.addReading(Db.BP, 135, 85, 72, "");
            db.addReading(Db.SUGAR, 112, 0, 0, "Fasting");
            db.addReading(Db.STRESS, 3, 0, 0, "private note");
            db.addMedicine("Metformin 500", "08:00,20:00", 1, 30);
            Drive.choose(context, "folder1", "Health", "amma@example.com");
            Drive.config(context).edit().putBoolean("enabled", true).commit();

            assertNull(Family.share(context, "son@example.com"));
            assertEquals("son@example.com", Family.viewers(context).get(0).email);
            launch();
            press("Family, Share your records or see theirs");
            eventually(() -> onView(withText("son@example.com")).perform(scrollTo())
                    .check(matches(isDisplayed())));
            shot("18-share");
            Family.stopSharing(context, Family.viewers(context).get(0).permissionId);
            assertEquals(0, Family.viewers(context).size());
            scenario.close();

            // The person viewing, on a phone with no records of its own.
            Drive.disconnect(context);
            Drive.flush(context).get();
            SQLiteDatabase raw = db.getWritableDatabase();
            raw.delete("reading", null, null);
            raw.delete("medicine", null, null);
            raw.delete("dose", null, null);

            launch();
            com.example.dailycare.core.FamilyLink.Invite invite = com.example.dailycare.core.FamilyLink.parse(
                    com.example.dailycare.core.FamilyLink.message("Amma", "son@example.com", "file1"));
            scenario.onActivity(activity -> activity.memberPicked(invite, "Amma", "token"));
            eventually(() -> onView(withText("Your own reminders")).inRoot(isDialog())
                    .check(matches(isDisplayed())));
            dialogButton("Turn off");
            assertEquals(false, Reminders.enabled(context, Reminders.Daily.BP_MORNING));
            assertEquals("son@example.com", Family.members(context).get(0).account);
            Records records = Records.from(Family.cached(context, "file1"));
            assertEquals(5, records.readings(null, 0, 100).size());
            assertEquals("", records.readings(Db.STRESS, 0, 1).get(0).label);
            // Their records never enter this phone's own.
            assertEquals(0, Db.get(context).readings(null, 0, 10).size());
            shot("19-family-member");
            onView(withContentDescription("Blood pressure: Watch")).perform(scrollTo())
                    .check(matches(isDisplayed()));
            shot("20-family-week");

            fake.revoked = true;
            tap("Update now");
            eventually(() -> onView(withText(containsString("no longer open"))).perform(scrollTo())
                    .check(matches(isDisplayed())));
            assertNull(Family.cached(context, "file1"));
        } finally {
            Drive.disconnect(context);
            Drive.flush(context).get();
            Drive.transport = realTransport;
            Drive.tokens = realTokens;
        }
    }

    @Test
    public void sharingLinkFillsInTheForm() {
        android.content.Intent link = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("dailycare://family?s=file1&n=Amma"))
                .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                .setPackage(context.getPackageName());
        assertNotNull(context.getPackageManager().resolveActivity(link, 0));
        scenario = ActivityScenario.launch(link.setClass(context, MainActivity.class));
        onView(withTagValue(equalTo((Object) "Their message or link"))).perform(scrollTo())
                .check(matches(withText("dailycare://family?s=file1&n=Amma")));
        shot("21-family-link");
        // Nothing is added without the user agreeing.
        assertEquals(0, Family.members(context).size());
    }

    private void eventually(Runnable check) {
        long until = SystemClock.elapsedRealtime() + 20_000;
        while (true) {
            try {
                check.run();
                return;
            } catch (RuntimeException | AssertionError e) {
                if (SystemClock.elapsedRealtime() > until) throw e;
                SystemClock.sleep(300);
            }
        }
    }

    private void waitForRows(FakeDrive fake, int wanted) {
        long until = SystemClock.elapsedRealtime() + 20_000;
        while (fake.rows("Readings") != wanted && SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(250);
        }
        assertEquals("Readings were not saved on their own", wanted, fake.rows("Readings"));
    }

    /** Waits for a real alarm, then presses the Taken button on the notification. */
    @Test
    public void tabletReminderArrives() throws Exception {
        LocalTime soon = LocalTime.now().plusMinutes(1);
        int minute = soon.getHour() * 60 + soon.getMinute();
        long id = Db.get(context).addMedicine("Test tablet", Plan.formatTime(minute), 1, 6);
        launch();

        Notification found = null;
        long deadline = SystemClock.elapsedRealtime() + 150_000;
        while (found == null && SystemClock.elapsedRealtime() < deadline) {
            for (StatusBarNotification n : context.getSystemService(NotificationManager.class)
                    .getActiveNotifications()) {
                if ("Time for your tablet".contentEquals(
                        n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE, ""))) {
                    found = n.getNotification();
                }
            }
            SystemClock.sleep(1000);
        }
        assertNotNull("No tablet reminder within 150 seconds", found);

        found.actions[0].actionIntent.send();
        long day = Plan.epochDay(System.currentTimeMillis(), ZoneId.systemDefault());
        long until = SystemClock.elapsedRealtime() + 20_000;
        while (Db.get(context).dose(id, day, minute) != 1 && SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(500);
        }
        assertEquals(1, Db.get(context).dose(id, day, minute));
        assertEquals(5, Db.get(context).medicine(id).stock, 0.001);
    }

    // ---------- Helpers ----------

    private void launch() {
        scenario = ActivityScenario.launch(MainActivity.class);
    }

    private void tap(String label) {
        onView(withText(label)).perform(scrollTo(), click());
    }

    private void press(String description) {
        onView(withContentDescription(description)).perform(scrollTo(), click());
    }

    private void back() {
        onView(withContentDescription("Back")).perform(click());
    }

    private void tab(String name) {
        onView(withContentDescription(name + " tab")).perform(click());
    }

    private void type(String label, String value) {
        onView(withTagValue(equalTo((Object) label))).perform(scrollTo(), replaceText(value));
    }

    private void saveBp(String top, String bottom) {
        // A rejected entry leaves the screen open, so only navigate from home.
        tap("Blood pressure");
        type("Top number (systolic)", top);
        type("Bottom number (diastolic)", bottom);
        tap("Save");
    }

    private void dialogShows(String text) {
        onView(withText(text)).inRoot(isDialog()).check(matches(isDisplayed()));
    }

    private void dialogButton(String text) {
        onView(withText(text)).inRoot(isDialog()).perform(click());
    }

    private void shell(String command) throws Exception {
        ParcelFileDescriptor out = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation().executeShellCommand(command);
        try (InputStream in = new FileInputStream(out.getFileDescriptor())) {
            while (in.read() != -1) {
                // Reading to the end waits for the command to finish.
            }
        }
        out.close();
    }

    private void shot(String name) {
        String dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
        if (dir == null) return;
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        SystemClock.sleep(500);
        Bitmap image = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if (image == null) return;
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception ignored) {
            // A missing picture should not fail the test.
        }
    }
}
