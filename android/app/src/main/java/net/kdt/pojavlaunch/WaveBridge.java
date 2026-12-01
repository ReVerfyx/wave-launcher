package net.kdt.pojavlaunch;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

public final class WaveBridge {
    public static Context context;

    private WaveBridge() {}

    public static void openLink(String url) {
        if (context == null || url == null || url.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable ignored) {
        }
    }
}
