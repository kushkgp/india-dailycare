package com.example.dailycare;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.example.dailycare.core.Plan;
import com.example.dailycare.core.Rules;
import com.example.dailycare.core.Tips;

import java.text.SimpleDateFormat;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** One activity; each method below builds one screen. */
public class MainActivity extends Activity {
    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout page;
    private boolean onHome = true;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Reminders.scheduleAll(this);
        showHome();
        if (!Reminders.prefs(this).getBoolean("welcomed", false)) welcome();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (onHome) showHome();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (onHome) super.onBackPressed();
        else showHome();
    }

    private void welcome() {
        new AlertDialog.Builder(this)
                .setTitle("Before you start")
                .setMessage("This app helps you record and remember. It does not diagnose, and it does not "
                        + "change your medicines. Ask your doctor to confirm your targets.")
                .setCancelable(false)
                .setPositiveButton("I understand", (d, w) -> {
                    Reminders.prefs(this).edit().putBoolean("welcomed", true).apply();
                    askForNotifications();
                })
                .show();
    }

    private void askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    // ---------- Screens ----------

    private void showHome() {
        start("Daily Care", true);
        long today = today();
        heading("Today's message");
        text(Tips.forDay(today));

        heading("Today's tablets");
        List<Db.Medicine> meds = Db.get(this).medicines();
        if (meds.isEmpty()) text("No tablets added yet.");
        Calendarish now = new Calendarish();
        for (Db.Medicine m : meds) {
            for (int minute : m.times) {
                int status = Db.get(this).dose(m.id, today, minute);
                String state = status == 1 ? "taken" : status == 0 ? "skipped"
                        : minute <= now.minuteOfDay ? "DUE" : "later";
                button(Plan.formatTime(minute) + "  " + m.name + "  (" + state + ")",
                        v -> markDose(m, today, minute));
            }
            if (Plan.needsRefill(m.stock, m.perDose, m.times.size())) {
                warning(m.name + ": " + Plan.daysLeft(m.stock, m.perDose, m.times.size())
                        + " days of tablets left. Please refill.");
            }
        }

        heading("Record");
        button("Blood pressure", v -> showBp());
        button("Sugar", v -> showSugar());
        button("Exercise", v -> showExercise());
        button("Stress and breathing", v -> showStress());

        heading("Manage");
        button("My tablets", v -> showMedicines());
        button("Trends and doctor report", v -> showTrends());
        button("History", v -> showHistory());
        button("Reminders and targets", v -> showSettings());
        button("Emergency: call 112", v -> call112());
    }

    private void showBp() {
        start("Blood pressure", false);
        text("Sit quietly for 5 minutes. Use a cuff monitor.");
        EditText sys = number("Top number (systolic)");
        EditText dia = number("Bottom number (diastolic)");
        EditText pulse = number("Pulse (optional)");
        button("Save", v -> {
            int s = intOf(sys);
            int d = intOf(dia);
            boolean hasPulse = pulse.getText().length() > 0;
            int p = hasPulse ? intOf(pulse) : 0;
            if (!Rules.validBp(s, d) || (hasPulse && !Rules.validPulse(p))) {
                toast("Please check the numbers");
                return;
            }
            Db.get(this).addReading(Db.BP, s, d, p, "");
            showResult(Rules.bp(s, d, targets()));
        });
    }

    private void showSugar() {
        start("Sugar", false);
        EditText value = number("Sugar in mg/dL");
        List<String> labels = new ArrayList<>();
        for (Rules.SugarTag tag : Rules.SugarTag.values()) labels.add(tag.label);
        Spinner when = spinner(labels);
        button("Save", v -> {
            int mgdl = intOf(value);
            if (!Rules.validSugar(mgdl)) {
                toast("Please enter a value from 20 to 600");
                return;
            }
            Rules.SugarTag tag = Rules.SugarTag.values()[when.getSelectedItemPosition()];
            Db.get(this).addReading(Db.SUGAR, mgdl, 0, 0, tag.label);
            showResult(Rules.sugar(mgdl, tag, targets()));
        });
    }

    private void showExercise() {
        start("Exercise", false);
        int week = 0;
        for (Db.Reading r : Db.get(this).readings(Db.EXERCISE, weekAgo(), 500)) week += r.v1;
        heading(week + " of " + Plan.EXERCISE_GOAL_MINUTES + " minutes in the last 7 days");
        text("Some diabetes tablets can cause low sugar, so carry glucose with you. "
                + "Ask your doctor before starting harder exercise. Stop for chest pain, "
                + "fainting or unusual breathlessness, and call 112 if it is severe.");
        List<String> types = new ArrayList<>();
        Collections.addAll(types, "Walking", "Cycling", "Yoga", "Strength", "Other");
        Spinner type = spinner(types);
        EditText minutes = number("Minutes");
        button("Save", v -> {
            int m = intOf(minutes);
            if (m < 1 || m > 600) {
                toast("Please enter 1 to 600 minutes");
                return;
            }
            Db.get(this).addReading(Db.EXERCISE, m, 0, 0, type.getSelectedItem().toString());
            showExercise();
        });
    }

    private void showStress() {
        start("Stress and breathing", false);
        List<Integer> ratings = new ArrayList<>();
        for (Db.Reading r : Db.get(this).readings(Db.STRESS, weekAgo(), 500)) ratings.add(r.v1);
        if (Plan.stressStaysHigh(ratings)) {
            warning("Stress has been high this week. Talking to your doctor or someone you trust can help.");
        }
        text("How stressed do you feel now?");
        EditText note = field("What is on your mind? (optional)", InputType.TYPE_CLASS_TEXT);
        String[] levels = {"1  Calm", "2  A little", "3  Moderate", "4  High", "5  Very high"};
        for (int i = 0; i < levels.length; i++) {
            int rating = i + 1;
            button(levels[i], v -> {
                Db.get(this).addReading(Db.STRESS, rating, 0, 0, note.getText().toString().trim());
                toast("Saved");
                showStress();
            });
        }
        heading("One minute of slow breathing");
        TextView guide = text("Sit comfortably and press Start.");
        button("Start", v -> breathe(guide));
    }

    private void breathe(TextView guide) {
        handler.removeCallbacksAndMessages(null);
        for (int round = 0; round < 6; round++) {
            long begin = round * 10_000L;
            handler.postDelayed(() -> guide.setText("Breathe in slowly (4 seconds)"), begin);
            handler.postDelayed(() -> guide.setText("Breathe out slowly (6 seconds)"), begin + 4_000);
        }
        handler.postDelayed(() -> guide.setText("Done. Well done for taking the time."), 60_000);
    }

    private void showMedicines() {
        start("My tablets", false);
        for (Db.Medicine m : Db.get(this).medicines()) {
            StringBuilder times = new StringBuilder();
            for (int t : m.times) times.append(Plan.formatTime(t)).append("  ");
            heading(m.name);
            text(times.toString().trim() + "\n" + m.perDose + " per dose"
                    + (m.stock >= 0 ? ", " + m.stock + " left" : ""));
            if (m.stock >= 0) button("Add refill", v -> refill(m));
            button("Remove " + m.name, v -> confirm("Remove " + m.name + "?", () -> {
                Reminders.cancelMedicine(this, m.id);
                Db.get(this).deleteMedicine(m.id);
                showMedicines();
            }));
        }
        heading("Add a tablet");
        text("Copy the name and times exactly from the prescription.");
        EditText name = field("Name and strength", InputType.TYPE_CLASS_TEXT);
        EditText times = field("Times, 24-hour, e.g. 08:00, 20:00", InputType.TYPE_CLASS_TEXT);
        EditText perDose = field("Tablets per dose, e.g. 1 or 0.5",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText stock = field("Tablets in hand (optional)",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        button("Save tablet", v -> {
            String n = name.getText().toString().trim();
            List<Integer> parsed = Plan.parseTimes(times.getText().toString());
            double dose = doubleOf(perDose);
            double inHand = stock.getText().length() == 0 ? -1 : doubleOf(stock);
            if (n.isEmpty() || parsed == null || dose <= 0 || dose > 10
                    || (stock.getText().length() > 0 && inHand < 0)) {
                toast("Please check the name, times and number of tablets");
                return;
            }
            StringBuilder joined = new StringBuilder();
            for (int t : parsed) {
                if (joined.length() > 0) joined.append(',');
                joined.append(Plan.formatTime(t));
            }
            long id = Db.get(this).addMedicine(n, joined.toString(), dose, inHand);
            Reminders.scheduleMedicine(this, Db.get(this).medicine(id));
            showMedicines();
        });
    }

    private void showTrends() {
        start("Trends", false);
        Rules.Targets t = targets();

        heading("Blood pressure, last 30 readings");
        List<Db.Reading> bp = Db.get(this).readings(Db.BP, 0, 30);
        Collections.reverse(bp);
        if (bp.isEmpty()) {
            text("No readings yet.");
        } else {
            List<int[]> series = new ArrayList<>();
            series.add(bp.stream().mapToInt(r -> r.v1).toArray());
            series.add(bp.stream().mapToInt(r -> r.v2).toArray());
            chart(new ChartView(this, series, new int[] {Color.rgb(176, 0, 32), Color.rgb(21, 101, 192)},
                    new int[] {t.sysBelow, t.diaBelow}));
            text("Red: top number. Blue: bottom number. Dashed: targets.");
        }

        heading("Fasting sugar, last 30 readings");
        List<Db.Reading> fasting = new ArrayList<>();
        for (Db.Reading r : Db.get(this).readings(Db.SUGAR, 0, 500)) {
            if (Rules.SugarTag.FASTING.label.equals(r.label) && fasting.size() < 30) fasting.add(r);
        }
        Collections.reverse(fasting);
        if (fasting.isEmpty()) {
            text("No fasting readings yet.");
        } else {
            List<int[]> series = new ArrayList<>();
            series.add(fasting.stream().mapToInt(r -> r.v1).toArray());
            chart(new ChartView(this, series, new int[] {Color.rgb(46, 125, 50)},
                    new int[] {t.fastingMin, t.fastingMax}));
        }
        button("Share report with doctor", v -> shareReport());
    }

    private void showHistory() {
        start("History", false);
        List<Db.Reading> all = Db.get(this).readings(null, 0, 60);
        if (all.isEmpty()) text("Nothing recorded yet.");
        else text("Tap an entry to delete it if it is wrong.");
        for (Db.Reading r : all) {
            button(describe(r), v -> confirm("Delete this entry?", () -> {
                Db.get(this).deleteReading(r.id);
                showHistory();
            }));
        }
    }

    private void showSettings() {
        start("Reminders and targets", false);
        if (!Reminders.canBeExact(this)) {
            warning("Reminders may arrive late on this phone.");
            button("Allow on-time reminders", v -> startActivity(new Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))));
        }
        button("Allow notifications", v -> startActivity(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));

        heading("Daily reminders");
        for (Reminders.Daily d : Reminders.Daily.values()) {
            String label = d == Reminders.Daily.BP_MORNING ? "Blood pressure, morning"
                    : d == Reminders.Daily.BP_EVENING ? "Blood pressure, evening" : d.title;
            CheckBox on = new CheckBox(this);
            on.setText(label);
            on.setTextSize(18);
            on.setChecked(Reminders.enabled(this, d));
            on.setOnCheckedChangeListener((b, checked) ->
                    Reminders.set(this, d, checked, Reminders.minute(this, d)));
            page.addView(on);
            int minute = Reminders.minute(this, d);
            button("Time: " + Plan.formatTime(minute), v -> new TimePickerDialog(this, (picker, h, m) -> {
                Reminders.set(this, d, Reminders.enabled(this, d), h * 60 + m);
                showSettings();
            }, minute / 60, minute % 60, true).show());
        }

        heading("Targets from your doctor");
        Rules.Targets t = targets();
        EditText sys = labelled("Blood pressure: top number below", t.sysBelow);
        EditText dia = labelled("Blood pressure: bottom number below", t.diaBelow);
        EditText low = labelled("Sugar before food: from", t.fastingMin);
        EditText high = labelled("Sugar before food: up to", t.fastingMax);
        EditText after = labelled("Sugar 2 hours after food: below", t.afterMealBelow);
        button("Save targets", v -> {
            Rules.Targets n = new Rules.Targets();
            n.sysBelow = intOf(sys);
            n.diaBelow = intOf(dia);
            n.fastingMin = intOf(low);
            n.fastingMax = intOf(high);
            n.afterMealBelow = intOf(after);
            if (!Rules.validTargets(n)) {
                toast("Those targets look unusual. Please check with your doctor.");
                return;
            }
            Reminders.prefs(this).edit()
                    .putInt("sys", n.sysBelow).putInt("dia", n.diaBelow)
                    .putInt("fmin", n.fastingMin).putInt("fmax", n.fastingMax)
                    .putInt("after", n.afterMealBelow).apply();
            toast("Saved");
        });
    }

    // ---------- Actions ----------

    private void markDose(Db.Medicine m, long day, int minute) {
        new AlertDialog.Builder(this)
                .setTitle(m.name + " at " + Plan.formatTime(minute))
                .setMessage("If you missed a dose, do not double the next one unless your doctor says so.")
                .setPositiveButton("Taken", (d, w) -> {
                    Db.get(this).recordDose(m.id, day, minute, true);
                    showHome();
                })
                .setNegativeButton("Skipped", (d, w) -> {
                    Db.get(this).recordDose(m.id, day, minute, false);
                    showHome();
                })
                .setNeutralButton("Cancel", null)
                .show();
    }

    private void refill(Db.Medicine m) {
        EditText amount = new EditText(this);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER);
        amount.setHint("Tablets added");
        new AlertDialog.Builder(this)
                .setTitle("Refill " + m.name)
                .setView(amount)
                .setPositiveButton("Add", (d, w) -> {
                    int n = intOf(amount);
                    if (n > 0) Db.get(this).setStock(m.id, m.stock + n);
                    showMedicines();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showResult(Rules.Result r) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(r.title)
                .setMessage(r.advice)
                .setCancelable(false)
                .setPositiveButton("OK", (d, w) -> showHome());
        if (r.level == Rules.Level.URGENT || r.lowSugar) {
            b.setNegativeButton("Call 112", (d, w) -> {
                showHome();
                call112();
            });
        }
        if (r.lowSugar) {
            b.setNeutralButton("Remind me in 15 min", (d, w) -> {
                Reminders.recheckSugarInFifteenMinutes(this);
                showHome();
            });
        }
        b.show();
    }

    private void call112() {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")));
        } catch (ActivityNotFoundException e) {
            toast("Please dial 112 from a phone");
        }
    }

    private void shareReport() {
        long since = System.currentTimeMillis() - 30 * DAY_MS;
        StringBuilder out = new StringBuilder("Daily Care report, last 30 days\n");
        Rules.Targets t = targets();
        out.append("Targets: BP below ").append(t.sysBelow).append('/').append(t.diaBelow)
                .append("; sugar before food ").append(t.fastingMin).append('-').append(t.fastingMax)
                .append(", after food below ").append(t.afterMealBelow).append("\n\nTablets:\n");
        for (Db.Medicine m : Db.get(this).medicines()) {
            out.append("- ").append(m.name).append(", ").append(m.perDose).append(" per dose, ")
                    .append(m.times.size()).append(" time(s) a day\n");
        }
        int[] doses = Db.get(this).doseCounts(today() - 29);
        out.append("Doses recorded: ").append(doses[0]).append(" taken, ").append(doses[1])
                .append(" skipped\n\nReadings, newest first:\n");
        for (Db.Reading r : Db.get(this).readings(null, since, 1000)) {
            if (!Db.STRESS.equals(r.kind)) out.append(describe(r)).append('\n');
        }
        out.append("\nStress ratings (1 calm, 5 very high):\n");
        for (Db.Reading r : Db.get(this).readings(Db.STRESS, since, 1000)) {
            out.append(stamp(r.ts)).append("  ").append(r.v1).append('\n');
        }
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, out.toString());
        startActivity(Intent.createChooser(send, "Share report"));
    }

    // ---------- Helpers ----------

    private static final class Calendarish {
        final int minuteOfDay;
        Calendarish() {
            java.time.LocalTime now = java.time.LocalTime.now();
            minuteOfDay = now.getHour() * 60 + now.getMinute();
        }
    }

    private String describe(Db.Reading r) {
        String when = stamp(r.ts) + "  ";
        switch (r.kind) {
            case Db.BP:
                return when + "BP " + r.v1 + "/" + r.v2 + (r.v3 > 0 ? ", pulse " + r.v3 : "");
            case Db.SUGAR:
                return when + "Sugar " + r.v1 + " (" + r.label + ")";
            case Db.EXERCISE:
                return when + r.label + " " + r.v1 + " min";
            default:
                return when + "Stress " + r.v1 + " of 5" + (r.label.isEmpty() ? "" : ": " + r.label);
        }
    }

    private static String stamp(long ms) {
        return new SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new Date(ms));
    }

    private Rules.Targets targets() {
        SharedPreferences p = Reminders.prefs(this);
        Rules.Targets t = new Rules.Targets();
        t.sysBelow = p.getInt("sys", t.sysBelow);
        t.diaBelow = p.getInt("dia", t.diaBelow);
        t.fastingMin = p.getInt("fmin", t.fastingMin);
        t.fastingMax = p.getInt("fmax", t.fastingMax);
        t.afterMealBelow = p.getInt("after", t.afterMealBelow);
        return t;
    }

    private static long today() {
        return Plan.epochDay(System.currentTimeMillis(), ZoneId.systemDefault());
    }

    private static long weekAgo() {
        return System.currentTimeMillis() - 7 * DAY_MS;
    }

    private void start(String title, boolean home) {
        handler.removeCallbacksAndMessages(null);
        onHome = home;
        ScrollView scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        page.setPadding(pad, pad, pad, pad);
        scroll.addView(page);
        // Keep content clear of the status bar, navigation bar and keyboard.
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            }
            return insets;
        });
        setContentView(scroll);
        TextView t = text(title);
        t.setTextSize(28);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        if (!home) button("Back", v -> showHome());
    }

    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(18);
        t.setPadding(0, dp(6), 0, dp(6));
        page.addView(t);
        return t;
    }

    private void heading(String s) {
        TextView t = text(s);
        t.setTextSize(22);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(18), 0, dp(6));
    }

    private void warning(String s) {
        text(s).setTextColor(Color.rgb(176, 0, 32));
    }

    private void button(String label, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setMinHeight(dp(56));
        b.setOnClickListener(action);
        page.addView(b);
    }

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setTextSize(20);
        page.addView(e);
        return e;
    }

    private EditText number(String hint) {
        return field(hint, InputType.TYPE_CLASS_NUMBER);
    }

    private EditText labelled(String label, int value) {
        text(label);
        EditText e = number(label);
        e.setText(String.valueOf(value));
        return e;
    }

    private Spinner spinner(List<String> items) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        s.setMinimumHeight(dp(56));
        page.addView(s);
        return s;
    }

    private void chart(ChartView view) {
        page.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(220)));
    }

    private void confirm(String question, Runnable yes) {
        new AlertDialog.Builder(this)
                .setMessage(question)
                .setPositiveButton("Yes", (d, w) -> yes.run())
                .setNegativeButton("No", null)
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static int intOf(EditText e) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static double doubleOf(EditText e) {
        try {
            return Double.parseDouble(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}
