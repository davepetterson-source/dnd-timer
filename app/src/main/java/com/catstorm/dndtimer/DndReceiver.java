package com.catstorm.dndtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class DndReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {   // an app update also wipes alarms and the notification
            Dnd.onBoot(context);
        } else if (Dnd.ACTION_BEGIN.equals(intent.getAction())) {
            Dnd.beginScheduled(context);
        } else if (Dnd.ACTION_END.equals(intent.getAction())) {
            Dnd.finish(context);
        } else if (Dnd.ACTION_STOP.equals(intent.getAction())) {
            Dnd.stop(context);
        }
    }
}
