package com.cookandroid.photoviewer;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.tabs.TabLayout;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 미션 보드: 요약 배너, 할 일/완료 탭, 검색, 미션 카드 목록. */
public class MainActivity extends AppCompatActivity {

    TextView textSummary;
    TabLayout tabStatus;
    EditText searchText;
    ImageAdapter adapter;
    ApiClient api;
    List<PostItem> allPosts = new ArrayList<>();
    /** 썸네일 캐시(키는 사진 URL). todo·done 미션의 사진은 바뀌지 않는다. */
    final Map<String, Bitmap> thumbs = new ConcurrentHashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        textSummary = findViewById(R.id.textSummary);
        tabStatus = findViewById(R.id.tabStatus);
        searchText = findViewById(R.id.searchText);
        api = new ApiClient(this);

        adapter = new ImageAdapter(post -> {
            Intent intent = new Intent(this, DetailActivity.class);
            intent.putExtra("id", post.id);
            startActivity(intent);
        });
        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        tabStatus.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) { refresh(); }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    public void onClickRefresh(View v) {
        refresh();
    }

    public void onClickSearch(View v) {
        showPosts();
    }

    public void onClickLogout(View v) {
        Session.clear(this);
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
    }

    /** A9 → 요약 배너와 역할, A3(현재 탭) → 목록. */
    private void refresh() {
        Background.run(this, api::getSummary, summary -> {
            textSummary.setText(String.format(Locale.KOREA, "남은 미션 %d건 · 오늘 스탬프 %d개 · 누적 %d개",
                    summary.getInt("todo_count"), summary.getInt("today_stamps"), summary.getInt("total_stamps")));
            Session.setRole(this, summary.getString("role"));
        });
        String status = currentStatus();
        Background.run(this, () -> loadPosts(status), posts -> {
            if (status.equals(currentStatus())) {
                allPosts = posts;
                showPosts();
            }
        });
    }

    private String currentStatus() {
        return tabStatus.getSelectedTabPosition() == 1 ? "done" : "todo";
    }

    private List<PostItem> loadPosts(String status) throws Exception {
        List<PostItem> posts = new ArrayList<>();
        JSONArray array = api.getPosts(status);
        for (int i = 0; i < array.length(); i++) {
            PostItem post = PostItem.fromJson(array.getJSONObject(i));
            post.image = thumbs.get(post.imageUrl);
            if (post.image == null) {
                post.image = api.getBitmap(post.imageUrl, 2);
                if (post.image != null) {
                    thumbs.put(post.imageUrl, post.image);
                }
            }
            posts.add(post);
        }
        return posts;
    }

    /** 받아 둔 목록을 제목 검색어로 거른다. */
    private void showPosts() {
        String query = searchText.getText().toString().toLowerCase();
        List<PostItem> filtered = new ArrayList<>();
        for (PostItem post : allPosts) {
            if (post.title.toLowerCase().contains(query)) {
                filtered.add(post);
            }
        }
        adapter.setPosts(filtered);
    }
}
