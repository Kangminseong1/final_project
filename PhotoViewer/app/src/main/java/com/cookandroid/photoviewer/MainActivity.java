package com.cookandroid.photoviewer;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.tabs.TabLayout;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 미션 보드: 요약 배너, 알림 카드(교육자), 할 일/완료 탭, 검색, 미션 카드 목록. */
public class MainActivity extends AppCompatActivity {

    TextView textSummary;
    MaterialCardView alertCard;
    ImageView alertImage;
    TextView alertTitle;
    TextView alertTargets;
    TextView alertTime;
    TabLayout tabStatus;
    EditText searchText;
    ImageAdapter adapter;
    ApiClient api;
    List<PostItem> allPosts = new ArrayList<>();
    /** 썸네일 캐시(키는 사진 URL). todo·done 미션의 사진은 바뀌지 않는다. */
    final Map<String, Bitmap> thumbs = new ConcurrentHashMap<>();
    boolean askedNotification;

    /** 알림 표시 권한은 처음 교육자로 확인될 때 한 번 묻고, 결과와 상관없이 서비스를 시작한다. */
    final ActivityResultLauncher<String> requestNotification =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> startAlertService());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        textSummary = findViewById(R.id.textSummary);
        alertCard = findViewById(R.id.alertCard);
        alertImage = findViewById(R.id.alertImage);
        alertTitle = findViewById(R.id.alertTitle);
        alertTargets = findViewById(R.id.alertTargets);
        alertTime = findViewById(R.id.alertTime);
        tabStatus = findViewById(R.id.tabStatus);
        searchText = findViewById(R.id.searchText);
        api = new ApiClient(this);
        AlertNotifier.createChannels(this);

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
        AlertState.listener = this::drawAlert;
        drawAlert(AlertState.latest);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        AlertState.listener = null;
    }

    public void onClickRefresh(View v) {
        refresh();
    }

    public void onClickSearch(View v) {
        showPosts();
    }

    public void onClickLogout(View v) {
        stopService(new Intent(this, AlertService.class));
        AlertNotifier.cancelAll(this);
        AlertState.clear();
        Session.clear(this);
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
    }

    /** A7 → 카드와 푸시 알림을 지우고 할 일 탭을 다시 불러온다. */
    public void onClickCreateMission(View v) {
        Background.run(this, api::createMission, mission -> {
            alertCard.setVisibility(View.GONE);
            AlertNotifier.cancelAlert(this);
            AlertState.clear();
            Toast.makeText(this, R.string.alert_created, Toast.LENGTH_SHORT).show();
            if (tabStatus.getSelectedTabPosition() == 0) {
                refresh();
            } else {
                tabStatus.selectTab(tabStatus.getTabAt(0));
            }
        });
    }

    /** A9 → 요약 배너와 역할 분기, A3(현재 탭) → 목록. */
    private void refresh() {
        Background.run(this, api::getSummary, summary -> {
            textSummary.setText(getString(R.string.board_summary,
                    summary.getInt("todo_count"), summary.getInt("today_stamps"), summary.getInt("total_stamps")));
            Session.setRole(this, summary.getString("role"));
            applyRole();
        });
        String status = currentStatus();
        Background.run(this, () -> loadPosts(status), posts -> {
            if (status.equals(currentStatus())) {
                allPosts = posts;
                showPosts();
            }
        });
    }

    /** 교육자면 알림 서비스를 시작(이미 돌면 지금 조회만)하고, 아니면 멈춘다. */
    private void applyRole() {
        if (!Session.isEducator(this)) {
            stopService(new Intent(this, AlertService.class));
            drawAlert(null);
            return;
        }
        if (!askedNotification && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            askedNotification = true;
            requestNotification.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            startAlertService();
        }
    }

    private void startAlertService() {
        startForegroundService(new Intent(this, AlertService.class).setAction(AlertService.ACTION_POLL_NOW));
    }

    /** 서비스가 받은 마지막 알림으로 카드를 그린다. 없으면 숨긴다. */
    private void drawAlert(AlertItem alert) {
        if (alert == null || !Session.isEducator(this)) {
            alertCard.setVisibility(View.GONE);
            return;
        }
        alertImage.setImageBitmap(alert.image);
        alertTitle.setText(getString(alert.notify ? R.string.alert_title : R.string.alert_title_below,
                alert.total));
        alertTargets.setText(Labels.targets(alert.targets));
        alertTime.setText(getString(R.string.alert_time, Labels.time(alert.detectedDate)));
        alertCard.setVisibility(View.VISIBLE);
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
