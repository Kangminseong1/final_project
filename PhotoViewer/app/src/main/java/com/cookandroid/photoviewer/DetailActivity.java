package com.cookandroid.photoviewer;

import android.os.Bundle;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class DetailActivity extends AppCompatActivity {

    ImageView imageDetail;
    TextView titleView;
    TextView dateView;
    ApiClient api;
    int postId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);
        imageDetail = findViewById(R.id.imageDetail);
        titleView = findViewById(R.id.textDetailTitle);
        dateView = findViewById(R.id.textDetailDate);
        api = new ApiClient(this);
        postId = getIntent().getIntExtra("id", -1);
        loadPost();
    }

    /** A4로 받아 화면 전체를 그린다. */
    private void loadPost() {
        Background.run(this, () -> api.getPost(postId), post -> {
            titleView.setText(post.getString("title"));
            dateView.setText(post.getString("published_date").substring(0, 16).replace("T", " "));
            String imageUrl = post.getString("image");
            Background.run(this, () -> api.getBitmap(imageUrl, 1), imageDetail::setImageBitmap);
        });
    }
}
