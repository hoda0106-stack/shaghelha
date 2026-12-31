package com.shaghelha.app;

import android.app.Activity;
import android.os.Bundle;

public final class WebLaunchActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getIntent().getDataString() != null) WebLauncher.open(this, getIntent().getDataString());
        finish();
    }
}
