package com.github.catvod.crawler;

import android.util.Log;

public class SpiderDebug {
    public static void log(String message) { Log.d("SpiderLog", message); }
    public static void log(Throwable error) { Log.d("SpiderLog", error.getMessage(), error); }
    public static String ec(int i) { return ""; }
}
