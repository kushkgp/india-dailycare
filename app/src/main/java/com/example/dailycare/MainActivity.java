package com.example.dailycare;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.IntentSender;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.graphics.drawable.GradientDrawable;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.dailycare.core.Plan;
import com.example.dailycare.core.Progress;
import com.example.dailycare.core.Rules;
import com.example.dailycare.core.Tips;

import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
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
    private Ui ui;
    private LinearLayout page;
    private boolean onHome = true;
    private JSONObject activeFamily;
    private int familyRange = 0;
    private int familyRequest = 0;
    private String pendingFamilyId;
    private String pendingFamilyName;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            pendingFamilyId = state.getString("family_id");
            pendingFamilyName = state.getString("family_name");
        }
        ui = new Ui(this);
        Reminders.scheduleAll(this);
        Drive.changed(this);
        showHome();
        if (!Reminders.prefs(this).getBoolean("welcomed", false)) welcome();
        else if (state == null) handleFamilyLink(getIntent());
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("family_id", pendingFamilyId);
        state.putString("family_name", pendingFamilyName);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Reminders.prefs(this).getBoolean("welcomed", false)) handleFamilyLink(intent);
    }

    private void handleFamilyLink(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();
        if (uri == null && intent != null && Intent.ACTION_SEND.equals(intent.getAction())) {
            CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (shared != null) {
                java.util.regex.Matcher match = java.util.regex.Pattern.compile("dailycare://family\\?[^\\s]+")
                        .matcher(shared.toString());
                if (match.find()) uri = Uri.parse(match.group());
            }
            if (uri == null) { message("This message has no Daily Care family link."); return; }
        }
        if (uri == null || !"dailycare".equals(uri.getScheme()) || !"family".equals(uri.getHost())) return;
        String id = uri.getQueryParameter("sheet");
        String name = uri.getQueryParameter("name");
        if (id == null || !id.matches("[A-Za-z0-9_-]{10,200}") || name == null
                || name.trim().isEmpty() || name.length() > 60) {
            message("This family link is invalid.");
            return;
        }
        String displayName = name.trim();
        new AlertDialog.Builder(this).setTitle("Add family member?")
                .setMessage("Add " + displayName + " to Family progress? Google may ask you to approve access to the shared sheet.")
                .setNegativeButton("Cancel", null).setPositiveButton("Continue", (d, w) -> {
                    pendingFamilyId = id;
                    pendingFamilyName = displayName;
                    pickFamilySheet();
                }).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (onHome) showHome();
        else if (activeFamily != null) loadFamily(activeFamily, familyRange);
    }

    @Override
    protected void onPause() {
        if (activeFamily != null) handler.removeCallbacksAndMessages(null);
        super.onPause();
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
                    handleFamilyLink(getIntent());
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
        start(null, "Home");
        long today = today();
        java.time.LocalTime time = java.time.LocalTime.now();
        String greeting = time.getHour() < 12 ? "Good morning"
                : time.getHour() < 17 ? "Good afternoon" : "Good evening";
        LinearLayout header = ui.row();
        header.addView(ui.text("Daily Care", 28, R.color.text, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        android.widget.Button sos = ui.danger("Call 112", v -> call112());
        sos.setContentDescription("Emergency: call 112");
        header.addView(sos);
        page.addView(header, Ui.wide());
        page.addView(ui.text(greeting + "  \u00B7  "
                + new SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(new Date()),
                16, R.color.muted, false));

        LinearLayout hero = ui.column();
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {ui.color(R.color.hero_start), ui.color(R.color.hero_end)});
        gradient.setCornerRadius(ui.dp(24));
        hero.setBackground(gradient);
        hero.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(20));
        LinearLayout heroTitle = ui.row();
        ImageView bulb = ui.icon(R.drawable.ic_bulb, R.color.surface);
        bulb.setColorFilter(0xFFFFFFFF);
        heroTitle.addView(bulb, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        TextView label = ui.text("  Today's health note", 14, R.color.surface, true);
        label.setTextColor(0xCCFFFFFF);
        heroTitle.addView(label);
        hero.addView(heroTitle);
        TextView tip = ui.text(Tips.forDay(today), 18, R.color.surface, false);
        tip.setTextColor(0xFFFFFFFF);
        hero.addView(tip, ui.spaced(8));
        page.addView(hero, ui.spaced(16));

        todayChecklist(today);

        section("Today's tablets");
        List<Db.Medicine> meds = Db.get(this).medicines();
        LinearLayout tablets = card();
        if (meds.isEmpty()) tablets.addView(ui.text("No tablets added yet.", 16, R.color.muted, false));
        int nowMinute = time.getHour() * 60 + time.getMinute();
        for (Db.Medicine m : meds) {
            for (int minute : m.times) {
                int status = Db.get(this).dose(m.id, today, minute);
                String state = status == 1 ? "taken" : status == 0 ? "skipped"
                        : minute <= nowMinute ? "due" : "later";
                tablets.addView(doseRow(m, today, minute, state), Ui.wide());
            }
            if (Plan.needsRefill(m.stock, m.perDose, m.times.size())) {
                banner(tablets, m.name + ": " + Plan.daysLeft(m.stock, m.perDose, m.times.size())
                        + " days of tablets left. Please refill.", R.color.warn, R.color.warn_bg);
            }
        }

        section("Record");
        List<Db.Reading> bp = Db.get(this).readings(Db.BP, 0, 1);
        List<Db.Reading> sugar = Db.get(this).readings(Db.SUGAR, 0, 1);
        List<Db.Reading> stress = Db.get(this).readings(Db.STRESS, 0, 1);
        LinearLayout first = ui.row();
        tile(first, R.drawable.ic_app, R.color.rose, R.color.rose_bg, "Blood pressure",
                bp.isEmpty() ? "No reading yet" : "Last " + bp.get(0).v1 + "/" + bp.get(0).v2, v -> showBp());
        tile(first, R.drawable.ic_drop, R.color.amber, R.color.amber_bg, "Sugar",
                sugar.isEmpty() ? "No reading yet" : "Last " + sugar.get(0).v1 + " mg/dL", v -> showSugar());
        page.addView(first, Ui.wide());
        LinearLayout second = ui.row();
        tile(second, R.drawable.ic_walk, R.color.leaf, R.color.leaf_bg, "Exercise",
                weekMinutes() + " of " + Plan.EXERCISE_GOAL_MINUTES + " min this week", v -> showExercise());
        tile(second, R.drawable.ic_leaf, R.color.violet, R.color.violet_bg, "Stress and breathing",
                stress.isEmpty() ? "Check in" : "Last " + stress.get(0).v1 + " of 5", v -> showStress());
        page.addView(second, ui.spaced(12));

        menuRow(R.drawable.ic_pill, R.color.blue, R.color.blue_bg, "My tablets",
                "Add, refill or remove", v -> showMedicines());
        menuRow(R.drawable.ic_history, R.color.violet, R.color.violet_bg, "Check-ups",
                checkupLine(today), v -> showCheckups());
        menuRow(R.drawable.ic_trend, R.color.blue, R.color.blue_bg, "Family progress",
                "View shared family records", v -> showFamily());
    }

    private void showBp() {
        start("Blood pressure", null);
        LinearLayout form = card();
        banner(form, "Sit quietly for 5 minutes. Use a cuff monitor.", R.color.blue, R.color.blue_bg);
        EditText sys = number(form, "Top number (systolic)", "mmHg");
        EditText dia = number(form, "Bottom number (diastolic)", "mmHg");
        EditText pulse = number(form, "Pulse (optional)", "beats a minute");
        form.addView(ui.primary("Save", v -> {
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
        }), ui.spaced(18));
    }

    private void showSugar() {
        start("Sugar", null);
        LinearLayout form = card();
        EditText value = number(form, "Sugar reading", "mg/dL");
        form.addView(ui.text("When was it taken?", 15, R.color.muted, true), ui.spaced(14));
        Rules.SugarTag[] tags = Rules.SugarTag.values();
        String[] labels = new String[tags.length];
        for (int i = 0; i < tags.length; i++) labels[i] = tags[i].label;
        int[] chosen = choices(form, labels, 2);
        form.addView(ui.primary("Save", v -> {
            int mgdl = intOf(value);
            if (!Rules.validSugar(mgdl)) {
                toast("Please enter a value from 20 to 600");
                return;
            }
            Rules.SugarTag tag = tags[chosen[0]];
            Db.get(this).addReading(Db.SUGAR, mgdl, 0, 0, tag.label);
            showResult(Rules.sugar(mgdl, tag, targets()));
        }), ui.spaced(18));
    }

    private void showExercise() {
        start("Exercise", null);
        int week = weekMinutes();
        LinearLayout progress = card();
        progress.addView(ui.text(week + " of " + Plan.EXERCISE_GOAL_MINUTES + " minutes in the last 7 days",
                20, R.color.text, true));
        progress.addView(progressBar(week, Plan.EXERCISE_GOAL_MINUTES, R.color.leaf), ui.spaced(12));

        LinearLayout form = card();
        form.addView(ui.text("What did you do?", 15, R.color.muted, true));
        String[] types = {"Walking", "Cycling", "Yoga", "Strength", "Other"};
        int[] chosen = choices(form, types, 3);
        EditText minutes = number(form, "Time spent", "minutes");
        form.addView(ui.primary("Save", v -> {
            int m = intOf(minutes);
            if (m < 1 || m > 600) {
                toast("Please enter 1 to 600 minutes");
                return;
            }
            Db.get(this).addReading(Db.EXERCISE, m, 0, 0, types[chosen[0]]);
            showExercise();
        }), ui.spaced(18));

        banner(page, "Some diabetes tablets can cause low sugar, so carry glucose with you. "
                + "Ask your doctor before starting harder exercise. Stop for chest pain, "
                + "fainting or unusual breathlessness, and call 112 if it is severe.",
                R.color.warn, R.color.warn_bg);
    }

    private void showStress() {
        start("Stress and breathing", null);
        List<Integer> ratings = new ArrayList<>();
        for (Db.Reading r : Db.get(this).readings(Db.STRESS, weekAgo(), 500)) ratings.add(r.v1);
        if (Plan.stressStaysHigh(ratings)) {
            banner(page, "Stress has been high this week. Talking to your doctor or someone you trust can help.",
                    R.color.danger, R.color.danger_bg);
        }
        LinearLayout check = card();
        check.addView(ui.text("How stressed do you feel now?", 19, R.color.text, true));
        EditText note = field(check, "Note (optional)", "What is on your mind?",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        String[] levels = {"Calm", "A little", "Moderate", "High", "Very high"};
        int[] text = {R.color.leaf, R.color.leaf, R.color.amber, R.color.rose, R.color.rose};
        int[] fill = {R.color.leaf_bg, R.color.leaf_bg, R.color.amber_bg, R.color.rose_bg, R.color.rose_bg};
        for (int i = 0; i < levels.length; i++) {
            int rating = i + 1;
            LinearLayout row = ui.row();
            row.setBackground(ui.touchable(ui.shape(fill[i], 16)));
            row.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
            row.addView(ui.text(rating + "   " + levels[i], 18, text[i], true));
            row.setContentDescription("Stress " + rating + ", " + levels[i]);
            row.setOnClickListener(v -> {
                Db.get(this).addReading(Db.STRESS, rating, 0, 0, note.getText().toString().trim());
                toast("Saved");
                showStress();
            });
            check.addView(row, ui.spaced(8));
        }

        LinearLayout breathing = card();
        breathing.setGravity(Gravity.CENTER_HORIZONTAL);
        breathing.addView(ui.text("One minute of slow breathing", 19, R.color.text, true));
        View circle = new View(this);
        GradientDrawable round = ui.shape(R.color.violet_bg, 0);
        round.setShape(GradientDrawable.OVAL);
        round.setStroke(ui.dp(4), ui.color(R.color.violet));
        circle.setBackground(round);
        circle.setScaleX(0.55f);
        circle.setScaleY(0.55f);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(140), ui.dp(140));
        size.topMargin = ui.dp(12);
        breathing.addView(circle, size);
        TextView guide = ui.text("Sit comfortably and press Start.", 17, R.color.muted, false);
        guide.setGravity(Gravity.CENTER);
        breathing.addView(guide, ui.spaced(8));
        breathing.addView(ui.primary("Start", v -> breathe(guide, circle)), ui.spaced(12));
    }

    private void breathe(TextView guide, View circle) {
        handler.removeCallbacksAndMessages(null);
        for (int round = 0; round < 6; round++) {
            long begin = round * 10_000L;
            handler.postDelayed(() -> {
                guide.setText("Breathe in slowly (4 seconds)");
                circle.animate().scaleX(1f).scaleY(1f).setDuration(4_000);
            }, begin);
            handler.postDelayed(() -> {
                guide.setText("Breathe out slowly (6 seconds)");
                circle.animate().scaleX(0.55f).scaleY(0.55f).setDuration(6_000);
            }, begin + 4_000);
        }
        handler.postDelayed(() -> guide.setText("Done. Well done for taking the time."), 60_000);
    }

    private void showMedicines() {
        start("My tablets", null);
        for (Db.Medicine m : Db.get(this).medicines()) {
            LinearLayout item = card();
            LinearLayout top = ui.row();
            top.addView(ui.badge(R.drawable.ic_pill, R.color.blue, R.color.blue_bg));
            LinearLayout about = ui.column();
            about.setPadding(ui.dp(14), 0, 0, 0);
            about.addView(ui.text(m.name, 19, R.color.text, true));
            StringBuilder times = new StringBuilder();
            for (int t : m.times) times.append(times.length() > 0 ? ", " : "").append(Plan.formatTime(t));
            about.addView(ui.text(times + "\n" + amount(m.perDose) + " per dose"
                    + (m.stock >= 0 ? "  \u00B7  " + amount(m.stock) + " left" : ""), 15, R.color.muted, false));
            top.addView(about);
            item.addView(top);
            if (m.stock >= 0) item.addView(ui.secondary("Add refill", v -> refill(m)), ui.spaced(12));
            item.addView(ui.danger("Remove " + m.name, v -> confirm("Remove " + m.name + "?", () -> {
                Reminders.cancelMedicine(this, m.id);
                Db.get(this).deleteMedicine(m.id);
                showMedicines();
            })), ui.spaced(8));
        }
        section("Add a tablet");
        LinearLayout form = card();
        banner(form, "Copy the name and times exactly from the prescription.", R.color.blue, R.color.blue_bg);
        EditText name = field(form, "Name and strength", "Name on the strip", InputType.TYPE_CLASS_TEXT);
        EditText times = field(form, "Times (24-hour)", "08:00, 20:00", InputType.TYPE_CLASS_TEXT);
        EditText perDose = field(form, "Tablets per dose", "1 or 0.5",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText stock = field(form, "Tablets in hand (optional)", "For refill warnings",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(ui.primary("Save tablet", v -> {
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
        }), ui.spaced(18));
    }

    private void showTrends() {
        start("Progress", "Progress");
        Rules.Targets t = targets();
        weekSummary(t);
        section("Trends");

        LinearLayout pressure = card();
        pressure.addView(ui.text("Blood pressure", 19, R.color.text, true));
        pressure.addView(ui.text("Last 30 readings", 14, R.color.muted, false));
        List<Db.Reading> bp = Db.get(this).readings(Db.BP, 0, 30);
        Collections.reverse(bp);
        if (bp.isEmpty()) {
            pressure.addView(ui.text("No readings yet.", 16, R.color.muted, false), ui.spaced(12));
        } else {
            List<int[]> series = new ArrayList<>();
            series.add(bp.stream().mapToInt(r -> r.v1).toArray());
            series.add(bp.stream().mapToInt(r -> r.v2).toArray());
            chart(pressure, new ChartView(this, series,
                    new int[] {ui.color(R.color.rose), ui.color(R.color.blue)},
                    new int[] {t.sysBelow, t.diaBelow}));
            LinearLayout legend = ui.row();
            legend.addView(ui.pill("Top number", R.color.rose, R.color.rose_bg));
            TextView bottom = ui.pill("Bottom number", R.color.blue, R.color.blue_bg);
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            gap.leftMargin = ui.dp(8);
            legend.addView(bottom, gap);
            pressure.addView(legend, ui.spaced(10));
            pressure.addView(ui.text("Dashed lines are your targets.", 14, R.color.muted, false), ui.spaced(6));
        }

        LinearLayout sugarCard = card();
        sugarCard.addView(ui.text("Fasting sugar", 19, R.color.text, true));
        sugarCard.addView(ui.text("Last 30 readings, mg/dL", 14, R.color.muted, false));
        List<Db.Reading> fasting = new ArrayList<>();
        for (Db.Reading r : Db.get(this).readings(Db.SUGAR, 0, 500)) {
            if (Rules.SugarTag.FASTING.label.equals(r.label) && fasting.size() < 30) fasting.add(r);
        }
        Collections.reverse(fasting);
        if (fasting.isEmpty()) {
            sugarCard.addView(ui.text("No fasting readings yet.", 16, R.color.muted, false), ui.spaced(12));
        } else {
            List<int[]> series = new ArrayList<>();
            series.add(fasting.stream().mapToInt(r -> r.v1).toArray());
            chart(sugarCard, new ChartView(this, series, new int[] {ui.color(R.color.amber)},
                    new int[] {t.fastingMin, t.fastingMax}));
        }
        page.addView(ui.primary("Share report with doctor", v -> shareReport()), ui.spaced(16));
        page.addView(ui.secondary("Share with family member", v -> shareLiveLink()), ui.spaced(12));
        page.addView(ui.secondary("Family progress", v -> showFamily()), ui.spaced(12));
    }

    private void showFamily() {
        start("Family progress", null);
        page.addView(ui.text("View a family member's shared Daily Care sheet. Their records stay separate "
                + "from yours.", 16, R.color.muted, false));
        page.addView(ui.primary("Add family member", v -> {
            pendingFamilyId = null;
            pendingFamilyName = null;
            pickFamilySheet();
        }), ui.spaced(14));
        page.addView(ui.secondary("Share with family member", v -> shareLiveLink()), ui.spaced(10));
        section("Family members");
        List<JSONObject> members = new FamilyMembers(this).list();
        if (members.isEmpty()) page.addView(ui.text("Ask the owner to share their sheet with your Google "
                + "account, then add the sheet here.", 16, R.color.muted, false));
        for (JSONObject member : members) {
            menuRow(R.drawable.ic_trend, R.color.blue, R.color.blue_bg, member.optString("name"),
                    "View progress", v -> loadFamily(member, 0));
        }
    }

    private void loadFamily(JSONObject member, int range) {
        start(member.optString("name"), null);
        activeFamily = member;
        familyRange = range;
        int request = familyRequest;
        page.addView(ui.text("Loading shared progress…", 16, R.color.muted, false));
        new Thread(() -> {
            try {
                JSONObject tabs = FamilyMembers.read(getApplicationContext(), member);
                runOnUiThread(() -> {
                    if (request == familyRequest && !isFinishing() && !isDestroyed())
                        renderFamily(member, range, new FamilyHistory(tabs, range), 50);
                });
            } catch (IOException | JSONException | RuntimeException e) {
                runOnUiThread(() -> {
                    if (request != familyRequest || isFinishing() || isDestroyed()) return;
                    page.removeAllViews();
                    page.addView(ui.text("Could not load the shared sheet. Check your connection and "
                            + "Google account access.", 16, R.color.muted, false));
                    page.addView(ui.primary("Retry", v -> loadFamily(member, range)), ui.spaced(12));
                    page.addView(ui.secondary("Family members", v -> showFamily()), ui.spaced(8));
                });
            }
        }).start();
    }

    private void renderFamily(JSONObject member, int range, FamilyHistory history, int limit) {
        start(member.optString("name"), null);
        activeFamily = member;
        familyRange = range;
        page.addView(ui.text("Shared progress · Read-only", 16, R.color.muted, false));
        LinearLayout ranges = ui.row();
        String[] labels = {"Week", "Month", "6 months"};
        for (int i = 0; i < labels.length; i++) {
            final int selected = i;
            Button button = i == range ? ui.primary(labels[i], v -> loadFamily(member, selected))
                    : ui.secondary(labels[i], v -> loadFamily(member, selected));
            ranges.addView(button, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        page.addView(ranges, ui.spaced(12));
        section("Daily trends");
        String[] titles = {"Blood pressure (mmHg)", "Sugar (mg/dL, all times)",
                "Exercise (total minutes)", "Stress (1–5)"};
        int[] colors = {R.color.rose, R.color.amber, R.color.leaf, R.color.violet};
        for (int i = 0; i < titles.length; i++) {
            LinearLayout box = card();
            box.addView(ui.text(titles[i], 19, R.color.text, true));
            List<int[]> series = history.series(i);
            if (series.isEmpty()) {
                box.addView(ui.text("No readings in this period.", 15, R.color.muted, false));
                continue;
            }
            int[] chartColors = series.size() == 2 ? new int[] {ui.color(R.color.rose), ui.color(R.color.blue)}
                    : new int[] {ui.color(colors[i])};
            chart(box, new ChartView(this, series, chartColors, new int[0]));
            box.addView(ui.text(i == 0 ? "Rose: top · Blue: bottom · Days with readings only"
                    : "Days with readings only", 14, R.color.muted, false));
        }
        section("Activity history");
        if (history.events.isEmpty()) page.addView(ui.text("No activity in this period.", 16, R.color.muted, false));
        for (int i = 0; i < Math.min(limit, history.events.size()); i++) {
            FamilyHistory.Event event = history.events.get(i);
            LinearLayout item = card();
            item.addView(ui.text(event.text, 17, R.color.text, true));
            item.addView(ui.text(stamp(event.time), 14, R.color.muted, false));
        }
        if (limit < history.events.size()) page.addView(ui.secondary("Show more activity",
                v -> renderFamily(member, range, history, limit + 50)), ui.spaced(12));
        page.addView(ui.secondary("Refresh", v -> loadFamily(member, range)), ui.spaced(12));
        page.addView(ui.secondary("Family members", v -> showFamily()), ui.spaced(8));
        page.addView(ui.danger("Remove family member", v -> confirm("Remove this family member from this phone?", () -> {
            new FamilyMembers(this).remove(member.optString("id"));
            showFamily();
        })), ui.spaced(8));
        handler.postDelayed(() -> loadFamily(member, range), 60_000);
    }

    private void showHistory() {
        start("History", "History");
        List<Db.Reading> all = Db.get(this).readings(null, 0, 60);
        page.addView(ui.text(all.isEmpty() ? "Nothing recorded yet." : "Tap an entry to delete it if it is wrong.",
                16, R.color.muted, false));
        for (Db.Reading r : all) {
            LinearLayout row = ui.row();
            row.setBackground(ui.touchable(ui.shape(R.color.surface, 18)));
            row.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
            switch (r.kind) {
                case Db.BP:
                    row.addView(ui.badge(R.drawable.ic_app, R.color.rose, R.color.rose_bg));
                    break;
                case Db.SUGAR:
                    row.addView(ui.badge(R.drawable.ic_drop, R.color.amber, R.color.amber_bg));
                    break;
                case Db.EXERCISE:
                    row.addView(ui.badge(R.drawable.ic_walk, R.color.leaf, R.color.leaf_bg));
                    break;
                default:
                    row.addView(ui.badge(R.drawable.ic_leaf, R.color.violet, R.color.violet_bg));
            }
            LinearLayout about = ui.column();
            about.setPadding(ui.dp(14), 0, 0, 0);
            about.addView(ui.text(summary(r), 17, R.color.text, true));
            about.addView(ui.text(stamp(r.ts), 14, R.color.muted, false));
            row.addView(about);
            row.setOnClickListener(v -> confirm("Delete this entry?", () -> {
                Db.get(this).deleteReading(r.id);
                showHistory();
            }));
            page.addView(row, ui.spaced(10));
        }
    }

    private void showSettings() {
        start("Settings", "Settings");
        if (!Reminders.canBeExact(this)) {
            banner(page, "Reminders may arrive late on this phone.", R.color.warn, R.color.warn_bg);
            page.addView(ui.secondary("Allow on-time reminders", v -> startActivity(new Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())))),
                    ui.spaced(8));
        }
        page.addView(ui.secondary("Allow notifications", v -> startActivity(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))), ui.spaced(8));

        menuRow(R.drawable.ic_history, R.color.blue, R.color.blue_bg, "Google Drive",
                Drive.enabled(this) ? "Saving your records to a sheet" : "Not connected", v -> showDrive());

        section("Daily reminders");
        LinearLayout list = card();
        for (Reminders.Daily d : Reminders.Daily.values()) {
            String label = d == Reminders.Daily.BP_MORNING ? "Blood pressure, morning"
                    : d == Reminders.Daily.BP_EVENING ? "Blood pressure, evening"
                    : d == Reminders.Daily.CHECKUP ? "Check-up reminders"
                    : d == Reminders.Daily.WEEKLY ? "Weekly summary (Sundays)" : d.title;
            Switch on = new Switch(this);
            on.setText(label);
            on.setTextSize(17);
            on.setTextColor(ui.color(R.color.text));
            on.setChecked(Reminders.enabled(this, d));
            on.setOnCheckedChangeListener((b, checked) ->
                    Reminders.set(this, d, checked, Reminders.minute(this, d)));
            list.addView(on, ui.spaced(12));
            int minute = Reminders.minute(this, d);
            TextView when = ui.pill("Time " + Plan.formatTime(minute), R.color.primary, R.color.bg);
            when.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
            when.setOnClickListener(v -> new TimePickerDialog(this, (picker, h, m) -> {
                Reminders.set(this, d, Reminders.enabled(this, d), h * 60 + m);
                showSettings();
            }, minute / 60, minute % 60, true).show());
            LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            small.topMargin = ui.dp(4);
            list.addView(when, small);
        }

        section("Targets from your doctor");
        Rules.Targets t = targets();
        LinearLayout form = card();
        EditText sys = labelled(form, "Blood pressure: top number below", t.sysBelow);
        EditText dia = labelled(form, "Blood pressure: bottom number below", t.diaBelow);
        EditText low = labelled(form, "Sugar before food: from", t.fastingMin);
        EditText high = labelled(form, "Sugar before food: up to", t.fastingMax);
        EditText after = labelled(form, "Sugar 2 hours after food: below", t.afterMealBelow);
        form.addView(ui.primary("Save targets", v -> {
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
            Drive.changed(this);
            toast("Saved");
        }), ui.spaced(18));
    }

    // ---------- Today, this week, check-ups ----------

    private void todayChecklist(long today) {
        long since = System.currentTimeMillis() - 2 * DAY_MS;
        boolean morning = false;
        boolean evening = false;
        boolean sugar = false;
        boolean exercise = false;
        boolean stress = false;
        for (Db.Reading r : Db.get(this).readings(null, since, 500)) {
            java.time.ZonedDateTime at = java.time.Instant.ofEpochMilli(r.ts).atZone(ZoneId.systemDefault());
            if (at.toLocalDate().toEpochDay() != today) continue;
            if (Db.BP.equals(r.kind)) {
                morning |= at.getHour() < 12;
                evening |= at.getHour() >= 17;
            }
            sugar |= Db.SUGAR.equals(r.kind);
            exercise |= Db.EXERCISE.equals(r.kind);
            stress |= Db.STRESS.equals(r.kind);
        }

        // Items follow the reminder switches, so people only see what they have to do.
        List<String> labels = new ArrayList<>();
        List<Boolean> done = new ArrayList<>();
        List<View.OnClickListener> actions = new ArrayList<>();
        int doses = 0;
        int taken = 0;
        for (Db.Medicine m : Db.get(this).medicines()) {
            for (int minute : m.times) {
                doses++;
                if (Db.get(this).dose(m.id, today, minute) == 1) taken++;
            }
        }
        if (doses > 0) {
            labels.add("Tablets: " + taken + " of " + doses + " taken");
            done.add(taken == doses);
            actions.add(null);
        }
        Reminders.Daily[] items = {Reminders.Daily.BP_MORNING, Reminders.Daily.BP_EVENING,
                Reminders.Daily.SUGAR, Reminders.Daily.EXERCISE, Reminders.Daily.STRESS};
        String[] names = {"Morning blood pressure", "Evening blood pressure", "Sugar check",
                "Walk or exercise", "Stress check-in"};
        boolean[] finished = {morning, evening, sugar, exercise, stress};
        View.OnClickListener[] open = {v -> showBp(), v -> showBp(), v -> showSugar(),
                v -> showExercise(), v -> showStress()};
        for (int i = 0; i < items.length; i++) {
            if (!Reminders.enabled(this, items[i])) continue;
            labels.add(names[i]);
            done.add(finished[i]);
            actions.add(open[i]);
        }

        section("Today");
        LinearLayout list = card();
        if (labels.isEmpty()) {
            list.addView(ui.text("All reminders are switched off.", 16, R.color.muted, false));
            return;
        }
        int count = Collections.frequency(done, Boolean.TRUE);
        list.addView(ui.text(count + " of " + labels.size() + " done", 18, R.color.text, true));
        list.addView(progressBar(count, labels.size(), R.color.primary), ui.spaced(8));
        for (int i = 0; i < labels.size(); i++) {
            boolean ticked = done.get(i);
            LinearLayout row = ui.row();
            row.setPadding(0, ui.dp(10), 0, ui.dp(10));
            TextView mark = ui.text(ticked ? "\u2713" : "", 16, R.color.ok, true);
            mark.setGravity(Gravity.CENTER);
            GradientDrawable circle = ticked ? ui.shape(R.color.ok_bg, 0)
                    : ui.outlined(R.color.surface, R.color.muted, 0);
            circle.setShape(GradientDrawable.OVAL);
            mark.setBackground(circle);
            row.addView(mark, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
            TextView label = ui.text(labels.get(i), 17, ticked ? R.color.muted : R.color.text, false);
            label.setPadding(ui.dp(12), 0, 0, 0);
            row.addView(label);
            row.setContentDescription(labels.get(i) + (ticked ? ", done" : ", to do"));
            if (actions.get(i) != null) {
                row.setBackground(ui.touchable(ui.shape(R.color.surface, 12)));
                row.setOnClickListener(actions.get(i));
            }
            list.addView(row, Ui.wide());
        }
    }

    private void weekSummary(Rules.Targets t) {
        ZoneId zone = ZoneId.systemDefault();
        long today = today();
        long now = System.currentTimeMillis();
        // Index 0 is the last 7 days, index 1 the 7 days before them.
        List<List<int[]>> bp = new ArrayList<>();
        List<List<int[]>> sugar = new ArrayList<>();
        int[] minutes = new int[2];
        for (int i = 0; i < 2; i++) {
            bp.add(new ArrayList<>());
            sugar.add(new ArrayList<>());
        }
        for (Db.Reading r : Db.get(this).readings(null, now - 15 * DAY_MS, 3000)) {
            long age = today - Plan.epochDay(r.ts, zone);
            if (age < 0 || age > 13) continue;
            int week = age < 7 ? 0 : 1;
            if (Db.BP.equals(r.kind)) bp.get(week).add(new int[] {r.v1, r.v2});
            if (Db.EXERCISE.equals(r.kind)) minutes[week] += r.v1;
            if (Db.SUGAR.equals(r.kind)) {
                for (Rules.SugarTag tag : Rules.SugarTag.values()) {
                    if (tag.label.equals(r.label)) sugar.get(week).add(new int[] {r.v1, tag.ordinal()});
                }
            }
        }
        int taken = 0;
        int expected = 0;
        for (Db.Medicine m : Db.get(this).medicines()) {
            int[] tally = Progress.doses(m.added, m.times, today - 6, today, now, zone,
                    (day, minute) -> Db.get(this).dose(m.id, day, minute));
            taken += tally[0];
            expected += tally[1];
        }

        section("This week");
        int[] average = Progress.averageBp(bp.get(0));
        int[] before = Progress.averageBp(bp.get(1));
        String detail = average == null ? "No readings in the last 7 days."
                : "Average " + average[0] + "/" + average[1] + " from " + count(bp.get(0).size(), "reading")
                        + "\n" + Progress.bpInTarget(bp.get(0), t) + " of " + bp.get(0).size() + " in target";
        if (before != null) detail += "\nWeek before: " + before[0] + "/" + before[1];
        statusCard("Blood pressure", Progress.bpStatus(bp.get(0), t), detail);

        detail = sugar.get(0).isEmpty() ? "No readings in the last 7 days."
                : Progress.sugarInTarget(sugar.get(0), t) + " of " + count(sugar.get(0).size(), "reading")
                        + " in target";
        Integer fasting = averageFasting(sugar.get(0));
        if (fasting != null) detail += "\nAverage fasting " + fasting + " mg/dL";
        Integer fastingBefore = averageFasting(sugar.get(1));
        if (fastingBefore != null) detail += "\nWeek before: fasting " + fastingBefore;
        statusCard("Sugar", Progress.sugarStatus(sugar.get(0), t), detail);

        statusCard("Tablets", Progress.tabletStatus(taken, expected),
                expected == 0 ? "No doses were due yet." : taken + " of " + count(expected, "dose") + " taken");
        statusCard("Exercise", Progress.exerciseStatus(minutes[0]), minutes[0] + " of "
                + Plan.EXERCISE_GOAL_MINUTES + " minutes\nWeek before: " + minutes[1] + " minutes");
        page.addView(ui.text("This is a guide from what you recorded, not a diagnosis.", 14,
                R.color.muted, false), ui.spaced(8));
    }

    private static Integer averageFasting(List<int[]> readings) {
        int sum = 0;
        int n = 0;
        for (int[] r : readings) {
            if (r[1] == Rules.SugarTag.FASTING.ordinal()) {
                sum += r[0];
                n++;
            }
        }
        return n == 0 ? null : Math.round((float) sum / n);
    }

    private static String count(int n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }

    private void statusCard(String title, Progress.Status status, String detail) {
        LinearLayout card = card();
        LinearLayout top = ui.row();
        top.addView(ui.text(title, 18, R.color.text, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        int text = status == Progress.Status.ON_TRACK ? R.color.ok : status == Progress.Status.WATCH
                ? R.color.warn : status == Progress.Status.DOCTOR ? R.color.danger : R.color.muted;
        int fill = status == Progress.Status.ON_TRACK ? R.color.ok_bg : status == Progress.Status.WATCH
                ? R.color.warn_bg : status == Progress.Status.DOCTOR ? R.color.danger_bg : R.color.bg;
        TextView pill = ui.pill(status.label, text, fill);
        pill.setContentDescription(title + ": " + status.label);
        top.addView(pill);
        card.addView(top, Ui.wide());
        card.addView(ui.text(detail, 15, R.color.muted, false), ui.spaced(6));
    }

    private String checkupLine(long today) {
        int overdue = 0;
        int soon = 0;
        int missing = 0;
        for (Progress.Check check : Progress.Check.values()) {
            long last = Checkups.last(this, check);
            if (last < 0) {
                missing++;
                continue;
            }
            long left = Progress.dueDay(last, Checkups.months(this, check)) - today;
            if (left < 0) overdue++;
            else if (left <= 30) soon++;
        }
        if (overdue > 0) return overdue + " overdue";
        if (soon > 0) return soon + " due within a month";
        if (missing > 0) return "Add dates for " + count(missing, "check-up");
        return "All up to date";
    }

    private void showCheckups() {
        start("Check-ups", null);
        long today = today();
        banner(page, "Usual gaps are shown. Your doctor may advise a different one.",
                R.color.blue, R.color.blue_bg);
        for (Progress.Check check : Progress.Check.values()) {
            long last = Checkups.last(this, check);
            int months = Checkups.months(this, check);
            LinearLayout item = card();
            item.addView(ui.text(check.label, 18, R.color.text, true));
            String state = "No date yet";
            String detail = "Add the date it was last done.";
            int text = R.color.muted;
            int fill = R.color.bg;
            if (last >= 0) {
                long due = Progress.dueDay(last, months);
                boolean overdue = due < today;
                boolean soon = !overdue && due - today <= 30;
                state = overdue ? "Overdue" : soon ? "Due soon" : "Up to date";
                text = overdue ? R.color.danger : soon ? R.color.warn : R.color.ok;
                fill = overdue ? R.color.danger_bg : soon ? R.color.warn_bg : R.color.ok_bg;
                detail = "Last done " + date(last) + "\nNext by " + date(due);
            }
            TextView pill = ui.pill(state, text, fill);
            pill.setContentDescription(check.label + ": " + state);
            item.addView(pill, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            item.addView(ui.text(detail, 15, R.color.muted, false), ui.spaced(8));
            android.widget.Button mark = ui.secondary("Set date done", v -> pickDate(check));
            mark.setContentDescription("Set date done: " + check.label);
            item.addView(mark, ui.spaced(10));
            android.widget.Button gap = ui.secondary("Every " + months + " months", v -> pickGap(check));
            gap.setContentDescription("Change gap: " + check.label);
            item.addView(gap, ui.spaced(8));
        }
    }

    private void pickDate(Progress.Check check) {
        long last = Checkups.last(this, check);
        java.time.LocalDate shown = last < 0 ? java.time.LocalDate.now() : java.time.LocalDate.ofEpochDay(last);
        DatePickerDialog picker = new DatePickerDialog(this, (view, year, month, day) -> {
            Checkups.setLast(this, check, java.time.LocalDate.of(year, month + 1, day).toEpochDay());
            showCheckups();
        }, shown.getYear(), shown.getMonthValue() - 1, shown.getDayOfMonth());
        picker.getDatePicker().setMaxDate(System.currentTimeMillis());
        picker.show();
    }

    private void pickGap(Progress.Check check) {
        int[] months = {3, 6, 12, 24};
        String[] labels = new String[months.length];
        for (int i = 0; i < months.length; i++) labels[i] = "Every " + months[i] + " months";
        new AlertDialog.Builder(this)
                .setTitle(check.label)
                .setItems(labels, (d, which) -> {
                    Checkups.setMonths(this, check, months[which]);
                    showCheckups();
                })
                .show();
    }

    private static String date(long epochDay) {
        return java.time.LocalDate.ofEpochDay(epochDay)
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()));
    }

    // ---------- Google Drive ----------

    private static final int PICK_FOLDER = 7;
    private static final int PICK_FAMILY = 8;

    private void pickFamilySheet() {
        Identity.getAuthorizationClient(this).authorize(GoogleAuth.pickFamilySheet(pendingFamilyId))
                .addOnSuccessListener(this, result -> {
                    if (!result.hasResolution()) { familyPicked(result); return; }
                    try {
                        startIntentSenderForResult(result.getPendingIntent().getIntentSender(),
                                PICK_FAMILY, null, 0, 0, 0);
                    } catch (IntentSender.SendIntentException e) { message("Google sign-in could not be opened."); }
                }).addOnFailureListener(this, e -> signInFailed(e));
    }

    private void familyPicked(AuthorizationResult result) {
        Bundle extra = result.getTokenResponseParams();
        String picked = extra == null ? null : extra.getString("picked_file_ids");
        String token = result.getAccessToken();
        if (picked == null || picked.isEmpty() || token == null) { message("No sheet was chosen."); return; }
        String id = picked.split(",")[0];
        String expected = pendingFamilyId;
        String suggestedName = pendingFamilyName;
        pendingFamilyId = null;
        pendingFamilyName = null;
        if (expected != null && !expected.equals(id)) { message("Please select the shared sheet from the link."); return; }
        String[] email = new String[1];
        inBackground(() -> {
            DriveSheets sheets = new DriveSheets(Drive.transport, token);
            if (!"application/vnd.google-apps.spreadsheet".equals(sheets.details(id).optString("mimeType")))
                return "Choose a Google Sheet.";
            JSONObject tabs = sheets.read(id);
            if (tabs.getJSONArray("Readings").length() == 0) return "This is not a Daily Care sheet.";
            email[0] = sheets.email();
            return email[0].isEmpty() ? "Could not identify the Google account." : null;
        }, problem -> {
            if (problem != null) { message(problem); return; }
            if (suggestedName != null) {
                try {
                    new FamilyMembers(this).save(id, email[0], suggestedName);
                    JSONObject member = new JSONObject().put("id", id).put("email", email[0]).put("name", suggestedName);
                    loadFamily(member, 0);
                } catch (JSONException e) { toast("Could not save the family member."); }
                return;
            }
            EditText name = new EditText(this);
            name.setSingleLine(true);
            name.setHint("Family member's name");
            new AlertDialog.Builder(this).setTitle("Name this family member").setView(name)
                    .setNegativeButton("Cancel", null).setPositiveButton("Add", (d, w) -> {
                        String n = name.getText().toString().trim();
                        if (n.isEmpty() || n.length() > 60) { toast("Enter a name up to 60 characters."); return; }
                        try { new FamilyMembers(this).save(id, email[0], n); showFamily(); }
                        catch (JSONException e) { toast("Could not save the family member."); }
                    }).show();
        });
    }

    private void showDrive() {
        start("Google Drive", null);
        SharedPreferences p = Drive.config(this);
        LinearLayout status = card();
        if (!Drive.enabled(this)) {
            banner(status, "Keep a copy of your health records in a Google Sheet, in a Drive folder you "
                    + "choose. The app can use only that sheet and what you pick, not the rest of your Drive.",
                    R.color.blue, R.color.blue_bg);
            status.addView(ui.primary("Connect Google account", v -> pickFolder()), ui.spaced(14));
            return;
        }
        status.addView(ui.text("Connected", 19, R.color.text, true));
        status.addView(ui.text(p.getString("account", "") + "\nFolder: " + p.getString("folderName", ""),
                15, R.color.muted, false), ui.spaced(4));
        long saved = p.getLong("saved", 0);
        status.addView(ui.text(saved == 0 ? "Not saved yet." : "Last saved " + stamp(saved),
                15, R.color.muted, false), ui.spaced(4));
        if (Drive.pending(this)) {
            status.addView(ui.text("Some changes are waiting to be saved.", 15, R.color.warn, false),
                    ui.spaced(4));
        }
        String problem = p.getString("error", null);
        if (problem != null) banner(status, problem, R.color.danger, R.color.danger_bg);
        status.addView(ui.primary("Save now", v -> saveToDrive(false)), ui.spaced(14));
        status.addView(ui.secondary("Share live family link", v -> shareLiveLink()), ui.spaced(8));
        status.addView(ui.secondary("Restore from Drive", v -> confirm(
                "Replace the records on this phone with those in the sheet?", this::restoreFromDrive)),
                ui.spaced(8));
        status.addView(ui.secondary("Replace the sheet with this phone's records", v -> confirm(
                "Overwrite the records in the sheet?", () -> saveToDrive(true))), ui.spaced(8));
        status.addView(ui.secondary("Change account or folder", v -> pickFolder()), ui.spaced(8));
        status.addView(ui.danger("Disconnect", v -> {
            Drive.disconnect(this);
            showDrive();
        }), ui.spaced(8));
    }

    private void shareLiveLink() {
        if (!Drive.enabled(this)) {
            new AlertDialog.Builder(this).setTitle("Connect Google Drive first")
                    .setMessage("A live link needs the Google Sheet created by Drive sync.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Google Drive", (d, w) -> showDrive()).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Share live Google Sheet?")
                .setMessage("The link opens your entire Daily Care data sheet, including tablet names, "
                        + "readings and any stress notes. The sheet updates when your phone syncs. "
                        + "Viewers need access in Google Drive. You can manage access in the sheet.")
                .setNegativeButton("Cancel", null).setPositiveButton("Continue", (d, w) -> {
                    String[] link = new String[1];
                    inBackground(() -> {
                        String problem = Drive.save(this, false);
                        if (problem != null) return problem;
                        String id = Drive.config(this).getString("file", null);
                        if (id == null) return "The data sheet could not be found.";
                        link[0] = new Uri.Builder().scheme("https").authority("docs.google.com")
                                .appendPath("spreadsheets").appendPath("d").appendPath(id)
                                .appendPath("edit").build().toString();
                        return null;
                    }, problem -> {
                        if (problem != null) { message(problem); return; }
                        String url = link[0];
                        new AlertDialog.Builder(this).setTitle("Live sheet ready")
                                .setMessage("If your viewer does not already have access, open the sheet "
                                        + "and use Google's Share option to give them viewer access.")
                                .setNegativeButton("Open sheet", (a, b) -> {
                                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                                    catch (ActivityNotFoundException e) { toast("No app can open the sheet."); }
                                })
                                  .setPositiveButton("Share link", (a, b) -> sendFamilyLink(url)).show();
                    });
                }).show();
    }

    private void sendFamilyLink(String sheetUrl) {
        List<String> parts = Uri.parse(sheetUrl).getPathSegments();
        if (parts.size() < 3) { toast("Could not create the family link."); return; }
        String id = parts.get(2);
        SharedPreferences prefs = getSharedPreferences("family_sender", MODE_PRIVATE);
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Your name");
        name.setText(prefs.getString("sender_name", ""));
        new AlertDialog.Builder(this).setTitle("Name shown to your family")
                .setView(name).setNegativeButton("Cancel", null).setPositiveButton("Share", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty() || n.length() > 60) { toast("Enter a name up to 60 characters."); return; }
                    prefs.edit().putString("sender_name", n).apply();
                    String join = new Uri.Builder().scheme("dailycare").authority("family")
                            .appendQueryParameter("sheet", id).appendQueryParameter("name", n).build().toString();
                    String text = n + " shared Daily Care progress with you.\n"
                            + "Add in Daily Care: " + join + "\nView in browser: " + sheetUrl;
                    Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, text);
                    startActivity(Intent.createChooser(send, "Share with family member"));
                }).show();
    }

    private void pickFolder() {
        Identity.getAuthorizationClient(this).authorize(GoogleAuth.pickFolder())
                .addOnSuccessListener(this, result -> {
                    if (!result.hasResolution()) {
                        folderPicked(result);
                        return;
                    }
                    try {
                        startIntentSenderForResult(result.getPendingIntent().getIntentSender(),
                                PICK_FOLDER, null, 0, 0, 0);
                    } catch (IntentSender.SendIntentException e) {
                        message("Google sign-in could not be opened.");
                    }
                })
                .addOnFailureListener(this, e -> signInFailed(e));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (data == null) return;
        if (requestCode == PICK_FAMILY) {
            try { familyPicked(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data)); }
            catch (ApiException e) { signInFailed(e); }
            return;
        }
        if (requestCode != PICK_FOLDER) return;
        try {
            folderPicked(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data));
        } catch (ApiException e) {
            signInFailed(e);
        }
    }

    private void signInFailed(Exception e) {
        // Code 10 means Google does not recognise this app's package name and signing key.
        boolean unregistered = e instanceof ApiException && ((ApiException) e).getStatusCode() == 10;
        message(unregistered
                ? "This copy of the app is not registered with Google. Check the package name and SHA-1 "
                        + "in your Google Cloud project."
                : "Google sign-in did not finish." + (e.getMessage() == null ? "" : " " + e.getMessage()));
    }

    private void folderPicked(AuthorizationResult result) {
        Bundle extra = result.getTokenResponseParams();
        String picked = extra == null ? null : extra.getString("picked_file_ids");
        String token = result.getAccessToken();
        if (picked == null || picked.isEmpty() || token == null) {
            message("No folder was chosen.");
            return;
        }
        String folderId = picked.split(",")[0];
        inBackground(() -> {
            DriveSheets drive = new DriveSheets(Drive.transport, token);
            JSONObject folder = drive.details(folderId);
            if (!DriveSheets.FOLDER_TYPE.equals(folder.optString("mimeType"))) {
                return "Please choose a folder, not a file.";
            }
            Drive.choose(this, folderId, folder.optString("name"), drive.email());
            return null;
        }, problem -> {
            if (problem != null) message(problem);
            else checkDrive();
        });
    }

    private interface DriveTask {
        String run() throws IOException, JSONException;
    }

    /** Runs a network task off the main thread, then hands its result back. */
    private void inBackground(DriveTask task, java.util.function.Consumer<String> then) {
        toast("Contacting Google Drive...");
        new Thread(() -> {
            String result;
            try {
                result = task.run();
            } catch (IOException | JSONException e) {
                result = Drive.explain(e);
            } catch (RuntimeException e) {
                result = "The sheet has records the app cannot use. Nothing on the phone was changed.";
            }
            String message = result;
            runOnUiThread(() -> {
                if (!isDestroyed() && !isFinishing()) then.accept(message);
            });
        }).start();
    }

    private void checkDrive() {
        Drive.Remote[] remote = new Drive.Remote[1];
        inBackground(() -> {
            remote[0] = Drive.check(this);
            return null;
        }, problem -> {
            if (problem != null) {
                message(problem);
            } else if (remote[0].hasData && !remote[0].mine) {
                new AlertDialog.Builder(this)
                        .setTitle("The sheet already has records")
                        .setMessage("Restore them to this phone, or replace them with what is on this phone?")
                        .setPositiveButton("Restore", (d, w) -> restoreFromDrive())
                        .setNegativeButton("Replace", (d, w) -> confirm("Delete the records in the sheet "
                                + "and save this phone's records instead?", () -> connectAndSave(true)))
                        .setNeutralButton("Cancel", null)
                        .show();
            } else {
                connectAndSave(false);
            }
        });
    }

    private void connectAndSave(boolean force) {
        Drive.config(this).edit().putBoolean("enabled", true).apply();
        saveToDrive(force);
    }

    private void saveToDrive(boolean force) {
        inBackground(() -> Drive.save(this, force), problem -> {
            toast(problem == null ? "Saved to Google Drive" : problem);
            showDrive();
        });
    }

    private void restoreFromDrive() {
        inBackground(() -> {
            JSONObject tabs = Drive.load(this);
            if (tabs == null) return "There are no records in that folder.";
            Drive.restore(this, tabs);
            Drive.config(this).edit().putBoolean("enabled", true).apply();
            // Saving now marks this phone as the one that writes to the sheet.
            return Drive.save(this, true);
        }, problem -> {
            if (problem != null) message(problem);
            else toast("Records restored");
            showDrive();
        });
    }

    private void message(String text) {
        new AlertDialog.Builder(this).setMessage(text).setPositiveButton("OK", null).show();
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

    private String describe(Db.Reading r) {
        return stamp(r.ts) + "  " + summary(r);
    }

    private String summary(Db.Reading r) {
        switch (r.kind) {
            case Db.BP:
                return "BP " + r.v1 + "/" + r.v2 + (r.v3 > 0 ? ", pulse " + r.v3 : "");
            case Db.SUGAR:
                return "Sugar " + r.v1 + " (" + r.label + ")";
            case Db.EXERCISE:
                return r.label + " " + r.v1 + " min";
            default:
                return "Stress " + r.v1 + " of 5" + (r.label.isEmpty() ? "" : ": " + r.label);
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

    // ---------- Layout ----------

    /** Builds the frame: a title bar for inner screens, scrolling content and, on main screens, tabs. */
    private void start(String title, String tab) {
        handler.removeCallbacksAndMessages(null);
        activeFamily = null;
        familyRequest++;
        onHome = title == null;
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.color(R.color.bg));

        if (title != null) {
            LinearLayout bar = ui.row();
            bar.setPadding(ui.dp(8), ui.dp(8), ui.dp(16), ui.dp(4));
            ImageView back = ui.icon(R.drawable.ic_back, R.color.text);
            back.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
            back.setContentDescription("Back");
            back.setBackground(ui.touchable(ui.shape(R.color.bg, 24)));
            back.setOnClickListener(v -> showHome());
            bar.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            TextView heading = ui.text(title, 22, R.color.text, true);
            heading.setPadding(ui.dp(8), 0, 0, 0);
            bar.addView(heading);
            root.addView(bar, Ui.wide());
        }

        ScrollView scroll = new ScrollView(this);
        page = ui.column();
        page.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(24));
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        if (tab != null) {
            LinearLayout nav = ui.row();
            nav.setBackgroundColor(ui.color(R.color.surface));
            nav.setElevation(ui.dp(8));
            navItem(nav, R.drawable.ic_home, "Home", tab, v -> showHome());
            navItem(nav, R.drawable.ic_trend, "Progress", tab, v -> showTrends());
            navItem(nav, R.drawable.ic_history, "History", tab, v -> showHistory());
            navItem(nav, R.drawable.ic_tune, "Settings", tab, v -> showSettings());
            root.addView(nav, Ui.wide());
        }

        // Keep content clear of the status bar, navigation bar and keyboard.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            }
            return insets;
        });
        setContentView(root);
    }

    private void navItem(LinearLayout nav, int drawable, String label, String current, View.OnClickListener action) {
        boolean selected = label.equals(current);
        int tint = selected ? R.color.primary : R.color.muted;
        LinearLayout item = ui.column();
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(0, ui.dp(10), 0, ui.dp(8));
        item.setBackground(ui.touchable(ui.shape(R.color.surface, 0)));
        item.addView(ui.icon(drawable, tint), new LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)));
        TextView t = ui.text(label, 13, tint, selected);
        t.setGravity(Gravity.CENTER);
        item.addView(t, Ui.wide());
        item.setContentDescription(label + " tab");
        item.setSelected(selected);
        item.setOnClickListener(action);
        nav.addView(item, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    }

    private LinearLayout card() {
        LinearLayout card = ui.card();
        page.addView(card, ui.spaced(page.getChildCount() == 0 ? 0 : 12));
        return card;
    }

    private void section(String title) {
        TextView t = ui.text(title, 20, R.color.text, true);
        t.setPadding(ui.dp(4), 0, 0, 0);
        page.addView(t, ui.spaced(22));
    }

    private void banner(LinearLayout parent, String message, int textRes, int fillRes) {
        TextView t = ui.text(message, 15, textRes, false);
        t.setBackground(ui.shape(fillRes, 14));
        t.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        parent.addView(t, ui.spaced(parent.getChildCount() == 0 ? 0 : 10));
    }

    private void tile(LinearLayout row, int drawable, int tintRes, int fillRes, String label, String detail,
                      View.OnClickListener action) {
        LinearLayout tile = ui.card();
        tile.setBackground(ui.touchable(ui.shape(R.color.surface, 20)));
        tile.addView(ui.badge(drawable, tintRes, fillRes));
        tile.addView(ui.text(label, 17, R.color.text, true), ui.spaced(12));
        tile.addView(ui.text(detail, 14, R.color.muted, false), ui.spaced(2));
        tile.setOnClickListener(action);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
        if (row.getChildCount() > 0) p.leftMargin = ui.dp(12);
        row.addView(tile, p);
    }

    private View doseRow(Db.Medicine m, long day, int minute, String state) {
        LinearLayout row = ui.row();
        row.setBackground(ui.touchable(ui.shape(R.color.surface, 12)));
        row.setPadding(0, ui.dp(10), 0, ui.dp(10));
        LinearLayout about = ui.column();
        about.addView(ui.text(m.name, 17, R.color.text, true));
        about.addView(ui.text(Plan.formatTime(minute), 14, R.color.muted, false));
        row.addView(about, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        int text = state.equals("taken") ? R.color.ok : state.equals("due") ? R.color.danger
                : state.equals("skipped") ? R.color.warn : R.color.muted;
        int fill = state.equals("taken") ? R.color.ok_bg : state.equals("due") ? R.color.danger_bg
                : state.equals("skipped") ? R.color.warn_bg : R.color.bg;
        String shown = state.substring(0, 1).toUpperCase(Locale.ROOT) + state.substring(1);
        row.addView(ui.pill(shown, text, fill));
        row.setContentDescription(Plan.formatTime(minute) + " " + m.name + ", " + state);
        row.setOnClickListener(v -> markDose(m, day, minute));
        return row;
    }

    /** A grid of options where exactly one is selected. Returns a holder for the chosen index. */
    private int[] choices(LinearLayout parent, String[] labels, int columns) {
        int[] chosen = {0};
        TextView[] options = new TextView[labels.length];
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % columns == 0) {
                row = ui.row();
                parent.addView(row, ui.spaced(8));
            }
            int index = i;
            TextView option = ui.text(labels[i], 16, R.color.text, true);
            option.setGravity(Gravity.CENTER);
            option.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
            option.setMinHeight(ui.dp(52));
            option.setOnClickListener(v -> {
                chosen[0] = index;
                paint(options, index);
            });
            options[i] = option;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
            if (i % columns > 0) p.leftMargin = ui.dp(8);
            row.addView(option, p);
        }
        paint(options, 0);
        return chosen;
    }

    private void paint(TextView[] options, int selected) {
        for (int i = 0; i < options.length; i++) {
            boolean on = i == selected;
            options[i].setSelected(on);
            options[i].setTextColor(ui.color(on ? R.color.on_primary : R.color.text));
            options[i].setBackground(ui.touchable(on ? ui.shape(R.color.primary, 14)
                    : ui.outlined(R.color.surface, R.color.line, 14)));
        }
    }

    /** A boxed input with its label above. The label is also the tag, so tests can find it. */
    private EditText field(LinearLayout parent, String label, String hint, int inputType) {
        parent.addView(ui.text(label, 15, R.color.muted, true), ui.spaced(14));
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setTextSize(20);
        e.setTextColor(ui.color(R.color.text));
        e.setHintTextColor(ui.color(R.color.muted));
        e.setBackground(ui.outlined(R.color.bg, R.color.line, 14));
        e.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        e.setTag(label);
        e.setContentDescription(label);
        parent.addView(e, ui.spaced(6));
        return e;
    }

    private EditText number(LinearLayout parent, String label, String hint) {
        return field(parent, label, hint, InputType.TYPE_CLASS_NUMBER);
    }

    private EditText labelled(LinearLayout parent, String label, int value) {
        EditText e = number(parent, label, "");
        e.setText(String.valueOf(value));
        return e;
    }

    private void chart(LinearLayout parent, ChartView view) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(200));
        p.topMargin = ui.dp(12);
        parent.addView(view, p);
    }

    private ProgressBar progressBar(int value, int max, int colorRes) {
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(max);
        bar.setProgress(Math.min(value, max));
        bar.setProgressTintList(ColorStateList.valueOf(ui.color(colorRes)));
        bar.setScaleY(2.5f);
        return bar;
    }

    private void menuRow(int drawable, int tint, int fill, String label, String detail,
                         View.OnClickListener action) {
        LinearLayout row = ui.row();
        row.setBackground(ui.touchable(ui.shape(R.color.surface, 20)));
        row.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        row.addView(ui.badge(drawable, tint, fill));
        LinearLayout about = ui.column();
        about.setPadding(ui.dp(14), 0, 0, 0);
        about.addView(ui.text(label, 18, R.color.text, true));
        about.addView(ui.text(detail, 14, R.color.muted, false));
        row.addView(about);
        row.setContentDescription(label + ", " + detail);
        row.setOnClickListener(action);
        page.addView(row, ui.spaced(12));
    }

    private int weekMinutes() {
        int total = 0;
        for (Db.Reading r : Db.get(this).readings(Db.EXERCISE, weekAgo(), 500)) total += r.v1;
        return total;
    }

    private static String amount(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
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
