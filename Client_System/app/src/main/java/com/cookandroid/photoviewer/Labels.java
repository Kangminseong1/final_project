package com.cookandroid.photoviewer;

import android.widget.TextView;

import org.json.JSONObject;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** 화면 문구: 종류명 한글화, 정리 대상, 상태, 시각. */
final class Labels {
    private static final Map<String, String> KO = Map.ofEntries(
            Map.entry("backpack", "가방"), Map.entry("book", "책"), Map.entry("bottle", "병"),
            Map.entry("bowl", "그릇"), Map.entry("cell phone", "휴대폰"), Map.entry("cup", "컵"),
            Map.entry("remote", "리모컨"), Map.entry("scissors", "가위"), Map.entry("sports ball", "공"),
            Map.entry("spoon", "숟가락"), Map.entry("teddy bear", "곰 인형"), Map.entry("toothbrush", "칫솔"));

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 기본 12종은 한글, 그 밖은 영문 그대로. */
    static String name(String cls) {
        String ko = KO.get(cls);
        return ko != null ? ko : cls;
    }

    /** {"book":2,"cup":1} → "책 2개, 컵 1개" (키 알파벳순). */
    static String targets(JSONObject targets) {
        List<String> keys = sortedKeys(targets);
        if (keys.isEmpty()) {
            return "없음";
        }
        List<String> parts = new ArrayList<>();
        for (String key : keys) {
            parts.add(name(key) + " " + targets.optInt(key) + "개");
        }
        return String.join(", ", parts);
    }

    /** A8 응답 → "책 2/2, 컵 0/1" (targets 키 알파벳순, 값은 응답 그대로). */
    static String progress(JSONObject detected, JSONObject targets) {
        List<String> parts = new ArrayList<>();
        for (String key : sortedKeys(targets)) {
            parts.add(name(key) + " " + detected.optInt(key) + "/" + targets.optInt(key));
        }
        return String.join(", ", parts);
    }

    private static List<String> sortedKeys(JSONObject obj) {
        List<String> keys = new ArrayList<>();
        for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
            keys.add(it.next());
        }
        Collections.sort(keys);
        return keys;
    }

    static String status(String status) {
        switch (status) {
            case "todo": return "정리 필요";
            case "done": return "정리 완료";
            default: return "감지 기록";
        }
    }

    /** 상태 배지의 문구, 글자색, 배경을 채운다(정리 필요 주황, 정리 완료 초록, 감지 기록 회색). */
    static void bindBadge(TextView badge, String status) {
        badge.setText(status(status));
        int text;
        switch (status) {
            case "todo":
                badge.setBackgroundResource(R.drawable.bg_badge_todo);
                text = R.color.badge_todo_text;
                break;
            case "done":
                badge.setBackgroundResource(R.drawable.bg_badge_done);
                text = R.color.badge_done_text;
                break;
            default:
                badge.setBackgroundResource(R.drawable.bg_badge_detected);
                text = R.color.badge_detected_text;
                break;
        }
        badge.setTextColor(badge.getContext().getColor(text));
    }

    /** ISO 8601 → 한국 시각 "MM-dd HH:mm". */
    static String time(String iso) {
        return OffsetDateTime.parse(iso).atZoneSameInstant(SEOUL).format(TIME);
    }

    private Labels() {}
}
