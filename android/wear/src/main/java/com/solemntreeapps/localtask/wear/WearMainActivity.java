package com.solemntreeapps.localtask.wear;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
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
    private static final int BG = 0xff101820;
    private static final int TEXT = 0xfff2f5f7;
    private static final int BLUE = 0xff246bce;
    private static final int RED = 0xffb3261e;
    private LinearLayout root;
    private TextView status;
    private Button shutdownButton;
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
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(18));
        root.setBackgroundColor(BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);

        root.addView(text("LocalTask", 22, true));
        status = text("Your phone shares saved computers automatically.\nTap sync to refresh.", 12, false);
        root.addView(status);
        addButton("Sync computers from phone", BLUE, () -> send("computers", null));
        addButton("Refresh selected computer", BLUE, () -> {
            if (selectedId == null) send("computers", null);
            else send("overview", selectedId);
        });
        addButton("Show processes", BLUE, () -> {
            if (selectedId == null) send("computers", null);
            else send("processes", selectedId);
        });
        shutdownButton = addButton("Shut down selected computer", RED, () -> {
            if (selectedId != null) send("prepareShutdown", selectedId);
        });
        shutdownButton.setEnabled(false);
        send("computers", null);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onResume() {
        super.onResume();
        ContextCompat.registerReceiver(this, receiver,
            new IntentFilter(WearDataService.ACTION_RESPONSE), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override protected void onPause() {
        try { unregisterReceiver(receiver); } catch (Exception ignored) {}
        super.onPause();
    }

    private TextView text(String value, int size, boolean bold) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(TEXT);
        v.setTextSize(size);
        v.setGravity(Gravity.CENTER);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setPadding(0, dp(10), 0, dp(10));
        return v;
    }

    private void styleButton(Button b, int color) {
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setMinHeight(dp(48));
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setBackgroundTintList(ColorStateList.valueOf(color));
    }

    private Button addButton(String label, int color, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        styleButton(b, color);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(5);
        params.bottomMargin = dp(5);
        root.addView(b, params);
        return b;
    }

    private void send(String action, String computerId) {
        send(action, computerId, null);
    }

    private void send(String action, String computerId, String confirmation) {
        status.setText("Contacting phone…");
        JSONObject request = new JSONObject();
        String requestId = UUID.randomUUID().toString();
        pendingRequestId = requestId;
        try {
            request.put("requestId", requestId);
            request.put("action", action);
            if (computerId != null) request.put("computerId", computerId);
            if (confirmation != null) request.put("confirmation", confirmation);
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
                runOnUiThread(() -> status.setText(
                    e.getMessage() == null ? "Phone unavailable" : e.getMessage()));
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
                selectedId = null;
                shutdownButton.setEnabled(false);
                removeDynamicViews();
                status.setText(computers == null || computers.length() == 0
                    ? "No saved computers on phone" : "Choose a computer");
                if (computers == null) return;
                for (int i = 0; i < computers.length(); i++) {
                    JSONObject computer = computers.getJSONObject(i);
                    String id = computer.getString("id");
                    Button b = new Button(this);
                    b.setText(computer.optString("name", "Computer"));
                    styleButton(b, BLUE);
                    b.setOnClickListener(v -> {
                        selectedId = id;
                        shutdownButton.setEnabled(true);
                        status.setText("Selected: " + computer.optString("name", "Computer"));
                        send("overview", id);
                    });
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
                    params.topMargin = dp(4);
                    root.addView(b, params);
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
                removeDynamicViews();
                if (rows != null) {
                    for (int i = 0; i < Math.min(rows.length(), 15); i++) {
                        JSONObject p = rows.getJSONObject(i);
                        root.addView(text(p.optString("name") + "\nPID " + p.optInt("pid") +
                            " · CPU " + (p.isNull("cpu") ? "—" :
                                String.format(java.util.Locale.ROOT, "%.1f%%", p.optDouble("cpu"))) +
                            " · RAM " + String.format(java.util.Locale.ROOT, "%.0f MB",
                                p.optDouble("memory") / 1048576d), 12, false));
                    }
                }
            } else if ("prepareShutdown".equals(action)) {
                showShutdownConfirmation(response);
            } else if ("confirmShutdown".equals(action)) {
                String message = response.optString("message",
                    "Shutdown request sent. Completion is not verified.");
                status.setText(response.optString("computer", "Computer") +
                    "\nShutdown: " + response.optString("status", "requested"));
                new AlertDialog.Builder(this)
                    .setTitle("Shutdown request sent")
                    .setMessage(message + "\n\nThe watch will not retry this request.")
                    .setPositiveButton("OK", null)
                    .show();
            }
        } catch (Exception e) {
            status.setText("Invalid response from phone");
        }
    }

    private void removeDynamicViews() {
        int start = Math.min(6, root.getChildCount());
        root.removeViews(start, root.getChildCount() - start);
    }

    private void showShutdownConfirmation(JSONObject prepared) {
        String confirmation = prepared.optString("confirmation");
        if (selectedId == null || confirmation.isEmpty()) {
            status.setText("Shutdown confirmation was incomplete. No action sent.");
            return;
        }
        String name = prepared.optString("computer", "Selected computer");
        String target = prepared.optString("target", "Entire computer");
        String warning = prepared.optString("warning",
            "Save your work first. Unsaved work may be lost.");
        int expires = Math.max(1, Math.min(60, prepared.optInt("expiresIn", 60)));
        status.setText("Review shutdown confirmation");
        new AlertDialog.Builder(this)
            .setTitle("Shut down " + name + "?")
            .setMessage(target + "\n\n" + warning +
                "\n\nThis confirmation expires in " + expires +
                " seconds and can be used only once.")
            .setNegativeButton("Cancel", (dialog, which) ->
                status.setText("Shutdown cancelled."))
            .setOnCancelListener(dialog -> status.setText("Shutdown cancelled."))
            .setPositiveButton("Confirm shutdown", (dialog, which) -> {
                if (selectedId == null) {
                    status.setText("No computer selected. No action sent.");
                    return;
                }
                send("confirmShutdown", selectedId, confirmation);
            })
            .show();
    }
}
