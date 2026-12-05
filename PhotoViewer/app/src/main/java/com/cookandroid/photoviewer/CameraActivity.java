package com.cookandroid.photoviewer;

import android.Manifest;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.common.util.concurrent.ListenableFuture;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;

/** 인증 카메라: 후면 미리보기, 셔터를 누르면 한 장을 A8로 보내고 결과를 보여준다. */
public class CameraActivity extends AppCompatActivity {

    PreviewView previewView;
    TextView statusText;
    TextView hintText;
    MaterialButton btnShutter;
    ApiClient api;
    int postId;
    int rewardPoints;

    ActivityResultLauncher<String> requestCamera =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_camera);
        previewView = findViewById(R.id.previewView);
        statusText = findViewById(R.id.statusText);
        hintText = findViewById(R.id.hintText);
        btnShutter = findViewById(R.id.btnShutter);
        api = new ApiClient(this);
        postId = getIntent().getIntExtra("id", -1);
        rewardPoints = getIntent().getIntExtra("reward_points", 1);
        try {
            JSONObject targets = new JSONObject(getIntent().getStringExtra("targets"));
            statusText.setText(getString(R.string.camera_targets, Labels.targets(targets)));
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
        hintText.setText(R.string.camera_hint_start);
        btnShutter.setOnClickListener(v -> shoot());
        requestCamera.launch(Manifest.permission.CAMERA);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                future.get().bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview);
                btnShutter.setEnabled(true);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** 미리보기 화면 한 장을 A8로 보낸다. */
    private void shoot() {
        Bitmap frame = previewView.getBitmap();
        if (frame == null) {
            return;
        }
        btnShutter.setEnabled(false);
        hintText.setText(R.string.camera_hint_sending);
        Background.run(this, () -> api.complete(postId, toJpeg(frame)), this::showResult);
    }

    private void showResult(JSONObject result) throws JSONException {
        statusText.setText(Labels.progress(result.getJSONObject("detected"), result.getJSONObject("targets")));
        if (!result.getBoolean("matched")) {
            hintText.setText(R.string.camera_hint_retry);
            btnShutter.setEnabled(true);
            return;
        }
        hintText.setText(R.string.camera_hint_matched);
        showStamp();
    }

    /** 스탬프 획득 알림(dialog_stamp.xml). 확인을 누르면 RESULT_OK로 닫는다. */
    private void showStamp() {
        View view = getLayoutInflater().inflate(R.layout.dialog_stamp, null);
        ((TextView) view.findViewById(R.id.textStamp)).setText(getString(R.string.stamp_message, rewardPoints));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(view).setCancelable(false).create();
        view.findViewById(R.id.btnStampOk).setOnClickListener(v -> {
            dialog.dismiss();
            setResult(RESULT_OK);
            finish();
        });
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.show();
    }

    /** 긴 변을 PHOTO_MAX_SIDE로 줄여 JPEG로 만든다. */
    private static byte[] toJpeg(Bitmap src) {
        float scale = (float) ApiConfig.PHOTO_MAX_SIDE / Math.max(src.getWidth(), src.getHeight());
        Bitmap small = Bitmap.createScaledBitmap(src,
                Math.round(src.getWidth() * scale), Math.round(src.getHeight() * scale), true);
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, ApiConfig.PHOTO_JPEG_QUALITY, buf);
        return buf.toByteArray();
    }
}
