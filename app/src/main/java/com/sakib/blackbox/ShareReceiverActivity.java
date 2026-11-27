package com.sakib.blackbox;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.util.ArrayList;

/** Invisible share target. Hides shared files straight into the vault, then closes itself. */
public class ShareReceiverActivity extends Activity {
    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        final ArrayList<Uri> uris = new ArrayList<>();
        String a = in.getAction();
        if (Intent.ACTION_SEND.equals(a)) {
            Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(a)) {
            ArrayList<Uri> l = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (l != null) uris.addAll(l);
        }
        ClipData cd = in.getClipData();
        if (uris.isEmpty() && cd != null) {
            for (int i = 0; i < cd.getItemCount(); i++) {
                Uri u = cd.getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        }
        if (uris.isEmpty()) {
            finish();
            return;
        }
        if (!Vault.hasAccess()) {
            U.toast(this, "Open BlackBox once and grant All files access");
            finish();
            return;
        }
        new Thread(() -> {
            int n = 0;
            for (Uri u : uris) if (Vault.importUri(this, u)) n++;
            final int done = n;
            runOnUiThread(() -> {
                if (Prefs.toast(this) && done > 0)
                    U.toast(this, "Hidden " + done + (done == 1 ? " file" : " files"));
                finish();
            });
        }).start();
    }
}
