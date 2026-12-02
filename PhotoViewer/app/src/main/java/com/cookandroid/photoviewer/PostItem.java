package com.cookandroid.photoviewer;

import android.graphics.Bitmap;

import org.json.JSONException;
import org.json.JSONObject;

/** 미션 보드의 카드 한 장. */
public class PostItem {
    int id;
    String title;
    String publishedDate;
    String imageUrl;
    String status;
    Bitmap image;

    static PostItem fromJson(JSONObject json) throws JSONException {
        PostItem item = new PostItem();
        item.id = json.getInt("id");
        item.title = json.getString("title");
        item.publishedDate = json.getString("published_date");
        item.imageUrl = json.getString("image");
        item.status = json.getString("status");
        return item;
    }
}
