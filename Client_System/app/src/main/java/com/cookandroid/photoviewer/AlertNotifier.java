package com.cookandroid.photoviewer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** 알림 채널 두 개와 푸시 알림·상시 알림. */
final class AlertNotifier {
    static final String CHANNEL_ALERT = "clutter_alert";
    static final String CHANNEL_SERVICE = "alert_service";
    static final int ALERT_NOTIFICATION_ID = 1;
    static final int SERVICE_NOTIFICATION_ID = 2;

    static void createChannels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL_ALERT, "정리 알림", NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL_SERVICE, "알림 확인 중", NotificationManager.IMPORTANCE_LOW));
    }

    /** 누르면 미션 보드를 연다. 닫혀 있으면 새로 열고, 떠 있으면 앞으로 가져온다. */
    private static PendingIntent openBoard(Context c) {
        Intent intent = new Intent(c, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    static Notification serviceNotification(Context c) {
        return new Notification.Builder(c, CHANNEL_SERVICE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("정리 알림을 받는 중이에요")
                .setContentText("물건이 3개 이상 쌓이면 알려 드려요")
                .setContentIntent(openBoard(c))
                .build();
    }

    static void showAlert(Context c, AlertItem alert) {
        Notification n = new Notification.Builder(c, CHANNEL_ALERT)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("물건 " + alert.total + "개가 쌓였어요")
                .setContentText(Labels.targets(alert.targets) + " · 눌러서 미션을 만들어 보세요")
                .setContentIntent(openBoard(c))
                .setAutoCancel(true)
                .build();
        c.getSystemService(NotificationManager.class).notify(ALERT_NOTIFICATION_ID, n);
    }

    static void cancelAlert(Context c) {
        c.getSystemService(NotificationManager.class).cancel(ALERT_NOTIFICATION_ID);
    }

    static void cancelAll(Context c) {
        c.getSystemService(NotificationManager.class).cancelAll();
    }

    private AlertNotifier() {}
}
