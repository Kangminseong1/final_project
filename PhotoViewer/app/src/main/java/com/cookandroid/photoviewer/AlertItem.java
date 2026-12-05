package com.cookandroid.photoviewer;

import android.graphics.Bitmap;

import org.json.JSONException;
import org.json.JSONObject;

/** A6 알림 한 건. post_id는 쓰지 않는다. notify가 참(3개 이상)일 때만 푸시 대상이다. */
final class AlertItem {
    JSONObject targets;
    int total;
    boolean notify;
    String imageUrl;
    String detectedDate;
    Bitmap image;

    static AlertItem fromJson(JSONObject json) throws JSONException {
        AlertItem item = new AlertItem();
        item.targets = json.getJSONObject("targets");
        item.total = json.getInt("total");
        item.notify = json.getBoolean("notify");
        item.imageUrl = json.getString("image");
        item.detectedDate = json.getString("detected_date");
        return item;
    }
}
