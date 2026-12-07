package com.cookandroid.photoviewer;

import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONArray;

/** 교육자용 포그라운드 서비스. 30초마다 A6을 조회하고, 알림이 "없음 → 있음"이면 푸시 알림을 띄운다. */
public class AlertService extends Service {
    /** 보드가 화면에 들어올 때 보내는 "지금 조회" 요청. */
    static final String ACTION_POLL_NOW = "com.cookandroid.photoviewer.POLL_NOW";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ApiClient api;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            poll();
            handler.postDelayed(this, ApiConfig.ALERT_INTERVAL_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        AlertNotifier.createChannels(this);
        api = new ApiClient(this);
        startForeground(AlertNotifier.SERVICE_NOTIFICATION_ID, AlertNotifier.serviceNotification(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        handler.postDelayed(tick, ApiConfig.ALERT_INTERVAL_MS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_POLL_NOW.equals(intent.getAction())) {
            poll();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void poll() {
        AlertItem prev = AlertState.latest;
        Background.run(() -> fetch(prev), item -> {
            if (item != null && item.notify && !AlertState.hadAlert) {
                AlertNotifier.showAlert(this, item);
            }
            AlertState.update(item);
        }, e -> { });
    }

    /** 알림이 없으면 null. 사진은 감지 시각이 바뀌었을 때만 다시 받는다. */
    private AlertItem fetch(AlertItem prev) throws Exception {
        JSONArray alerts = api.getAlerts();
        if (alerts.length() == 0) {
            return null;
        }
        AlertItem item = AlertItem.fromJson(alerts.getJSONObject(0));
        if (prev != null && prev.detectedDate.equals(item.detectedDate)) {
            item.image = prev.image;
        } else {
            item.image = api.getBitmap(item.imageUrl, 1);
        }
        return item;
    }
}
