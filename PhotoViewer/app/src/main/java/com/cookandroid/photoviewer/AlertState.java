package com.cookandroid.photoviewer;

/** AlertService가 받은 마지막 알림을 보드 화면과 나눈다. 메인 스레드에서만 쓴다. */
final class AlertState {
    interface Listener { void onChanged(AlertItem latest); }

    /** 직전 조회에 알림이 있었는지. "없음 → 있음"이 새 알림이다. */
    static boolean hadAlert;
    static AlertItem latest;
    static Listener listener;

    static void update(AlertItem item) {
        hadAlert = item != null;
        latest = item;
        if (listener != null) {
            listener.onChanged(item);
        }
    }

    static void clear() {
        hadAlert = false;
        latest = null;
    }

    private AlertState() {}
}
