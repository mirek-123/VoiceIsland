package com.mirecek.siriisland;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Invisible entry for voiceisland://preset/&lt;code&gt; links (a scanned QR code, a tapped link): hands
 * the link to {@link MainActivity} and closes. It exists so MainActivity can keep the default launch
 * mode; the links reuse the open settings screen without touching its back stack otherwise.
 */
public final class PresetLinkActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent link = getIntent();
        if (link != null && link.getData() != null) {
            startActivity(new Intent(Intent.ACTION_VIEW, link.getData())
                    .setClass(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
