package com.cookandroid.photoviewer;

public final class ApiConfig {
    public static final String SITE_URL = "http://10.0.2.2:8000";
//    public static final String SITE_URL = "https://alstjde241.pythonanywhere.com";
    public static final String LOGIN_URL = SITE_URL + "/api-token-auth/";
    public static final String POST_URL = SITE_URL + "/api_root/Post/";
    public static final String SUMMARY_URL = SITE_URL + "/api_root/summary/";
    public static final int TIMEOUT_MS = 10_000;

    static String postUrl(int id) { return POST_URL + id + "/"; }

    private ApiConfig() {}
}
