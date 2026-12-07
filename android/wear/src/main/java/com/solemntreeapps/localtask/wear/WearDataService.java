package com.solemntreeapps.localtask.wear;

import android.content.Intent;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

/** Receives responses relayed from the paired LocalTask phone. */
public final class WearDataService extends WearableListenerService {
    public static final String ACTION_RESPONSE = "com.solemntreeapps.localtask.wear.RESPONSE";
    public static final String EXTRA_PAYLOAD = "payload";

    @Override public void onMessageReceived(MessageEvent event) {
        if (!event.getPath().startsWith("/localtask/response")) {
            super.onMessageReceived(event);
            return;
        }
        Intent intent = new Intent(ACTION_RESPONSE);
        intent.setPackage(getPackageName());
        intent.putExtra(EXTRA_PAYLOAD, new String(event.getData(), java.nio.charset.StandardCharsets.UTF_8));
        sendBroadcast(intent);
    }
}
