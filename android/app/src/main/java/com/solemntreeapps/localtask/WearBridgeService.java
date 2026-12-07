package com.solemntreeapps.localtask;

import android.util.Log;
import com.google.android.gms.wearable.*;
import org.json.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Phone-side Wear OS relay. Credentials never leave the phone.
 * The watch currently has read-only access: no process or power commands are accepted.
 */
public final class WearBridgeService extends WearableListenerService {
    private final ExecutorService worker = Executors.newFixedThreadPool(2);

    @Override public void onMessageReceived(MessageEvent event) {
        if (!"/localtask/request".equals(event.getPath())) {
            super.onMessageReceived(event);
            return;
        }
        if (event.getData().length > 4096) return;
        final String nodeId = event.getSourceNodeId();
        final String raw = new String(event.getData(), java.nio.charset.StandardCharsets.UTF_8);
        worker.execute(() -> handle(nodeId, raw));
    }

    private void handle(String nodeId, String raw) {
        JSONObject request;
        String requestId = "";
        JSONObject response = new JSONObject();
        try {
            request = new JSONObject(raw);
            requestId = request.optString("requestId", "");
            if (requestId.length() > 64) throw new IllegalArgumentException("Invalid request");
            String action = request.getString("action");
            response.put("action", action);
            ProfileStore store = new ProfileStore(this);
            JSONArray profiles = store.load();
            if ("computers".equals(action)) {
                JSONArray computers = new JSONArray();
                for (int i = 0; i < profiles.length(); i++) {
                    JSONObject p = profiles.getJSONObject(i);
                    computers.put(new JSONObject().put("id", p.getString("id"))
                        .put("name", p.optString("name", "Computer")));
                }
                response.put("computers", computers);
            } else if ("overview".equals(action) || "processes".equals(action)) {
                String id = request.getString("computerId");
                JSONObject profile = null;
                for (int i = 0; i < profiles.length(); i++) {
                    JSONObject p = profiles.getJSONObject(i);
                    if (id.equals(p.optString("id"))) { profile = p; break; }
                }
                if (profile == null) throw new SecurityException("Computer profile not found");
                AgentClient client = new AgentClient(profile.getString("host"), profile.getString("port"),
                    profile.getString("token"), profile.getString("fingerprint"));
                if ("overview".equals(action)) {
                    JSONObject computer = new JSONObject().put("name", profile.optString("name", "Computer"));
                    try {
                        client.checkOnline();
                        computer.put("status", "Online");
                    } catch (Exception e) {
                        computer.put("status", "Unreachable");
                        computer.put("detail", ConnectionStatus.message(e));
                        response.put("computer", computer);
                        response.put("ok", true);
                        reply(nodeId, requestId, response);
                        return;
                    }
                    try {
                        JSONObject metrics = client.metrics();
                        JSONObject sample = metrics.optJSONObject("current");
                        if (sample == null) {
                            JSONArray samples = metrics.optJSONArray("samples");
                            if (samples != null && samples.length() > 0) sample = samples.optJSONObject(samples.length()-1);
                        }
                        if (sample != null) {
                            double cpu = sample.isNull("cpu") ? Double.NaN : sample.optDouble("cpu", Double.NaN);
                            double total = sample.optDouble("memory_total", 0);
                            double used = sample.optDouble("memory_used", 0);
                            computer.put("cpu", Double.isNaN(cpu) ? "—" : String.format(java.util.Locale.ROOT, "%.0f%%", cpu));
                            computer.put("memory", total > 0 ? String.format(java.util.Locale.ROOT, "%.0f%%", 100d * used / total) : "—");
                        }
                    } catch (Exception ignored) { }
                    response.put("computer", computer);
                } else {
                    response.put("processes", client.processes().optJSONArray("processes"));
                }
            } else {
                throw new SecurityException("This watch release supports read-only actions");
            }
            response.put("ok", true);
        } catch (Exception e) {
            try { response.put("ok", false).put("error", safeMessage(e)); } catch (JSONException ignored) {}
        }
        reply(nodeId, requestId, response);
    }

    private String safeMessage(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isEmpty()) return "LocalTask request failed";
        return m.length() > 120 ? m.substring(0, 120) : m;
    }
    private void reply(String nodeId, String requestId, JSONObject response) {
        try {
            response.put("requestId", requestId);
            Wearable.getMessageClient(this).sendMessage(nodeId, "/localtask/response", response.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w("LocalTaskWear", "Could not send watch response", e);
        }
    }
    @Override public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
