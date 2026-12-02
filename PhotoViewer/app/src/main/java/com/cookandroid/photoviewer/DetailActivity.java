package com.cookandroid.photoviewer;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/** 미션 상세: 사진, 제목, 상태 배지, 날짜, 정리 대상, 완료 시각. */
public class DetailActivity extends AppCompatActivity {

    ImageView imageDetail;
    TextView titleView;
    TextView badgeView;
    TextView dateView;
    TextView targetsView;
    TextView completedView;
    ApiClient api;
    int postId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);
        imageDetail = findViewById(R.id.imageDetail);
        titleView = findViewById(R.id.textDetailTitle);
        badgeView = findViewById(R.id.textDetailBadge);
        dateView = findViewById(R.id.textDetailDate);
        targetsView = findViewById(R.id.textTargets);
        completedView = findViewById(R.id.textCompleted);
        api = new ApiClient(this);
        postId = getIntent().getIntExtra("id", -1);
        loadPost();
    }

    /** A4로 받아 화면 전체를 그린다. */
    private void loadPost() {
        Background.run(this, () -> api.getPost(postId), post -> {
            String status = post.getString("status");
            titleView.setText(post.getString("title"));
            Labels.bindBadge(badgeView, status);
            dateView.setText(Labels.time(post.getString("published_date")));
            targetsView.setText(Labels.targets(post.getJSONObject("targets")));
            if ("done".equals(status) && !post.isNull("completed_date")) {
                completedView.setText("완료 " + Labels.time(post.getString("completed_date")));
                completedView.setVisibility(View.VISIBLE);
            } else {
                completedView.setVisibility(View.GONE);
            }
            String imageUrl = post.getString("image");
            Background.run(this, () -> api.getBitmap(imageUrl, 1), imageDetail::setImageBitmap);
        });
    }
}
