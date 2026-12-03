package com.catstorm.dndtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class DndReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Dnd.onBoot(context);
        } else if (Dnd.ACTION_BEGIN.equals(intent.getAction())) {
            Dnd.beginScheduled(context);
        } else if (Dnd.ACTION_END.equals(intent.getAction())) {
            final PendingResult pr = goAsync();   // keep the app alive while the ringer is re-checked
            Dnd.finish(context);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { pr.finish(); } }, 6000);
        } else if (Dnd.ACTION_STOP.equals(intent.getAction())) {
            final PendingResult pr = goAsync();
            Dnd.stop(context);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { pr.finish(); } }, 6000);
        }
    }
}
