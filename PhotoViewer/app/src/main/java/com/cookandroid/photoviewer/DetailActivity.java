package com.cookandroid.photoviewer;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

/** 미션 상세: 사진, 제목, 상태 배지, 날짜, 정리 대상, 완료 시각, 인증·취소 버튼. */
public class DetailActivity extends AppCompatActivity {

    ImageView imageDetail;
    TextView titleView;
    TextView badgeView;
    TextView dateView;
    TextView targetsView;
    TextView completedView;
    Button btnVerify;
    Button btnCancel;
    ApiClient api;
    int postId;
    JSONObject post;

    /** 인증 카메라가 RESULT_OK로 돌아오면 A4로 다시 그린다. */
    ActivityResultLauncher<Intent> openCamera =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    loadPost();
                }
            });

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
        btnVerify = findViewById(R.id.btnVerify);
        btnCancel = findViewById(R.id.btnCancel);
        api = new ApiClient(this);
        postId = getIntent().getIntExtra("id", -1);
        btnVerify.setOnClickListener(v -> verify());
        btnCancel.setOnClickListener(v -> confirmCancel());
        loadPost();
    }

    /** A4로 받아 화면 전체를 그린다. */
    private void loadPost() {
        Background.run(this, () -> api.getPost(postId), post -> {
            this.post = post;
            String status = post.getString("status");
            titleView.setText(post.getString("title"));
            Labels.bindBadge(badgeView, status);
            dateView.setText(Labels.time(post.getString("published_date")));
            targetsView.setText(Labels.targets(post.getJSONObject("targets")));
            if ("done".equals(status) && !post.isNull("completed_date")) {
                completedView.setText(getString(R.string.detail_completed, Labels.time(post.getString("completed_date"))));
                completedView.setVisibility(View.VISIBLE);
            } else {
                completedView.setVisibility(View.GONE);
            }
            boolean todo = "todo".equals(status);
            btnVerify.setVisibility(todo && "child".equals(Session.getRole(this)) ? View.VISIBLE : View.GONE);
            btnCancel.setVisibility(todo && Session.isEducator(this) ? View.VISIBLE : View.GONE);
            String imageUrl = post.getString("image");
            Background.run(this, () -> api.getBitmap(imageUrl, 1), imageDetail::setImageBitmap);
        });
    }

    /** "정리 완료 인증" → 인증 카메라. */
    private void verify() {
        Intent intent = new Intent(this, CameraActivity.class);
        intent.putExtra("id", postId);
        intent.putExtra("reward_points", post.optInt("reward_points", 1));
        intent.putExtra("targets", post.optJSONObject("targets").toString());
        openCamera.launch(intent);
    }

    /** "미션 취소" → 확인 창(dialog_cancel.xml) → A10 → 보드로 돌아간다. */
    private void confirmCancel() {
        View view = getLayoutInflater().inflate(R.layout.dialog_cancel, null);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(view).create();
        view.findViewById(R.id.btnDialogClose).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btnDialogCancel).setOnClickListener(v -> {
            dialog.dismiss();
            Background.run(this, () -> api.cancelMission(postId), result -> {
                Toast.makeText(this, R.string.cancel_done, Toast.LENGTH_SHORT).show();
                finish();
            });
        });
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.show();
    }
}
