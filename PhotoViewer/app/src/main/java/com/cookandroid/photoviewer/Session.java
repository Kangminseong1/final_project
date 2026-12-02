package com.cookandroid.photoviewer;

import android.content.Context;
import android.content.SharedPreferences;

/** 토큰과 역할(role)을 기기에 저장한다. */
final class Session {
    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("session", Context.MODE_PRIVATE);
    }

    static String getToken(Context c) { return prefs(c).getString("token", null); }
    static void setToken(Context c, String token) { prefs(c).edit().putString("token", token).apply(); }

    static String getRole(Context c) { return prefs(c).getString("role", null); }
    static void setRole(Context c, String role) { prefs(c).edit().putString("role", role).apply(); }

    static boolean isEducator(Context c) { return "educator".equals(getRole(c)); }

    static void clear(Context c) { prefs(c).edit().clear().apply(); }

    private Session() {}
}
