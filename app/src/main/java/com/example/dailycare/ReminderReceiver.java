package com.example.dailycare;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.example.dailycare.core.Plan;
import com.example.dailycare.core.Tips;

import java.time.ZoneId;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (Reminders.ACTION_TAKEN.equals(intent.getAction())) {
            long medId = intent.getLongExtra("med", -1);
            Db.get(c).recordDose(medId, intent.getLongExtra("day", 0), intent.getIntExtra("minute", 0), true);
            c.getSystemService(NotificationManager.class).cancel(intent.getIntExtra("code", 0));
            finishAfterSaving(c);
            return;
        }
        if (!Reminders.ACTION_FIRE.equals(intent.getAction())) return;

        Reminders.createChannel(c);
        String type = intent.getStringExtra("type");
        int code = intent.getIntExtra("code", 0);
        long at = intent.getLongExtra("at", System.currentTimeMillis());
        Reminders.prefs(c).edit().remove("due_" + code).apply();

        if ("daily".equals(type)) {
            Reminders.Daily d = Reminders.Daily.valueOf(intent.getStringExtra("daily"));
            if (!Reminders.enabled(c, d)) return;
            long today = Plan.epochDay(at, ZoneId.systemDefault());
            String text = d == Reminders.Daily.TIP ? Tips.forDay(today) : d.text;
            if (d == Reminders.Daily.CHECKUP) {
                text = String.join(", ", Checkups.toRemind(c, today));
            } else if (d == Reminders.Daily.WEEKLY
                    && java.time.LocalDate.ofEpochDay(today).getDayOfWeek() != java.time.DayOfWeek.SUNDAY) {
                text = "";
            }
            if (!text.isEmpty()) show(c, code, builder(c, d.title, text));
            Reminders.scheduleDaily(c, d);
        } else if ("med".equals(type)) {
            Db.Medicine m = Db.get(c).medicine(intent.getLongExtra("med", -1));
            if (m == null) return;
            int minute = intent.getIntExtra("minute", 0);
            long day = Plan.epochDay(at, ZoneId.systemDefault());
            if (Db.get(c).dose(m.id, day, minute) < 0) {
                Intent taken = new Intent(c, ReminderReceiver.class)
                        .setAction(Reminders.ACTION_TAKEN)
                        .putExtra("med", m.id)
                        .putExtra("day", day)
                        .putExtra("minute", minute)
                        .putExtra("code", code);
                PendingIntent p = PendingIntent.getBroadcast(c, code, taken,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                String text = m.name + " (" + Plan.formatTime(minute) + ")";
                if (Plan.needsRefill(m.stock, m.perDose, m.times.size())) text += ". Running low, please refill.";
                Notification.Builder b = builder(c, "Time for your tablet", text);
                b.addAction(new Notification.Action.Builder(null, "Taken", p).build());
                show(c, code, b);
            }
            Reminders.scheduleMedicine(c, m);
        } else if ("recheck".equals(type)) {
            show(c, code, builder(c, "Check your sugar again", "15 minutes have passed. It should be 70 or more."));
        }
    }

    /** Keeps the app awake for a few seconds so the change can reach Google Drive. */
    private void finishAfterSaving(Context c) {
        if (!Drive.enabled(c)) return;
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                Drive.flush(c).get(8, TimeUnit.SECONDS);
            } catch (InterruptedException | ExecutionException | TimeoutException e) {
                // The queued system job will try again.
            } finally {
                result.finish();
            }
        }).start();
    }

    private Notification.Builder builder(Context c, String title, String text) {
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, Reminders.CHANNEL)
                .setSmallIcon(R.drawable.ic_app)
                .setColor(c.getColor(R.color.primary))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true);
    }

    private void show(Context c, int code, Notification.Builder b) {
        c.getSystemService(NotificationManager.class).notify(code, b.build());
    }
}
