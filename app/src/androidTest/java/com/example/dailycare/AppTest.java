package com.example.dailycare;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.widget.Button;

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
        type("Sugar in mg/dL", "65");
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
        type("Minutes", "30");
        tap("Save");
        onView(withText("30 of 150 minutes in the last 7 days")).check(matches(isDisplayed()));
    }

    @Test
    public void repeatedHighStressSuggestsSupport() {
        launch();
        tap("Stress and breathing");
        for (int i = 0; i < 3; i++) tap("4  High");
        onView(withText(containsString("Stress has been high"))).check(matches(isDisplayed()));
        shot("4-stress");
        tap("Start");
        tap("Back");
        onView(withText("Daily Care")).check(matches(isDisplayed()));
    }

    @Test
    public void addTabletAndMarkTaken() {
        launch();
        tap("My tablets");
        type("Name and strength", "Metformin 500");
        type("Times, 24-hour, e.g. 08:00, 20:00", "00:00");
        type("Tablets per dose, e.g. 1 or 0.5", "1");
        type("Tablets in hand (optional)", "6");
        tap("Save tablet");
        tap("Back");
        tap("00:00  Metformin 500  (DUE)");
        dialogButton("Taken");
        onView(withText("00:00  Metformin 500  (taken)")).perform(scrollTo()).check(matches(isDisplayed()));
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
        tap("Trends and doctor report");
        shot("6-trends");
        tap("Back");
        tap("History");
        shot("7-history");
        tap("Back");
        tap("Reminders and targets");
        shot("8-settings");
        tap("Save targets");
        tap("Back");
        onView(withText("Daily Care")).check(matches(isDisplayed()));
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
        onView(allOf(isAssignableFrom(Button.class), withText(label))).perform(scrollTo(), click());
    }

    private void type(String hint, String value) {
        onView(withHint(hint)).perform(scrollTo(), replaceText(value));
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
