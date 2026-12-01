package com.cookandroid.photoviewer;

import android.Manifest;
import android.graphics.Bitmap;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class CameraActivity extends AppCompatActivity {

    static final int INTERVAL_MS = 3000;
    static final int FRAME_WIDTH = 480;

    PreviewView previewView;
    TextView statusText;
    Handler handler = new Handler(Looper.getMainLooper());
    int sentCount = 0;
    int postId;

    ActivityResultLauncher<String> requestCamera =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                }
            });

    Runnable sendFrame = new Runnable() {
        @Override
        public void run() {
            Bitmap bitmap = previewView.getBitmap();
            if (bitmap != null) {
                new SendFrame().execute(bitmap);
            }
            handler.postDelayed(this, INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_camera);
        previewView = findViewById(R.id.previewView);
        statusText = findViewById(R.id.statusText);
        postId = getIntent().getIntExtra("id", -1);
        requestCamera.launch(Manifest.permission.CAMERA);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.postDelayed(sendFrame, INTERVAL_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(sendFrame);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                future.get().bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private class SendFrame extends AsyncTask<Bitmap, Void, Boolean> {
        @Override
        protected Boolean doInBackground(Bitmap... bitmaps) {
            String boundary = "----PhotoViewerBoundary" + System.currentTimeMillis();
            String lineEnd = "\r\n";
            try {
                Bitmap frame = Bitmap.createScaledBitmap(bitmaps[0], FRAME_WIDTH,
                        bitmaps[0].getHeight() * FRAME_WIDTH / bitmaps[0].getWidth(), true);
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                frame.compress(Bitmap.CompressFormat.JPEG, 80, buffer);

                URL urlAPI = new URL(ApiConfig.FRAME_URL);
                HttpURLConnection conn = (HttpURLConnection) urlAPI.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

                DataOutputStream out = new DataOutputStream(conn.getOutputStream());
                out.writeBytes("--" + boundary + lineEnd);
                out.writeBytes("Content-Disposition: form-data; name=\"post_id\"" + lineEnd + lineEnd);
                out.writeBytes(postId + lineEnd);
                out.writeBytes("--" + boundary + lineEnd);
                out.writeBytes("Content-Disposition: form-data; name=\"image\"; filename=\"frame.jpg\"" + lineEnd);
                out.writeBytes("Content-Type: image/jpeg" + lineEnd + lineEnd);
                out.write(buffer.toByteArray());
                out.writeBytes(lineEnd);
                out.writeBytes("--" + boundary + "--" + lineEnd);
                out.flush();
                out.close();

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                String body = reader.readLine();
                reader.close();
                conn.disconnect();
                return new JSONObject(body).optBoolean("matched");
            } catch (IOException | JSONException e) {
                e.printStackTrace();
                return false;
            }
        }

        @Override
        protected void onPostExecute(Boolean matched) {
            sentCount++;
            if (matched) {
                setResult(RESULT_OK);
                finish();
                return;
            }
            statusText.setText("전송 " + sentCount + "회 (일치하는 객체 없음)");
        }
    }
}
