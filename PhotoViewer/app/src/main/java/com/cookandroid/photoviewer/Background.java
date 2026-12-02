package com.cookandroid.photoviewer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** 작업은 스레드 풀에서, 결과는 메인 스레드에서 받는다. */
final class Background {
    interface Work<T> { T run() throws Exception; }
    interface Callback<T> { void accept(T value) throws Exception; }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static <T> void run(Work<T> work, Callback<T> onDone, Consumer<Exception> onError) {
        POOL.execute(() -> {
            try {
                T result = work.run();
                MAIN.post(() -> {
                    try {
                        onDone.accept(result);
                    } catch (Exception e) {
                        onError.accept(e);
                    }
                });
            } catch (Exception e) {
                MAIN.post(() -> onError.accept(e));
            }
        });
    }

    /** 실패하면 토스트 한 줄로 알린다. */
    static <T> void run(Context ctx, Work<T> work, Callback<T> onDone) {
        Context app = ctx.getApplicationContext();
        run(work, onDone, e -> Toast.makeText(app, "요청 실패: " + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    private Background() {}
}
