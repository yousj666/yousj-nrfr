package cc.yousj.nrfr;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** 重启后覆写失效：开机发通知提醒一键重新应用（Shizuku 需先启动，故不自动执行）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        SharedPreferences sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
        if (!sp.getBoolean("masterOn", true)) return; // 总开关关着不提醒
        if (!sp.getBoolean("bootRemind", true)) return;
        if (!sp.getBoolean("lastApplied", false)) return;
        String region = sp.getString("lastRegion", "");
        NotificationManager nm = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(
                "reapply", "重新应用提醒", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(context, MainActivity.class)
                .putExtra("reapply", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, 7, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(context, "reapply")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Nrfr 覆写已随重启失效")
                .setContentText("上次伪装地区 " + region + "，点开一键重新应用（先启动 Shizuku）")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(1007, n);
        } catch (Throwable ignored) {
        }
    }
}
