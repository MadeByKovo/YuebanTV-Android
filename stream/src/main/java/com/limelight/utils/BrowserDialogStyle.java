package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;

/** Optional styling supplied by the embedding desktop for its browser windows. */
public interface BrowserDialogStyle {
    void styleBrowserDialog(Activity owner, AlertDialog dialog);
    static void apply(Activity owner,AlertDialog dialog){
        if(owner.getIntent().getBooleanExtra("material_stream",false) && owner.getApplication() instanceof BrowserDialogStyle){
            ((BrowserDialogStyle)owner.getApplication()).styleBrowserDialog(owner,dialog);
        }
    }
}
