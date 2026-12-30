package com.dk.moa;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 공용 백그라운드 실행기. */
public class Bg {
    public static final ExecutorService IO = Executors.newFixedThreadPool(4);
    public static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void ui(Runnable r) {
        MAIN.post(r);
    }
}
