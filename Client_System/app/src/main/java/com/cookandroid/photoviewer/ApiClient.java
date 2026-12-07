package com.cookandroid.photoviewer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** 서버 요청. 모든 메서드는 동기이므로 백그라운드 스레드에서만 부른다. */
final class ApiClient {
    private final Context ctx;

    ApiClient(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    /** A1 */
    String login(String username, String password) throws IOException, JSONException {
        String form = "username=" + URLEncoder.encode(username, "UTF-8")
                + "&password=" + URLEncoder.encode(password, "UTF-8");
        HttpURLConnection conn = open(ApiConfig.LOGIN_URL, "POST", false);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream out = conn.getOutputStream()) {
            out.write(form.getBytes(StandardCharsets.UTF_8));
        }
        return new JSONObject(readBody(conn)).getString("token");
    }

    /** A3. status가 null이면 조건 없이 받는다. */
    JSONArray getPosts(String status) throws IOException, JSONException {
        String url = status == null ? ApiConfig.POST_URL : ApiConfig.POST_URL + "?status=" + status;
        return new JSONArray(get(url));
    }

    /** A4 */
    JSONObject getPost(int id) throws IOException, JSONException {
        return new JSONObject(get(ApiConfig.postUrl(id)));
    }

    /** A9 */
    JSONObject getSummary() throws IOException, JSONException {
        return new JSONObject(get(ApiConfig.SUMMARY_URL));
    }

    /** A6. 알림이 없으면 [], 있으면 1건. */
    JSONArray getAlerts() throws IOException, JSONException {
        return new JSONArray(get(ApiConfig.ALERT_URL));
    }

    /** A7. 내용 없는 POST. */
    JSONObject createMission() throws IOException, JSONException {
        return emptyPost(ApiConfig.MISSION_URL);
    }

    /** A8. multipart 필드 image 하나(photo.jpg). */
    JSONObject complete(int id, byte[] jpeg) throws IOException, JSONException {
        String boundary = "PhotoViewer" + System.currentTimeMillis();
        HttpURLConnection conn = open(ApiConfig.completeUrl(id), "POST", true);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"image\"; filename=\"photo.jpg\"\r\n"
                    + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(jpeg);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        return new JSONObject(readBody(conn));
    }

    /** A10. 내용 없는 POST. */
    JSONObject cancelMission(int id) throws IOException, JSONException {
        return emptyPost(ApiConfig.cancelUrl(id));
    }

    /** 사진. sampleSize는 inSampleSize로 쓴다. */
    Bitmap getBitmap(String url, int sampleSize) throws IOException {
        url = url.replace("127.0.0.1", "10.0.2.2").replace("localhost", "10.0.2.2");
        HttpURLConnection conn = open(url, "GET", true);
        check(conn);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize;
        try (InputStream in = conn.getInputStream()) {
            return BitmapFactory.decodeStream(in, null, opts);
        } finally {
            conn.disconnect();
        }
    }

    private String get(String url) throws IOException {
        return readBody(open(url, "GET", true));
    }

    private JSONObject emptyPost(String url) throws IOException, JSONException {
        HttpURLConnection conn = open(url, "POST", true);
        conn.setDoOutput(true);
        conn.getOutputStream().close();
        return new JSONObject(readBody(conn));
    }

    private HttpURLConnection open(String url, String method, boolean withToken) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(ApiConfig.TIMEOUT_MS);
        conn.setReadTimeout(ApiConfig.TIMEOUT_MS);
        if (withToken) {
            conn.setRequestProperty("Authorization", "Token " + Session.getToken(ctx));
        }
        return conn;
    }

    private static void check(HttpURLConnection conn) throws IOException {
        int code = conn.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_CREATED) {
            conn.disconnect();
            throw new IOException("HTTP " + code);
        }
    }

    private static String readBody(HttpURLConnection conn) throws IOException {
        check(conn);
        try (InputStream in = conn.getInputStream()) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) != -1) {
                buf.write(chunk, 0, n);
            }
            return buf.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }
}
