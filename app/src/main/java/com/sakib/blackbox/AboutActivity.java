package com.sakib.blackbox;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public class AboutActivity extends Activity {
    private static final String EMAIL = "sakibprodhan2003@gmail.com";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.setup(this, true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(U.BG);
        root.setFitsSystemWindows(true);
        root.setPadding(U.dp(this, 24), U.dp(this, 56), U.dp(this, 24), U.dp(this, 24));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher_fg);
        root.addView(logo, new LinearLayout.LayoutParams(U.dp(this, 150), U.dp(this, 150)));

        TextView app = U.tv(this, "BlackBox", 28, U.FG);
        app.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(app);
        TextView ver = U.tv(this, "Version 1.0", 13, U.DIM);
        ver.setPadding(0, U.dp(this, 2), 0, U.dp(this, 6));
        root.addView(ver);
        TextView tag = U.tv(this, "Fast, minimal and private.\nHide photos, videos and files straight from the share menu.", 14, U.DIM);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(0, 0, 0, U.dp(this, 32));
        root.addView(tag);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(U.round(this, U.CARD, 22));
        card.setPadding(U.dp(this, 20), U.dp(this, 22), U.dp(this, 20), U.dp(this, 18));
        TextView by = U.tv(this, "ENGINEERED BY", 11, U.DIM);
        by.setLetterSpacing(0.15f);
        card.addView(by);
        TextView name = U.tv(this, "Sakib Prodhan", 24, U.FG);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(0, U.dp(this, 6), 0, U.dp(this, 16));
        card.addView(name);

        LinearLayout mail = new LinearLayout(this);
        mail.setGravity(Gravity.CENTER_VERTICAL);
        mail.setBackground(U.ripple(this, 0xFF1F1F22, 16));
        mail.setPadding(U.dp(this, 16), U.dp(this, 12), U.dp(this, 16), U.dp(this, 12));
        mail.addView(U.ic(this, R.drawable.ic_mail, U.ACC), new LinearLayout.LayoutParams(U.dp(this, 22), U.dp(this, 22)));
        TextView em = U.tv(this, EMAIL, 15, U.FG);
        em.setPadding(U.dp(this, 12), 0, 0, 0);
        mail.addView(em);
        mail.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + EMAIL)));
            } catch (Exception e) {
                U.toast(this, "No email app found");
            }
        });
        card.addView(mail);
        root.addView(card, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }
}
