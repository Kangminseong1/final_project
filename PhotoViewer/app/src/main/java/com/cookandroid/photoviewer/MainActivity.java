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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    TextView textView;
    EditText searchText;
    List<PostItem> allPosts = new ArrayList<>();
    ApiClient api;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        textView = findViewById(R.id.textView);
        searchText = findViewById(R.id.searchText);
        api = new ApiClient(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        onClickDownload(null);
    }

    public void onClickSearch(View v) {
        showPosts();
    }

    private void showPosts() {
        String query = searchText.getText().toString().toLowerCase();
        List<PostItem> filtered = new ArrayList<>();
        for (PostItem post : allPosts) {
            if (post.title.toLowerCase().contains(query)) {
                filtered.add(post);
            }
        }
        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        ImageAdapter adapter = new ImageAdapter(filtered, post -> {
            Intent intent = new Intent(MainActivity.this, DetailActivity.class);
            intent.putExtra("id", post.id);
            startActivity(intent);
        });
        recyclerView.setLayoutManager(new LinearLayoutManager(MainActivity.this));
        recyclerView.setAdapter(adapter);
    }

    public void onClickDownload(View v) {
        Background.run(this, this::loadPosts, posts -> {
            textView.setText(posts.isEmpty() ? "불러올 이미지가 없습니다." : "이미지 로드 성공!");
            allPosts = posts;
            showPosts();
        });
    }

    private List<PostItem> loadPosts() throws Exception {
        List<PostItem> postList = new ArrayList<>();
        JSONArray array = api.getPosts(null);
        for (int i = 0; i < array.length(); i++) {
            JSONObject json = array.getJSONObject(i);
            String imageUrl = json.getString("image");
            Bitmap bitmap = api.getBitmap(imageUrl, 1);
            String date = json.getString("published_date").substring(0, 16).replace("T", " ");
            postList.add(new PostItem(json.getInt("id"), json.getString("title"), date, imageUrl, bitmap));
        }
        return postList;
    }
}
