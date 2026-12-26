package com.catstorm.dndtimer;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * All the Do Not Disturb logic. Three modes:
 *  SILENT - total silence (calls, notifications, sounds, alarms all blocked)
 *  DND    - Do Not Disturb. From a preset the app sets the rules itself: alarms always, media only with
 *           music, calls only from starred contacts when favourites is on. With no call choice (the big
 *           Start button) it uses your own "priority" settings (selected contacts, alarms...)
 * "Keep music playing" can be added to either: music/video/games are let through, nothing else
 * changes. (Silent + music = only media allowed; DND + music = your settings plus media.)
 * Whatever DND was set to before is saved at the start and put back when the timer ends.
 */
final class Dnd {

    static final int SILENT = 0;
    static final int DND = 1;

    static final String ACTION_END = "com.catstorm.dndtimer.END";      // timer ran out (alarm)
    static final String ACTION_STOP = "com.catstorm.dndtimer.STOP";    // user pressed End / Cancel
    static final String ACTION_BEGIN = "com.catstorm.dndtimer.BEGIN";

    static final String KEY_ACTIVE = "active";
    private static final String KEY_BT_WE_OFF = "btWeOff"; // we switched it off, so we switch it back on
    static final String KEY_START = "start";
    static final String KEY_END = "end";          // 0 = no automatic end
    static final String KEY_MODE = "mode";
    static final String KEY_SEL_MODE = "selMode2";
    static final String KEY_SEL_IDX = "selIdx";
    static final String KEY_SEL_IDX_V2 = "selIdx4";
    static final String KEY_SEL_MUSIC = "selMusic";
    private static final String KEY_POLICY_CHANGED = "ppc";
    private static final String KEY_MUSIC = "music";
    static final String KEY_REP_MASK = "repMask";   // days of the week, bit 0 = Monday ... bit 6 = Sunday
    static final String KEY_REP_HELD = "repHeld";   // a one-off is using the slot; the repeat comes back when it ends
    private static final String KEY_REP_IDX = "repIdx";
    private static final String KEY_REP_MODE = "repMode";
    private static final String KEY_REP_MIN = "repMin";
    private static final String KEY_REP_MUSIC = "repMusic";
    private static final String KEY_REP_CALLS = "repCalls";
    static final String KEY_SCHED_CALLS = "schedCalls";
    private static final String KEY_REP_ALARMS = "repAlarms";
    static final String KEY_SCHED_ALARMS = "schedAlarms";
    private static final String KEY_REP_LABEL = "repLabel";
    static final String KEY_SCHED_LABEL = "schedLabel";
    static final String KEY_LABEL = "runLabel";
    static final String KEY_RUN_CALLS = "runCalls";
    static final String KEY_RUN_ALARMS = "runAlarms";
    static final String KEY_HISTORY = "history";   // JSON array of the last runs, newest first
    static final String KEY_SCHED = "sched";
    static final String KEY_SCHED_START = "schedStart";
    static final String KEY_SCHED_MODE = "schedMode";
    static final String KEY_SCHED_MIN = "schedMin";
    static final String KEY_SCHED_MUSIC = "schedMusic";
    static final String KEY_SCHEDS = "schedList";      // JSON array of the repeating schedules from the page
    static final String KEY_SCHED_AUTO = "schedAuto";  // the waiting start came from that list
    private static final String KEY_SKIP = "schedSkip";
    private static final String KEY_SKIP_NAME = "schedSkipName";
    static final String KEY_SCHED_ONCE = "schedOnce";   // key of a one-off schedule waiting in the slot
    static final String KEY_DONE = "schedDone";         // one-off schedules that have run; the page switches them off   // start time the user cancelled; the list picks the next one
    private static final String CHANNEL = "kipquiet_running";
    private static final int NOTE_ID = 1;

    private static final String KEY_PREV_FILTER = "pf";
    private static final String KEY_PREV_CATS = "pc";
    private static final String KEY_PREV_CALLS = "pcs";
    private static final String KEY_PREV_MSGS = "pms";
    private static final String KEY_PREV_EFFECTS = "pe";
    private static final String KEY_PREV_CONV = "pcv";

    private Dnd() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("sleeping_timer", Context.MODE_PRIVATE);
    }

    /**
     * Starts a session now, or at startAt (a clock time in the future) if that is given.
     * minutes < 0 means "until I turn it off". False if DND access is not granted.
     */
    static boolean start(Context c, int mode, int minutes, boolean music, int calls, int alarms, String label, long startAt, int stIdx, int repMask) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.isNotificationPolicyAccessGranted()) {
            return false;
        }
        expireIfDue(c);
        boolean repeatWaiting = prefs(c).getInt(KEY_REP_MASK, 0) != 0;
        if (startAt > System.currentTimeMillis() + 1000) {
            SharedPreferences.Editor re = prefs(c).edit();
            if (repMask != 0) {
                re.putInt(KEY_REP_MASK, repMask).putInt(KEY_REP_IDX, stIdx).putInt(KEY_REP_MODE, mode)
                        .putInt(KEY_REP_MIN, minutes).putBoolean(KEY_REP_MUSIC, music).putInt(KEY_REP_CALLS, calls).putInt(KEY_REP_ALARMS, alarms).putString(KEY_REP_LABEL, label)
                        .remove(KEY_REP_HELD);
            } else if (repeatWaiting) {
                re.putBoolean(KEY_REP_HELD, true);   // a one-off pauses the repeat; it resumes afterwards
            } else {
                re.remove(KEY_REP_MASK);
            }
            re.apply();
            prefs(c).edit().putBoolean(KEY_SCHED, true).putLong(KEY_SCHED_START, startAt)
                    .putInt(KEY_SCHED_MODE, mode).putInt(KEY_SCHED_MIN, minutes)
                    .putBoolean(KEY_SCHED_MUSIC, music).putInt(KEY_SCHED_CALLS, calls).putInt(KEY_SCHED_ALARMS, alarms).putString(KEY_SCHED_LABEL, label).apply();
            schedule(c, startAt, pendingBegin(c));
            showNotification(c);
            return true;
        }
        SharedPreferences.Editor ie = prefs(c).edit();
        if (repMask != 0) {
            ie.putInt(KEY_REP_MASK, repMask).putInt(KEY_REP_IDX, stIdx).putInt(KEY_REP_MODE, mode)
                    .putInt(KEY_REP_MIN, minutes).putBoolean(KEY_REP_MUSIC, music).putInt(KEY_REP_CALLS, calls).putInt(KEY_REP_ALARMS, alarms).putString(KEY_REP_LABEL, label)
                    .remove(KEY_REP_HELD);
        } else if (repeatWaiting) {
            ie.putBoolean(KEY_REP_HELD, true);
        }
        ie.apply();
        clearScheduled(c);   // a waiting repeat must not start in the middle of this run
        return activate(c, mode, minutes, music, calls, alarms, label);
    }

    /** The scheduled start time has arrived: switch on for real. */
    static void beginScheduled(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(KEY_SCHED, false)) {
            return;
        }
        int mode = p.getInt(KEY_SCHED_MODE, DND);
        int minutes = p.getInt(KEY_SCHED_MIN, 60);
        boolean music = p.getBoolean(KEY_SCHED_MUSIC, false);
        int calls = p.getInt(KEY_SCHED_CALLS, -1);
        int alarms = p.getInt(KEY_SCHED_ALARMS, -1);
        String label = p.getString(KEY_SCHED_LABEL, "Timer");
        // finish on the scheduled clock time (start + length), not from whenever the start alarm actually fired
        long due = p.getLong(KEY_SCHED_START, 0);
        long endAt = 0;
        if (due > 0 && minutes > 0) {
            long e = (due - due % 60_000L) + minutes * 60_000L;
            if (e > System.currentTimeMillis() + 1000) {
                endAt = e;
            }
        }
        markOnceDone(c);
        clearScheduled(c);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.isNotificationPolicyAccessGranted()) {
            activate(c, mode, minutes, music, calls, alarms, label, endAt);
        } else {
            nm.cancel(NOTE_ID);
        }
    }

    private static void clearScheduled(Context c) {
        c.getSystemService(AlarmManager.class).cancel(pendingBegin(c));
        prefs(c).edit().remove(KEY_SCHED).remove(KEY_SCHED_START).remove(KEY_SCHED_MODE)
                .remove(KEY_SCHED_MIN).remove(KEY_SCHED_MUSIC).remove(KEY_SCHED_CALLS).remove(KEY_SCHED_ALARMS).remove(KEY_SCHED_LABEL).remove(KEY_SCHED_AUTO).remove(KEY_SCHED_ONCE).apply();
    }

    /** calls: -1 = use my own Android settings, 0 = block all calls, 1 = starred contacts only, 2 = anyone.
     *  alarms: 0 = alarms silenced too, 1 = alarms allowed, -1 = default (allowed in Do Not Disturb, silenced in Silent). */
    private static boolean activate(Context c, int mode, int minutes, boolean music, int calls, int alarms, String label) {
        return activate(c, mode, minutes, music, calls, alarms, label, 0);
    }

    private static boolean activate(Context c, int mode, int minutes, boolean music, int calls, int alarms, String label, long endAt) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);

        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit();
        NotificationManager.Policy pol = nm.getNotificationPolicy();
        final boolean wasActive = p.getBoolean(KEY_ACTIVE, false);

        if (!p.getBoolean(KEY_ACTIVE, false)) {
            int prev = nm.getCurrentInterruptionFilter();
            if (prev == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                prev = NotificationManager.INTERRUPTION_FILTER_ALL;
            }
            e.putInt(KEY_PREV_FILTER, prev);
            e.putInt(KEY_PREV_CATS, pol.priorityCategories);
            e.putInt(KEY_PREV_CALLS, pol.priorityCallSenders);
            e.putInt(KEY_PREV_MSGS, pol.priorityMessageSenders);
            e.putInt(KEY_PREV_EFFECTS, pol.suppressedVisualEffects);
            e.putInt(KEY_PREV_CONV, Build.VERSION.SDK_INT >= 30 ? pol.priorityConversationSenders : 0);
        }

        boolean explicit = mode == DND && calls >= 0;
        boolean silentAlarms = mode == SILENT && alarms == 1;
        boolean changePolicy = music || explicit || silentAlarms;
        if (changePolicy) {
            int cats = NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA;
            int callS = NotificationManager.Policy.PRIORITY_SENDERS_ANY;
            int msgs = NotificationManager.Policy.PRIORITY_SENDERS_ANY;
            int conv = 3; /* CONVERSATION_SENDERS_NONE */
            if (mode == SILENT) {
                cats = (music ? NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA : 0)
                        | (alarms == 1 ? NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS : 0);
            } else if (explicit) {
                cats = alarms == 0 ? 0 : NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS;
                if (music) {
                    cats |= NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA;
                }
                if (calls >= 1) {
                    cats |= NotificationManager.Policy.PRIORITY_CATEGORY_CALLS;
                }
                callS = calls == 2 ? NotificationManager.Policy.PRIORITY_SENDERS_ANY : NotificationManager.Policy.PRIORITY_SENDERS_STARRED;
                msgs = pol.priorityMessageSenders;
                conv = 3; /* CONVERSATION_SENDERS_NONE */
            } else if (mode == DND) {
                cats = pol.priorityCategories | NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA;
                callS = pol.priorityCallSenders;
                msgs = pol.priorityMessageSenders;
                conv = Build.VERSION.SDK_INT >= 30 ? pol.priorityConversationSenders : 0;
            }
            nm.setNotificationPolicy(policy(cats, callS, msgs, pol.suppressedVisualEffects, conv));
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        } else if (mode == SILENT) {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        } else {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        }
        if (!p.getBoolean(KEY_ACTIVE, false) || changePolicy) {
            e.putBoolean(KEY_POLICY_CHANGED, changePolicy || p.getBoolean(KEY_POLICY_CHANGED, false));
        }

        long now = System.currentTimeMillis();
        // seconds are ignored: a run started at 23:36:xx for 4 minutes ends at exactly 23:40:00, as the screen says
        long end = minutes < 0 ? 0 : (endAt > 0 ? endAt : (now - now % 60_000L) + minutes * 60_000L);
        e.putBoolean(KEY_ACTIVE, true).putBoolean(KEY_MUSIC, music).putLong(KEY_START, now).putLong(KEY_END, end).putInt(KEY_MODE, mode).putString(KEY_LABEL, label).putInt(KEY_RUN_CALLS, calls).putInt(KEY_RUN_ALARMS, alarms);
        e.apply();

        if (!wasActive && !music) {
            btOff(c);   // Music not allowed through = Bluetooth off too
        }

        if (end != 0) {
            schedule(c, end, pending(c));
        }
        showNotification(c);
        return true;
    }

    /** Change what is allowed through while a run is active (tap on the running screen). calls 0/1/2, alarms 0/1. */
    static boolean updateRun(Context c, int calls, int alarms, boolean music) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(KEY_ACTIVE, false)) {
            return false;
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.isNotificationPolicyAccessGranted()) {
            return false;
        }
        NotificationManager.Policy pol = nm.getNotificationPolicy();
        // nothing let through = total silence; anything allowed (calls especially) needs Do Not Disturb rules
        int mode = (calls <= 0 && alarms != 1 && !music) ? SILENT : DND;
        int cats;
        int callS = NotificationManager.Policy.PRIORITY_SENDERS_ANY;
        int msgs = pol.priorityMessageSenders;
        int conv = 3; /* CONVERSATION_SENDERS_NONE */
        if (mode == SILENT) {
            cats = (music ? NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA : 0)
                    | (alarms == 1 ? NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS : 0);
            msgs = NotificationManager.Policy.PRIORITY_SENDERS_ANY;
        } else {
            cats = alarms == 0 ? 0 : NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS;
            if (music) {
                cats |= NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA;
            }
            if (calls >= 1) {
                cats |= NotificationManager.Policy.PRIORITY_CATEGORY_CALLS;
            }
            callS = calls == 2 ? NotificationManager.Policy.PRIORITY_SENDERS_ANY : NotificationManager.Policy.PRIORITY_SENDERS_STARRED;
        }
        if (mode == SILENT && cats == 0) {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        } else {
            nm.setNotificationPolicy(policy(cats, callS, msgs, pol.suppressedVisualEffects, conv));
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        }
        p.edit().putBoolean(KEY_POLICY_CHANGED, true).putBoolean(KEY_MUSIC, music).putInt(KEY_MODE, mode)
                .putInt(KEY_RUN_CALLS, calls).putInt(KEY_RUN_ALARMS, alarms).apply();
        if (music) {
            btRestore(c);
        } else {
            btOff(c);
        }
        showNotification(c);
        return true;
    }

    /** Move the end of the running timer (Extend) without switching Do Not Disturb off and on. */
    static boolean extendTo(Context c, long end) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(KEY_ACTIVE, false) || end <= System.currentTimeMillis()) {
            return false;
        }
        p.edit().putLong(KEY_END, end).apply();
        schedule(c, end, pending(c));
        showNotification(c);
        return true;
    }

    /** Contacts flag of a schedule: false = none, true = starred, 2 = anyone. */
    static int callsOf(org.json.JSONArray fl) {
        if (fl == null) {
            return 1;
        }
        Object v = fl.opt(0);
        if (v instanceof Number) {
            int n = ((Number) v).intValue();
            return n == 2 ? 2 : (n == 0 ? 0 : 1);
        }
        if (v instanceof Boolean) {
            return ((Boolean) v) ? 1 : 0;
        }
        return 1;
    }

    /** The user ended or cancelled it: put everything back and stop any repeating too. */
    static void stop(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(KEY_ACTIVE, false) && p.getBoolean(KEY_SCHED, false) && p.getBoolean(KEY_SCHED_AUTO, false)) {
            p.edit().putLong(KEY_SKIP, p.getLong(KEY_SCHED_START, 0))
                    .putString(KEY_SKIP_NAME, p.getString(KEY_SCHED_LABEL, "")).apply();   // cancelled one night only
            markOnceDone(c);
        }
        stopInner(c);
        rearmList(c, true);
    }

    private static void stopInner(Context c) {
        SharedPreferences p = prefs(c);
        boolean held = p.getBoolean(KEY_REP_HELD, false) && p.getInt(KEY_REP_MASK, 0) != 0;
        if (held) {
            // it was only a one-off pausing a repeat: put the repeat back
            stopCore(c);
            resumeRepeat(c);
        } else {
            p.edit().remove(KEY_REP_MASK).remove(KEY_REP_HELD).apply();
            stopCore(c);
        }
    }

    /** The timer ran out by itself: put everything back, and line up the next repeat if there is one. */
    static void finish(Context c) {
        stopCore(c);
        resumeRepeat(c);
        rearmList(c, true);
    }

    /** Line up the next start of the stored repeat, if there is one. */
    private static void resumeRepeat(Context c) {
        SharedPreferences p = prefs(c);
        p.edit().remove(KEY_REP_HELD).apply();
        int mask = p.getInt(KEY_REP_MASK, 0);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (mask != 0 && nm.isNotificationPolicyAccessGranted()) {
            long at = nextStart(p.getInt(KEY_REP_IDX, 1), mask, System.currentTimeMillis());
            p.edit().putBoolean(KEY_SCHED, true).putLong(KEY_SCHED_START, at)
                    .putInt(KEY_SCHED_MODE, p.getInt(KEY_REP_MODE, DND))
                    .putInt(KEY_SCHED_MIN, p.getInt(KEY_REP_MIN, 60))
                    .putBoolean(KEY_SCHED_MUSIC, p.getBoolean(KEY_REP_MUSIC, false))
                    .putInt(KEY_SCHED_CALLS, p.getInt(KEY_REP_CALLS, -1))
                    .putInt(KEY_SCHED_ALARMS, p.getInt(KEY_REP_ALARMS, -1))
                    .putString(KEY_SCHED_LABEL, p.getString(KEY_REP_LABEL, "Timer")).apply();
            schedule(c, at, pendingBegin(c));
            showNotification(c);
        }
    }

    /** Next time the clock reads the chosen time (15-minute steps from 00:00, idx 1 = 00:00) on an allowed day. */
    static long nextStart(int stIdx, int mask, long now) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        for (int k = 0; k < 9; k++) {
            c.setTimeInMillis(now);
            c.add(java.util.Calendar.DAY_OF_YEAR, k);
            c.set(java.util.Calendar.HOUR_OF_DAY, 0);
            c.set(java.util.Calendar.MINUTE, 0);
            c.set(java.util.Calendar.SECOND, 0);
            c.set(java.util.Calendar.MILLISECOND, 0);
            c.add(java.util.Calendar.MINUTE, (stIdx - 1) * 15);
            int wd = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7; // Monday = 0
            if (c.getTimeInMillis() > now && (mask == 0 || (mask & (1 << wd)) != 0)) {
                return c.getTimeInMillis();
            }
        }
        return now + 86_400_000L;
    }

    /** Music not allowed = Bluetooth off while a run is active (stops a paired watch buzzing for blocked calls). */
    @SuppressWarnings("deprecation")
    private static void btOff(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 31
                    && c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return;
            }
            android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (ad == null) {
                return;
            }
            int st = ad.getState();
            boolean on = st == android.bluetooth.BluetoothAdapter.STATE_ON
                    || st == android.bluetooth.BluetoothAdapter.STATE_TURNING_ON;
            if (on && ad.disable()) {
                prefs(c).edit().putBoolean(KEY_BT_WE_OFF, true).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Switch Bluetooth back on, but only if this app switched it off. Retries once if the radio was still turning off. */
    @SuppressWarnings("deprecation")
    private static void btRestore(final Context c) {
        try {
            SharedPreferences p = prefs(c);
            if (!p.getBoolean(KEY_BT_WE_OFF, false)) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 31
                    && c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return;
            }
            android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (ad == null) {
                return;
            }
            int st = ad.getState();
            if (st == android.bluetooth.BluetoothAdapter.STATE_ON
                    || st == android.bluetooth.BluetoothAdapter.STATE_TURNING_ON
                    || ad.enable()) {
                p.edit().remove(KEY_BT_WE_OFF).apply();
                return;
            }
            // still switching off: try again shortly (flag stays set)
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        SharedPreferences q = prefs(c);
                        if (q.getBoolean(KEY_BT_WE_OFF, false) && !q.getBoolean(KEY_ACTIVE, false)) {
                            android.bluetooth.BluetoothAdapter a2 = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                            if (a2 != null && (a2.isEnabled() || a2.enable())) {
                                q.edit().remove(KEY_BT_WE_OFF).apply();
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, 2500);
        } catch (Throwable ignored) {
        }
    }

    private static void stopCore(Context c) {
        clearScheduled(c);
        SharedPreferences p = prefs(c);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (p.getBoolean(KEY_ACTIVE, false) && nm.isNotificationPolicyAccessGranted()) {
            if (p.getBoolean(KEY_POLICY_CHANGED, false)) {
                nm.setNotificationPolicy(policy(
                        p.getInt(KEY_PREV_CATS, 0),
                        p.getInt(KEY_PREV_CALLS, 0),
                        p.getInt(KEY_PREV_MSGS, 0),
                        p.getInt(KEY_PREV_EFFECTS, 0),
                        p.getInt(KEY_PREV_CONV, 0)));
            }
            nm.setInterruptionFilter(
                    p.getInt(KEY_PREV_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL));
        }
        if (p.getBoolean(KEY_ACTIVE, false)) {
            recordRun(p);
        }
        btRestore(c);
        c.getSystemService(AlarmManager.class).cancel(pending(c));
        nm.cancel(NOTE_ID);
        p.edit().remove(KEY_LABEL).remove(KEY_RUN_CALLS).remove(KEY_RUN_ALARMS).remove(KEY_ACTIVE).remove(KEY_START).remove(KEY_END).remove(KEY_MODE).remove(KEY_MUSIC).remove(KEY_POLICY_CHANGED).apply();
    }

    /** Remember this run (name, start, real finish) in the list of the last ten. */
    private static void recordRun(SharedPreferences p) {
        try {
            long start = p.getLong(KEY_START, 0);
            long planned = p.getLong(KEY_END, 0);
            long now = System.currentTimeMillis();
            long end = planned > 0 ? Math.min(now, planned) : now;
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("name", p.getString(KEY_LABEL, "Timer"));
            o.put("start", start);
            o.put("end", end);
            org.json.JSONArray old = new org.json.JSONArray(p.getString(KEY_HISTORY, "[]"));
            org.json.JSONArray out = new org.json.JSONArray();
            out.put(o);
            for (int i = 0; i < old.length() && out.length() < 10; i++) {
                out.put(old.get(i));
            }
            p.edit().putString(KEY_HISTORY, out.toString()).apply();
        } catch (Exception ignored) {
            // history is a nicety; never let it break stopping a timer
        }
    }

    /** If a timer ran out while nothing was listening, finish it now. */
    static void expireIfDue(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(KEY_SCHED, false) && p.getLong(KEY_SCHED_START, 0) <= System.currentTimeMillis()) {
            beginScheduled(c);
        }
        long end = p.getLong(KEY_END, 0);
        if (p.getBoolean(KEY_ACTIVE, false) && end != 0 && end <= System.currentTimeMillis()) {
            finish(c);
        }
        rearmList(c, false);
    }

    /** Opening the app: make sure a running or waiting timer still has its notification and its alarm. */
    static void refresh(Context c) {
        expireIfDue(c);
        SharedPreferences p = prefs(c);
        if (p.getBoolean(KEY_ACTIVE, false)) {
            long end = p.getLong(KEY_END, 0);
            if (end > System.currentTimeMillis()) {
                schedule(c, end, pending(c));
            }
            showNotification(c);
        } else if (p.getBoolean(KEY_SCHED, false)) {
            long st = p.getLong(KEY_SCHED_START, 0);
            if (st > System.currentTimeMillis()) {
                schedule(c, st, pendingBegin(c));
            }
            showNotification(c);
        }
    }

    /** The page hands over its list of repeating schedules; the phone then starts them by itself. */
    static void setSchedules(Context c, String json) {
        SharedPreferences p = prefs(c);
        String before = p.getString(KEY_SCHEDS, "[]");
        p.edit().putString(KEY_SCHEDS, json).apply();   // a cancelled night stays cancelled when other schedules are edited
        startIfInWindow(c, before, json);
        rearmList(c, true);
    }

    /** A schedule that was just added, edited or switched on while its time window is already under way
     *  starts now, for the time that is left (nothing else may be running). */
    private static void startIfInWindow(Context c, String before, String after) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(KEY_ACTIVE, false)) {
            return;
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.isNotificationPolicyAccessGranted()) {
            return;
        }
        try {
            java.util.HashSet<String> old = new java.util.HashSet<>();
            org.json.JSONArray oa = new org.json.JSONArray(before);
            for (int i = 0; i < oa.length(); i++) {
                old.add(oa.getJSONObject(i).toString());
            }
            org.json.JSONArray na = new org.json.JSONArray(after);
            long now = System.currentTimeMillis();
            for (int i = 0; i < na.length(); i++) {
                org.json.JSONObject o = na.getJSONObject(i);
                if (!o.optBoolean("enabled", true) || old.contains(o.toString())) {
                    continue;
                }
                long durMs = Math.max(1, o.optInt("duration", 60)) * 60_000L;
                boolean daily = "daily".equals(o.optString("repeat")) || "once".equals(o.optString("repeat"));
                org.json.JSONArray days = o.optJSONArray("days");
                for (int k = 0; k < 2; k++) {
                    java.util.Calendar cal = java.util.Calendar.getInstance();
                    cal.setTimeInMillis(now);
                    cal.add(java.util.Calendar.DAY_OF_YEAR, -k);
                    cal.set(java.util.Calendar.HOUR_OF_DAY, o.optInt("hour", 22));
                    cal.set(java.util.Calendar.MINUTE, o.optInt("minute", 0));
                    cal.set(java.util.Calendar.SECOND, 0);
                    cal.set(java.util.Calendar.MILLISECOND, 0);
                    int wd = cal.get(java.util.Calendar.DAY_OF_WEEK) - 1;
                    boolean ok = daily;
                    for (int d = 0; !ok && days != null && d < days.length(); d++) {
                        ok = days.optInt(d, -1) == wd;
                    }
                    long st = cal.getTimeInMillis();
                    if (!ok || st > now || now >= st + durMs) {
                        continue;
                    }
                    int left = (int) Math.max(1, (st + durMs - now + 59_999L) / 60_000L);
                    org.json.JSONArray fl = o.optJSONArray("flags");
                    int callsV = callsOf(fl);
                    boolean alarms = fl == null || fl.optBoolean(1, true);
                    boolean music = fl == null || fl.optBoolean(2, true);
                    if ("once".equals(o.optString("repeat"))) {
                        p.edit().putString(KEY_SCHED_ONCE, scheduleKey(o)).apply();
                        markOnceDone(c);
                    }
                    clearScheduled(c);
                    activate(c, DND, left, music, callsV, alarms ? 1 : 0, o.optString("name", "Quiet Time"));
                    return;
                }
            }
        } catch (Exception ignored) {
            // never let this break saving schedules
        }
    }

    /** Put the soonest enabled schedule in the waiting slot (only when nothing else is running or waiting). */
    static void rearmList(Context c, boolean force) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(KEY_ACTIVE, false)) {
            return;
        }
        boolean waiting = p.getBoolean(KEY_SCHED, false);
        boolean auto = p.getBoolean(KEY_SCHED_AUTO, false);
        if (waiting && (!auto || !force)) {
            return;
        }
        if (!force && !p.contains(KEY_SCHEDS)) {
            return;
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        org.json.JSONObject best = null;
        long bestAt = 0;
        try {
            org.json.JSONArray arr = new org.json.JSONArray(p.getString(KEY_SCHEDS, "[]"));
            long now = System.currentTimeMillis();
            long skip = p.getLong(KEY_SKIP, 0);
            String skipName = p.getString(KEY_SKIP_NAME, null);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                if (!o.optBoolean("enabled", true)) {
                    continue;
                }
                long at = nextOccurrence(o, now);
                // only the one start that was cancelled is passed over (all schedules, if the name is unknown)
                if (at > 0 && at == skip && (skipName == null || skipName.equals(o.optString("name", "Quiet Time")))) {
                    at = nextOccurrence(o, skip);
                }
                if (at > 0 && (best == null || at < bestAt)) {
                    best = o;
                    bestAt = at;
                }
            }
        } catch (Exception ignored) {
            best = null;
        }
        if (best == null || !nm.isNotificationPolicyAccessGranted()) {
            if (auto) {
                clearScheduled(c);
                nm.cancel(NOTE_ID);
            }
            return;
        }
        org.json.JSONArray fl = best.optJSONArray("flags");
        int callsV = callsOf(fl);
        boolean alarms = fl == null || fl.optBoolean(1, true);
        boolean music = fl == null || fl.optBoolean(2, true);
        p.edit().putBoolean(KEY_SCHED, true).putBoolean(KEY_SCHED_AUTO, true).putLong(KEY_SCHED_START, bestAt)
                .putInt(KEY_SCHED_MODE, DND).putInt(KEY_SCHED_MIN, Math.max(1, best.optInt("duration", 60)))
                .putBoolean(KEY_SCHED_MUSIC, music).putInt(KEY_SCHED_CALLS, callsV).putInt(KEY_SCHED_ALARMS, alarms ? 1 : 0)
                .putString(KEY_SCHED_LABEL, best.optString("name", "Quiet Time"))
                .putString(KEY_SCHED_ONCE, "once".equals(best.optString("repeat")) ? scheduleKey(best) : "").apply();
        schedule(c, bestAt, pendingBegin(c));
        showNotification(c);
    }

    static String scheduleKey(org.json.JSONObject o) {
        return o.optString("name") + "|" + o.optInt("hour") + "|" + o.optInt("minute") + "|" + o.optInt("duration");
    }

    /** A one-off schedule has started (or was cancelled): switch it off here and tell the page to do the same. */
    private static void markOnceDone(Context c) {
        SharedPreferences p = prefs(c);
        String key = p.getString(KEY_SCHED_ONCE, "");
        if (key.isEmpty()) {
            return;
        }
        try {
            org.json.JSONArray arr = new org.json.JSONArray(p.getString(KEY_SCHEDS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                if ("once".equals(o.optString("repeat")) && o.optBoolean("enabled", true) && key.equals(scheduleKey(o))) {
                    o.put("enabled", false);
                }
            }
            org.json.JSONArray done = new org.json.JSONArray(p.getString(KEY_DONE, "[]"));
            done.put(key);
            p.edit().putString(KEY_SCHEDS, arr.toString()).putString(KEY_DONE, done.toString()).apply();
        } catch (Exception ignored) {
            // worst case the one-off stays on; never break starting
        }
    }

    /** Next time after base that this schedule starts (page days: 0 = Sunday ... 6 = Saturday), or 0. */
    static long nextOccurrence(org.json.JSONObject o, long base) {
        boolean daily = "daily".equals(o.optString("repeat"));
        org.json.JSONArray days = o.optJSONArray("days");
        java.util.Calendar c = java.util.Calendar.getInstance();
        for (int k = 0; k < 15; k++) {
            c.setTimeInMillis(base);
            c.add(java.util.Calendar.DAY_OF_YEAR, k);
            c.set(java.util.Calendar.HOUR_OF_DAY, o.optInt("hour", 22));
            c.set(java.util.Calendar.MINUTE, o.optInt("minute", 0));
            c.set(java.util.Calendar.SECOND, 0);
            c.set(java.util.Calendar.MILLISECOND, 0);
            int wd = c.get(java.util.Calendar.DAY_OF_WEEK) - 1;
            boolean ok = daily;
            for (int i = 0; !ok && days != null && i < days.length(); i++) {
                ok = days.optInt(i, -1) == wd;
            }
            if (ok && c.getTimeInMillis() > base) {
                return c.getTimeInMillis();
            }
        }
        return 0;
    }

    /** After a reboot the alarm is gone: re-arm it, or finish the timer if it already ended. */
    static void onBoot(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(KEY_SCHED, false)) {
            long st = p.getLong(KEY_SCHED_START, 0);
            if (st <= System.currentTimeMillis()) {
                beginScheduled(c);
            } else {
                schedule(c, st, pendingBegin(c));
                showNotification(c);
            }
        }
        p = prefs(c);
        if (!p.getBoolean(KEY_ACTIVE, false)) {
            rearmList(c, true);
            return;
        }
        long end = p.getLong(KEY_END, 0);
        showNotification(c);
        if (end == 0) {
            return;
        }
        if (end <= System.currentTimeMillis()) {
            finish(c);
        } else {
            schedule(c, end, pending(c));
        }
    }

    private static NotificationManager.Policy policy(int cats, int calls, int msgs, int effects, int conv) {
        if (Build.VERSION.SDK_INT >= 30) {
            return new NotificationManager.Policy(cats, calls, msgs, effects, conv);
        }
        return new NotificationManager.Policy(cats, calls, msgs, effects);
    }

    private static void schedule(Context c, long endMillis, PendingIntent pi) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endMillis, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endMillis, pi);
        }
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, DndReceiver.class).setAction(ACTION_END);
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent pendingBegin(Context c) {
        Intent i = new Intent(c, DndReceiver.class).setAction(ACTION_BEGIN);
        return PendingIntent.getBroadcast(c, 3, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** The "KipQuiet active" entry in the pull-down bar: tap to open the app, or press End. */
    private static void showNotification(Context c) {
        SharedPreferences p = prefs(c);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "KipQuiet running",
                NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.deleteNotificationChannel("running");
        nm.createNotificationChannel(ch);

        boolean scheduled = p.getBoolean(KEY_SCHED, false);
        int mode = scheduled ? p.getInt(KEY_SCHED_MODE, DND) : p.getInt(KEY_MODE, DND);
        boolean music = scheduled ? p.getBoolean(KEY_SCHED_MUSIC, false) : p.getBoolean(KEY_MUSIC, false);
        long start;
        long end;
        if (scheduled) {
            start = p.getLong(KEY_SCHED_START, 0);
            int min = p.getInt(KEY_SCHED_MIN, 60);
            end = min < 0 ? 0 : start + min * 60_000L;
        } else {
            start = p.getLong(KEY_START, 0);
            end = p.getLong(KEY_END, 0);
        }

        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.getDefault());
        String what = p.getString(scheduled ? KEY_SCHED_LABEL : KEY_LABEL, "Timer");
        if (what == null || what.isEmpty()) {
            what = "Timer";
        }
        String title = scheduled ? "KipQuiet Scheduled" : "KipQuiet Active";
        int shownCalls = p.getInt(scheduled ? KEY_SCHED_CALLS : KEY_RUN_CALLS, -1);
        int shownAlarms = p.getInt(scheduled ? KEY_SCHED_ALARMS : KEY_RUN_ALARMS, -1);
        StringBuilder allowed = new StringBuilder();
        if (shownCalls == 2) {
            allowed.append("\uD83D\uDCDE");
        } else if (shownCalls == 1) {
            allowed.append("\uD83D\uDCDE\u2B50");
        }
        if (shownAlarms >= 1) {
            allowed.append(allowed.length() > 0 ? " " : "").append("\u23F0");
        }
        if (music) {
            allowed.append(allowed.length() > 0 ? " " : "").append("\uD83C\uDFB5");
        }
        String icons = allowed.length() > 0 ? allowed.toString() : "\uD83D\uDD07 Muted";
        // Name on the first line; times and the allowed-through icons share the second, so both show without expanding.
        // a waiting schedule says which day it will switch on (e.g. "Thu 18:45–20:30") unless that day is today
        SimpleDateFormat dayKey = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
        boolean notToday = scheduled && !dayKey.format(new Date(start)).equals(dayKey.format(new Date()));
        String day = notToday ? new SimpleDateFormat("EEE", Locale.getDefault()).format(new Date(start)) + " " : "";
        String times = end == 0
                ? day + "From " + f.format(new Date(start))
                : day + f.format(new Date(start)) + "\u2013" + f.format(new Date(end));
        String body = what + "\n" + times + "  " + icons;

        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent endNow = PendingIntent.getBroadcast(c, 1,
                new Intent(c, DndReceiver.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_moon)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, scheduled ? "Cancel" : "End", endNow).build());
        nm.notify(NOTE_ID, b.build());
    }
}
