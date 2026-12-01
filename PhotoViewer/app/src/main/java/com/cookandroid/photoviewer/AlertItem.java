package com.cookandroid.photoviewer;

import android.graphics.Bitmap;

import org.json.JSONException;
import org.json.JSONObject;

/** A6 알림 한 건. post_id는 쓰지 않는다. */
final class AlertItem {
    JSONObject targets;
    int total;
    String imageUrl;
    String detectedDate;
    Bitmap image;

    static AlertItem fromJson(JSONObject json) throws JSONException {
        AlertItem item = new AlertItem();
        item.targets = json.getJSONObject("targets");
        item.total = json.getInt("total");
        item.imageUrl = json.getString("image");
        item.detectedDate = json.getString("detected_date");
        return item;
    }
}
