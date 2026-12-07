package com.solemntreeapps.localtask.wear;

import android.app.Activity;
import android.content.*;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.core.content.ContextCompat;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Compact round-screen UI. The phone remains the credential and network boundary. */
public final class WearMainActivity extends Activity {
    private LinearLayout root;
    private TextView status;
    private String selectedId;
    private String pendingRequestId;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String payload = intent.getStringExtra(WearDataService.EXTRA_PAYLOAD);
            if (payload != null) renderResponse(payload);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff101820);
        getWindow().setNavigationBarColor(0xff101820);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(22, 24, 22, 20);
        root.setBackgroundColor(0xff101820);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        TextView title = text("LocalTask", 22, true);
        root.addView(title);
        status = text("Your phone shares saved computers automatically.\nTap sync to refresh.", 12, false);
        root.addView(status);
        addButton("Sync computers from phone", () -> send("computers", null));
        addButton("Refresh selected computer", () -> {
            if (selectedId == null) send("computers", null);
            else send("overview", selectedId);
        });
        addButton("Show processes", () -> {
            if (selectedId == null) send("computers", null);
            else send("processes", selectedId);
        });
        send("computers", null);
    }

    @Override protected void onResume() {
        super.onResume();
        ContextCompat.registerReceiver(this, receiver, new IntentFilter(WearDataService.ACTION_RESPONSE), ContextCompat.RECEIVER_NOT_EXPORTED);
    }
    @Override protected void onPause() {
        try { unregisterReceiver(receiver); } catch (Exception ignored) {}
        super.onPause();
    }

    private TextView text(String value, int size, boolean bold) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(0xfff2f5f7);
        v.setTextSize(size);
        v.setGravity(Gravity.CENTER);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setPadding(0, 10, 0, 10);
        return v;
    }
    private void addButton(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        root.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }
    private void send(String action, String computerId) {
        status.setText("Contacting phone…");
        JSONObject request = new JSONObject();
        String requestId = UUID.randomUUID().toString();
        pendingRequestId = requestId;
        try {
            request.put("requestId", requestId);
            request.put("action", action);
            if (computerId != null) request.put("computerId", computerId);
        } catch (JSONException e) {
            status.setText("Could not prepare request");
            return;
        }
        new Thread(() -> {
            try {
                java.util.List<Node> nodes = Tasks.await(
                    Wearable.getNodeClient(this).getConnectedNodes(), 8, TimeUnit.SECONDS);
                if (nodes.isEmpty()) throw new IllegalStateException("No paired LocalTask phone found");
                byte[] bytes = request.toString().getBytes(StandardCharsets.UTF_8);
                boolean sent = false;
                for (Node node : nodes) {
                    try {
                        Tasks.await(Wearable.getMessageClient(this)
                            .sendMessage(node.getId(), "/localtask/request", bytes), 8, TimeUnit.SECONDS);
                        sent = true;
                    } catch (Exception ignored) {}
                }
                if (!sent) throw new IllegalStateException("Could not reach the phone");
                runOnUiThread(() -> status.setText("Waiting for phone…"));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText(e.getMessage() == null ? "Phone unavailable" : e.getMessage()));
            }
        }).start();
    }
    private void renderResponse(String raw) {
        try {
            JSONObject response = new JSONObject(raw);
            if (!response.optString("requestId").equals(pendingRequestId)) return;
            if (!response.optBoolean("ok")) {
                status.setText(response.optString("error", "Request failed"));
                return;
            }
            String action = response.optString("action");
            if ("computers".equals(action)) {
                JSONArray computers = response.optJSONArray("computers");
                root.removeViews(5, Math.max(0, root.getChildCount() - 5));
                status.setText(computers == null || computers.length() == 0
                    ? "No saved computers on phone" : "Choose a computer");
                if (computers == null) return;
                for (int i = 0; i < computers.length(); i++) {
                    JSONObject computer = computers.getJSONObject(i);
                    String id = computer.getString("id");
                    Button b = new Button(this);
                    b.setAllCaps(false);
                    b.setText(computer.optString("name", "Computer"));
                    b.setOnClickListener(v -> {
                        selectedId = id;
                        send("overview", id);
                    });
                    root.addView(b);
                }
            } else if ("overview".equals(action)) {
                JSONObject computer = response.getJSONObject("computer");
                status.setText(computer.optString("name") + "\n" +
                    computer.optString("status") + "\nCPU " +
                    computer.optString("cpu", "—") + " · RAM " +
                    computer.optString("memory", "—"));
            } else if ("processes".equals(action)) {
                JSONArray rows = response.optJSONArray("processes");
                status.setText(rows == null ? "No process data" : rows.length() + " processes");
                if (rows != null) {
                    int start = Math.min(5, root.getChildCount());
                    root.removeViews(start, root.getChildCount() - start);
                    for (int i = 0; i < Math.min(rows.length(), 15); i++) {
                        JSONObject p = rows.getJSONObject(i);
                        root.addView(text(p.optString("name") + "\nPID " + p.optInt("pid") +
                            " · CPU " + (p.isNull("cpu") ? "—" : String.format(java.util.Locale.ROOT, "%.1f%%", p.optDouble("cpu"))) +
                            " · RAM " + String.format(java.util.Locale.ROOT, "%.0f MB", p.optDouble("memory") / 1048576d), 12, false));
                    }
                }
            }
        } catch (Exception e) {
            status.setText("Invalid response from phone");
        }
    }
}
