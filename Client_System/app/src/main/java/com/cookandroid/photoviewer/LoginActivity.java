package com.cookandroid.photoviewer;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;

import androidx.appcompat.app.AppCompatActivity;

public class LoginActivity extends AppCompatActivity {

    EditText editUsername;
    EditText editPassword;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Session.getToken(this) != null) {
            openBoard();
            return;
        }
        setContentView(R.layout.activity_login);
        editUsername = findViewById(R.id.editUsername);
        editPassword = findViewById(R.id.editPassword);
    }

    public void onClickLogin(View v) {
        String username = editUsername.getText().toString();
        String password = editPassword.getText().toString();
        ApiClient api = new ApiClient(this);
        Background.run(this, () -> api.login(username, password), token -> {
            Session.setToken(this, token);
            openBoard();
        });
    }

    private void openBoard() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
