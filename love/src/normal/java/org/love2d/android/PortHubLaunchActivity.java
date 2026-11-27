package org.love2d.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;

import java.io.File;

/**
 * PortHub's entry point: PortHub starts this with the path of a game it prepared (a .love file or a folder with
 * main.lua, in Internal storage/PortHub/&lt;Game&gt;) as the "porthub_game_path" extra. Reading it there needs All
 * files access on Android 11+, so this asks for that once, then opens the game in LÖVE's GameActivity, which reads
 * it in place (no copy, unlike a content:// link).
 */
public class PortHubLaunchActivity extends Activity {
    public static final String EXTRA_GAME_PATH = "porthub_game_path";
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
            if (hasAccess()) openGame();
            else finish();
        }
    }

    private boolean hasAccess() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager();
    }

    private void decide() {
        String path = getIntent().getStringExtra(EXTRA_GAME_PATH);
        if (path == null || !new File(path).getParentFile().isDirectory()) {
            finish();
            return;
        }
        if (hasAccess()) {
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
        String path = getIntent().getStringExtra(EXTRA_GAME_PATH);
        Intent game = new Intent(Intent.ACTION_VIEW, Uri.fromFile(new File(path)), this, GameActivity.class);
        // The game's on-screen control layout, if PortHub sent one.
        String touch = getIntent().getStringExtra("porthub_touch");
        if (touch != null) game.putExtra("porthub_touch", touch);
        game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(game);
        finish();
    }
}
