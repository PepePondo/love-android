package org.love2d.android;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

/**
 * PortHub's entry point: PortHub starts this with the path of a game it prepared (a .love file or a folder with
 * main.lua, in Internal storage/PortHub/&lt;Game&gt;) as the "porthub_game_path" extra. Reading it there needs All
 * files access on Android 11+, so this asks for that once, then opens the game in LÖVE's GameActivity, which reads
 * it in place (no copy, unlike a content:// link).
 *
 * LÖVE can't start twice in one process ("Failed to initialize filesystem: already initialized"), so the game's process
 * ends with the game, and this runs in another one. A game that's still running is brought back as it is; for another
 * game, the running one is asked to quit first.
 */
public class PortHubLaunchActivity extends Activity {
    public static final String EXTRA_GAME_PATH = "porthub_game_path";
    public static final String EXTRA_RUN = "porthub_run";
    private static final String TAG = "PortHubLaunch";
    private static final long QUIT_WAIT_MS = 4000;
    private boolean askedForAccess;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) askedForAccess = savedInstanceState.getBoolean("asked", false);
        if (!askedForAccess) decide();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("asked", askedForAccess);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (askedForAccess) {
            askedForAccess = false;
            if (hasAccess(getIntent().getStringExtra(EXTRA_GAME_PATH))) openGame();
            else finish();
        }
    }

    private static boolean hasAccess(String path) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager() || new File(path).canRead();
    }

    private void decide() {
        String path = getIntent().getStringExtra(EXTRA_GAME_PATH);
        if (path == null || !new File(path).getParentFile().isDirectory()) {
            finish();
            return;
        }
        if (hasAccess(path)) {
            openGame();
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle("Allow LÖVE to open the game")
            .setMessage("PortHub copied the game to " + path.replace(Environment.getExternalStorageDirectory().getPath(), "Internal storage")
                + ". To run it from there, switch on \"All files access\" for LÖVE (PortHub) on the next screen, then come back.")
            .setCancelable(false)
            .setPositiveButton("Open settings", (d, w) -> {
                askedForAccess = true;
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
            })
            .setNegativeButton("Cancel", (d, w) -> finish())
            .show();
    }

    private void openGame() {
        final String path = getIntent().getStringExtra(EXTRA_GAME_PATH);
        final String run = runOf(path);
        final int pid = gameProcess();
        if (pid == 0) {
            start(path, run);
            return;
        }
        ActivityManager.AppTask task = gameTask();
        if (task != null && run.equals(runningGame(this, pid))) {
            task.moveToFront();
            finish();
            return;
        }
        if (task != null) task.finishAndRemoveTask();
        new Thread(() -> {
            long until = SystemClock.elapsedRealtime() + QUIT_WAIT_MS;
            while (gameProcess() == pid && SystemClock.elapsedRealtime() < until) SystemClock.sleep(50);
            if (gameProcess() == pid) {
                Log.w(TAG, "The last game didn't quit in time");
                Process.killProcess(pid);
                SystemClock.sleep(300);
            }
            runOnUiThread(() -> { if (!isFinishing()) start(path, run); });
        }, "porthub-launch").start();
    }

    /** The game and the state of its file: a game PortHub prepared again has to start again. */
    private static String runOf(String path) {
        File file = new File(path);
        return path + "|" + file.length() + "|" + file.lastModified();
    }

    /** The process games run in, or 0. */
    private int gameProcess() {
        ActivityManager manager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        java.util.List<ActivityManager.RunningAppProcessInfo> all = manager.getRunningAppProcesses();
        if (all != null) for (ActivityManager.RunningAppProcessInfo p : all) if (getPackageName().equals(p.processName)) return p.pid;
        return 0;
    }

    private ActivityManager.AppTask gameTask() {
        ActivityManager manager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        for (ActivityManager.AppTask task : manager.getAppTasks()) {
            try {
                ComponentName base = task.getTaskInfo().baseIntent.getComponent();
                if (base != null && GameActivity.class.getName().equals(base.getClassName())) return task;
            } catch (IllegalArgumentException e) {
                // The task has just gone.
            }
        }
        return null;
    }

    private static File record(Context context) {
        return new File(context.getCacheDir(), "porthub-running");
    }

    /** Called in the game's process, which writes down what it runs. */
    static void started(Context context, String run) {
        try (FileWriter out = new FileWriter(record(context))) {
            out.write(Process.myPid() + "\n" + run);
        } catch (IOException e) {
            Log.w(TAG, "Couldn't note the running game", e);
        }
    }

    private static String runningGame(Context context, int pid) {
        try (BufferedReader in = new BufferedReader(new FileReader(record(context)))) {
            return String.valueOf(pid).equals(in.readLine()) ? in.readLine() : null;
        } catch (IOException e) {
            return null;
        }
    }

    private void start(String path, String run) {
        Intent game = new Intent(Intent.ACTION_VIEW, Uri.fromFile(new File(path)), this, GameActivity.class);
        game.putExtra(EXTRA_RUN, run);
        // The game's on-screen control layout, if PortHub sent one.
        String touch = getIntent().getStringExtra("porthub_touch");
        if (touch != null) game.putExtra("porthub_touch", touch);
        game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(game);
        finish();
    }
}
