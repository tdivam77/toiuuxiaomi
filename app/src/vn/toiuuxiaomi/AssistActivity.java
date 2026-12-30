package vn.toiuuxiaomi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Target of the power button's assistant action. */
public final class AssistActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Context c = getApplicationContext();
        finish();
        new Thread(() -> {
            if (Lens.open(c)) return;
            try {
                c.startActivity(new Intent(Intent.ACTION_VOICE_COMMAND)
                        .setPackage("com.google.android.googlequicksearchbox").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) { }
        }).start();
    }
}