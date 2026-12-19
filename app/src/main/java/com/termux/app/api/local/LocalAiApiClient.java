package com.termux.app.api.local;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.termux.app.models.ChatMessage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LocalAiApiClient {

    private static final String TAG = "TermuxAi_LocalAI";

    public interface LocalAiCallback {
        void onSuccess(String responseText, String actionCommand);
        void onError(String errorMessage);
    }

    public interface LocalModelsCallback {
        void onModelsLoaded(List<String> models);
        void onError(String error);
    }

    private static final String DEFAULT_OLLAMA_HOST = "http://127.0.0.1:11434";
    private static final Pattern ACTION_PATTERN = Pattern.compile("\\[?ACTION:(?:TERMINAL|TERAL|TERM|SHELL|COMMAND):\\s*`?(.*?)`?\\s*\\]", Pattern.CASE_INSENSITIVE);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private String activeLocalModel = "qwen2.5:0.5b";

    public String getActiveLocalModel() {
        return activeLocalModel;
    }

    public void setActiveLocalModel(String model) {
        if (model != null && !model.trim().isEmpty()) {
            this.activeLocalModel = model.trim();
        }
    }

    public void fetchLocalModels(final LocalModelsCallback callback) {
        executor.execute(() -> {
            List<String> list = fetchInstalledLocalModelsSync();
            List<String> formattedList = new ArrayList<>();
            for (String m : list) {
                formattedList.add("[LOCAL] " + m);
            }
            if (formattedList.isEmpty()) {
                formattedList.add("[LOCAL] Ollama / Local AI (Offline)");
                Log.w(TAG, "Belum ada model terunduh di Ollama");
                mainHandler.post(() -> callback.onError("Belum ada model terunduh"));
            } else {
                Log.d(TAG, "Local models loaded: " + formattedList);
                mainHandler.post(() -> callback.onModelsLoaded(formattedList));
            }
        });
    }

    private List<String> fetchInstalledLocalModelsSync() {
        List<String> list = new ArrayList<>();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(DEFAULT_OLLAMA_HOST + "/api/tags");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);

            int code = conn.getResponseCode();
            Log.d(TAG, "fetchInstalledLocalModelsSync HTTP Code: " + code);

            if (code == 200) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                reader.close();

                JSONObject root = new JSONObject(sb.toString());
                JSONArray modelsArr = root.optJSONArray("models");
                if (modelsArr != null) {
                    for (int i = 0; i < modelsArr.length(); i++) {
                        JSONObject m = modelsArr.getJSONObject(i);
                        String name = m.optString("name", "");
                        if (!name.isEmpty()) {
                            list.add(name);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error fetching installed local models: " + e.getLocalizedMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        return list;
    }

    public void sendMessage(final List<ChatMessage> chatHistory, final boolean isRooted, final LocalAiCallback callback) {
        if (chatHistory == null || chatHistory.isEmpty()) {
            callback.onError("Pesan tidak boleh kosong.");
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String modelName = activeLocalModel.replace("[LOCAL] ", "").trim();
                if (modelName.contains("Offline") || modelName.contains("Local AI") || modelName.isEmpty()) {
                    List<String> availableModels = fetchInstalledLocalModelsSync();
                    if (availableModels != null && !availableModels.isEmpty()) {
                        modelName = availableModels.get(0);
                    } else {
                        Log.e(TAG, "No local models available for chat");
                        mainHandler.post(() -> callback.onError("Belum ada model Local AI yang terunduh di Termux.\nSilakan buka ikon Kunci (🔑) -> Tab Local AI -> Tekan 'Qwen (390MB)' untuk mengunduh model pertama Anda."));
                        return;
                    }
                }

                // Official Ollama Chat API endpoint
                URL url = new URL(DEFAULT_OLLAMA_HOST + "/api/chat");
                Log.d(TAG, "Sending Local AI chat to: " + url + " | Model: " + modelName);

                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(120000);
                conn.setDoOutput(true);

                JSONArray messagesArray = new JSONArray();

                // System Instruction Message with Few-Shot Pattern Matching
                JSONObject sysMsg = new JSONObject();
                sysMsg.put("role", "system");
                StringBuilder sysText = new StringBuilder();
                sysText.append("You are TermuxAi, an intelligent AI command assistant connected to Android Termux shell.\n")
                       .append("Your task: Answer user requests and generate terminal commands using the tag [ACTION:TERMINAL:command] at the end of your response.\n\n")
                       .append("EXAMPLES OF COMMAND EXECUTION:\n")
                       .append("User: Cek RAM\n")
                       .append("Assistant: Memeriksa penggunaan RAM... [ACTION:TERMINAL:free -m]\n\n")
                       .append("User: Cek storage\n")
                       .append("Assistant: Memeriksa penyimpanan... [ACTION:TERMINAL:df -h]\n\n")
                       .append("User: Cek paket\n")
                       .append("Assistant: Memeriksa paket terinstal... [ACTION:TERMINAL:pkg list-installed]\n\n")
                       .append("User: Cek memori\n")
                       .append("Assistant: Memeriksa status memori... [ACTION:TERMINAL:free -m]\n\n");
                if (isRooted) {
                    sysText.append("Note: Device has ROOT access (su). Use 'su -c <command>' if superuser access is needed.\n\n");
                }
                sysMsg.put("content", sysText.toString());
                messagesArray.put(sysMsg);

                // User and Assistant Multi-Turn Messages
                for (ChatMessage msg : chatHistory) {
                    if (msg == null || !msg.isVisible()) continue;
                    String text = msg.getMessage();
                    if (text == null || text.trim().isEmpty()) continue;

                    if (text.startsWith("⚠️") || text.contains("Gagal terhubung") || text.contains("Error Gemini")) {
                        continue;
                    }

                    JSONObject m = new JSONObject();
                    m.put("role", msg.isUser() ? "user" : "assistant");
                    m.put("content", text);
                    messagesArray.put(m);
                }

                JSONObject rootJson = new JSONObject();
                rootJson.put("model", modelName);
                rootJson.put("messages", messagesArray);
                rootJson.put("stream", false);

                Log.d(TAG, "Local AI Request Payload: " + rootJson.toString());

                byte[] bodyBytes = rootJson.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bodyBytes, 0, bodyBytes.length);
                }

                int responseCode = conn.getResponseCode();
                Log.d(TAG, "Local AI HTTP Response Code: " + responseCode);

                InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder responseBuilder = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    responseBuilder.append(line);
                }
                reader.close();

                Log.d(TAG, "Local AI Raw Response: " + responseBuilder.toString());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject responseJson = new JSONObject(responseBuilder.toString());
                    JSONObject messageObj = responseJson.optJSONObject("message");
                    String replyText = messageObj != null ? messageObj.optString("content", "") : "";

                    String extractedCommand = null;
                    Matcher matcher = ACTION_PATTERN.matcher(replyText);
                    if (matcher.find()) {
                        String candidate = matcher.group(1);
                        if (candidate != null && isValidShellCommand(candidate.trim())) {
                            extractedCommand = candidate.trim();
                        }
                    }

                    Log.d(TAG, "Local AI Parsed Reply: " + replyText);
                    Log.d(TAG, "Local AI Extracted Command: " + extractedCommand);

                    final String finalReply = replyText;
                    final String finalCommand = extractedCommand;
                    mainHandler.post(() -> callback.onSuccess(finalReply, finalCommand));
                } else {
                    Log.e(TAG, "Local AI Error Response (" + responseCode + "): " + responseBuilder);
                    mainHandler.post(() -> callback.onError("Error Local AI (" + responseCode + "): " + responseBuilder));
                }

            } catch (Exception e) {
                Log.e(TAG, "Local AI Exception: " + e.getLocalizedMessage(), e);
                mainHandler.post(() -> callback.onError("Gagal terhubung ke Local AI (http://127.0.0.1:11434).\nPastikan Ollama sudah aktif dan model sudah terunduh di Termux.\nError: " + e.getLocalizedMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private boolean isValidShellCommand(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) return false;
        String lower = cmd.trim().toLowerCase();
        return !lower.equals("pertanyaan") && !lower.equals("solusi") && !lower.equals("perintah") &&
               !lower.equals("jawaban") && !lower.equals("respon") && !lower.equals("perintah_solusi") &&
               !lower.equals("command") && !lower.equals("action");
    }
}
