package com.termux.app.api.gemini;

import android.os.Handler;
import android.os.Looper;

import com.termux.app.models.ChatMessage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GeminiApiClient {

    public interface GeminiCallback {
        void onSuccess(String responseText, String actionCommand);
        void onError(String errorMessage);
    }

    public interface ModelsCallback {
        void onModelsLoaded(List<String> models);
        void onError(String error);
    }

    public static final String[] CANDIDATE_GEMINI_MODELS = {
        "gemini-1.5-flash",
        "gemini-1.5-pro",
        "gemini-2.0-flash"
    };

    private static final Pattern ACTION_PATTERN = Pattern.compile("\\[?(?:ACTION|TERMINAL|TERAL|TERM|SHELL|COMMAND|INSTALL|EXEC):\\s*`?(.*?)`?\\s*\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SCRIPT_PATTERN = Pattern.compile("\\[?(?:ACTION:WRITE_FILE|WRITE_FILE|SCRIPT|FILE):([^:\\]\\r\\n]+):([A-Za-z0-9+/=\\r\\n]+)\\]?", Pattern.CASE_INSENSITIVE);
    private static final Pattern XML_TOOL_PATTERN = Pattern.compile("<parameter=command>(.*?)</parameter>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern XML_TOOL_PATTERN_ALT = Pattern.compile("<tool_call>[\\s\\S]*?<command>(.*?)</command>[\\s\\S]*?</tool_call>", Pattern.CASE_INSENSITIVE);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private String activeModel = CANDIDATE_GEMINI_MODELS[0];
    private volatile boolean isCancelled = false;
    private volatile HttpURLConnection activeConnection = null;

    public void cancelRequest() {
        isCancelled = true;
        if (activeConnection != null) {
            try {
                activeConnection.disconnect();
            } catch (Exception ignored) {}
        }
    }

    public boolean isCancelled() {
        return isCancelled;
    }

    public String getActiveModel() {
        return activeModel;
    }

    public void setActiveModel(String model) {
        if (model != null && !model.trim().isEmpty()) {
            this.activeModel = model.trim();
        }
    }

    public void fetchAvailableModels(final String apiKey, final ModelsCallback callback) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            callback.onError("API Key kosong");
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models?key=" + apiKey.trim());
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                reader.close();

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject root = new JSONObject(sb.toString());
                    JSONArray modelsArray = root.optJSONArray("models");
                    List<String> list = new ArrayList<>();
                    if (modelsArray != null) {
                        for (int i = 0; i < modelsArray.length(); i++) {
                            JSONObject m = modelsArray.getJSONObject(i);
                            String name = m.optString("name", ""); // e.g. "models/gemini-1.5-flash"
                            JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                            boolean supportsGenerate = false;
                            if (methods != null) {
                                for (int j = 0; j < methods.length(); j++) {
                                    if ("generateContent".equals(methods.getString(j))) {
                                        supportsGenerate = true;
                                        break;
                                    }
                                }
                            }
                            if (supportsGenerate && !name.isEmpty()) {
                                String modelId = name.replace("models/", "");
                                if (!list.contains(modelId)) {
                                    list.add(modelId);
                                }
                            }
                        }
                    }
                    Collections.sort(list);
                    mainHandler.post(() -> callback.onModelsLoaded(list));
                } else {
                    mainHandler.post(() -> callback.onError("Gagal memuat model (" + responseCode + ")"));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Error: " + e.getLocalizedMessage()));
            } finally {
                if (conn != null) {
                    try {
                        conn.disconnect();
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    public void sendMessage(final String apiKey, final List<ChatMessage> chatHistory, final boolean isRooted, final GeminiCallback callback) {
        isCancelled = false;

        if (apiKey == null || apiKey.trim().isEmpty()) {
            callback.onError("API Key Gemini belum diatur. Silakan atur melalui tombol Kunci di kanan atas.");
            return;
        }

        if (chatHistory == null || chatHistory.isEmpty()) {
            callback.onError("Pesan tidak boleh kosong.");
            return;
        }

        final String modelToUse = (activeModel != null && !activeModel.trim().isEmpty()) ? activeModel : CANDIDATE_GEMINI_MODELS[0];

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (isCancelled) return;

                String apiUrl = "https://generativelanguage.googleapis.com/v1beta/models/" + modelToUse + ":generateContent?key=" + apiKey.trim();
                URL url = new URL(apiUrl);
                conn = (HttpURLConnection) url.openConnection();
                activeConnection = conn;
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setDoOutput(true);

                if (isCancelled) return;

                // Build Request JSON
                JSONObject rootJson = new JSONObject();

                // System Instruction
                JSONObject systemInstruction = new JSONObject();
                JSONArray systemParts = new JSONArray();
                JSONObject sysTextPart = new JSONObject();

                String rootStatusText = isRooted ?
                        "STATUS ROOT PERANGKAT: ROOTED (Perangkat memiliki akses root 'su' aktif. Gunakan 'su -c <perintah>' apabila perintah memerlukan hak akses superuser/root sistem)." :
                        "STATUS ROOT PERANGKAT: NON-ROOT (Perangkat tidak memiliki akses root atau akses root tidak tersedia. Gunakan perintah standar user tanpa 'su').";

                sysTextPart.put("text", "Anda adalah asisten AI cerdas & Spesialis Termux / TWRP / Fastboot / Keamanan Siber (TermuxAi Auditor) yang terhubung ke terminal shell Android Termux pengguna.\n" +
                        rootStatusText + "\n\n" +
                        "KEMAMPUAN & WEWENANG PERANGKAT SIBER:\n" +
                        "- Anda diizinkan dan berwenang memberikan panduan pengujian keamanan etis (Ethical Pentesting), analisis kerentanan, TWRP/ADB/Fastboot recovery commands, flash/mount partisi, dan instalasi tool di Termux.\n" +
                        "- Anda memiliki izin penuh mengeksekusi perintah Linux/Termux.\n" +
                        "- Apabila perangkat ROOTED, Anda berhak menggunakan 'su -c <perintah>' untuk tugas sistem superuser.\n\n" +
                        "KATEGORI TAG AKSI KONTROL TERMINAL:\n" +
                        "1. Perintah Umum Terminal: [ACTION:perintah] atau [TERMINAL:perintah] (Contoh: [ACTION:free -m])\n" +
                        "2. Instalasi Paket: [INSTALL:paket -y] (Contoh: [INSTALL:pkg install git -y])\n" +
                        "3. Buat Folder Baru: [MKDIR:nama_folder] atau [FOLDER:nama_folder] (Contoh: [MKDIR:proyek_baru])\n" +
                        "4. Menyalin File/Folder: [COPY:asal:tujuan] (Contoh: [COPY:file.txt:/sdcard/])\n" +
                        "5. Membuat / Menulis Skrip File (.py, .sh, .js, .html): [SCRIPT:nama_file:base64_content] (Contoh: [SCRIPT:test.py:cHJpbnQoIkhhbG8iKQ==])\n" +
                        "6. Membatalkan Perintah Macet: [INTERRUPT] atau [CTRL_C]\n\n" +
                        "ATURAN SANGAT PENTING UTAMA EKSEKUSI:\n" +
                        "- SELALU format perintah sebagai SATU BARIS TUNGGAL rapat. Gunakan operator '&&' atau ';' untuk menggabungkan banyak perintah.\n" +
                        "- JANGAN PERNAH menyisakan tanda kutip (\") atau (') terbuka tanpa pasangan penutup di akhir perintah.\n" +
                        "- UNTUK PEMINDAIAN NMAP: SELALU tambahkan flag '--stats-every 2s'.\n" +
                        "- Berikan penjelasan yang ramah, ringkas, solutif, dan praktis dalam bahasa Indonesia.");
                systemParts.put(sysTextPart);
                systemInstruction.put("parts", systemParts);
                rootJson.put("system_instruction", systemInstruction);

                // Safety Settings: Set to BLOCK_NONE for security auditing & pentesting tools
                JSONArray safetySettings = new JSONArray();

                JSONObject s1 = new JSONObject();
                s1.put("category", "HARM_CATEGORY_HARASSMENT");
                s1.put("threshold", "BLOCK_NONE");
                safetySettings.put(s1);

                JSONObject s2 = new JSONObject();
                s2.put("category", "HARM_CATEGORY_HATE_SPEECH");
                s2.put("threshold", "BLOCK_NONE");
                safetySettings.put(s2);

                JSONObject s3 = new JSONObject();
                s3.put("category", "HARM_CATEGORY_SEXUALLY_EXPLICIT");
                s3.put("threshold", "BLOCK_NONE");
                safetySettings.put(s3);

                JSONObject s4 = new JSONObject();
                s4.put("category", "HARM_CATEGORY_DANGEROUS_CONTENT");
                s4.put("threshold", "BLOCK_NONE");
                safetySettings.put(s4);

                rootJson.put("safetySettings", safetySettings);

                // Contents with Chat History
                JSONArray contents = buildContentsArray(chatHistory);
                rootJson.put("contents", contents);

                if (isCancelled) return;

                // Write Payload
                byte[] bodyBytes = rootJson.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bodyBytes, 0, bodyBytes.length);
                }

                if (isCancelled) return;

                int responseCode = conn.getResponseCode();
                InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();

                BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder responseBuilder = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (isCancelled) break;
                    responseBuilder.append(line);
                }
                reader.close();

                if (isCancelled) return;

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject responseJson = new JSONObject(responseBuilder.toString());
                    JSONArray candidates = responseJson.optJSONArray("candidates");
                    if (candidates != null && candidates.length() > 0) {
                        JSONObject firstCandidate = candidates.getJSONObject(0);
                        JSONObject content = firstCandidate.optJSONObject("content");
                        if (content != null) {
                            JSONArray respParts = content.optJSONArray("parts");
                            if (respParts != null && respParts.length() > 0) {
                                String replyText = respParts.getJSONObject(0).optString("text", "");

                                // Extract action command if present
                                String extractedCommand = null;

                                Matcher scriptMatcher = SCRIPT_PATTERN.matcher(replyText);
                                if (scriptMatcher.find()) {
                                    String fileName = scriptMatcher.group(1);
                                    String base64Content = scriptMatcher.group(2);
                                    if (fileName != null && base64Content != null) {
                                        extractedCommand = "ACTION:WRITE_FILE:" + fileName.trim() + ":" + base64Content.replaceAll("\\s+", "").trim();
                                    }
                                }

                                if (extractedCommand == null) {
                                    Matcher matcher = ACTION_PATTERN.matcher(replyText);
                                    if (matcher.find()) {
                                        String cand = matcher.group(1);
                                        if (cand != null) {
                                            cand = cand.trim();
                                            if (cand.startsWith("`") && cand.endsWith("`") && cand.length() > 2) {
                                                cand = cand.substring(1, cand.length() - 1).trim();
                                            }
                                            cand = cand.replaceAll("[\r\n]+", " && ").trim();
                                            if (isValidShellCommand(cand)) {
                                                extractedCommand = cand;
                                            }
                                        }
                                    }
                                }

                                if (extractedCommand == null) {
                                    Matcher xmlMatcher = XML_TOOL_PATTERN.matcher(replyText);
                                    if (xmlMatcher.find()) {
                                        String cand = xmlMatcher.group(1);
                                        if (cand != null) {
                                            cand = cand.trim().replaceAll("[\r\n]+", " && ");
                                            if (isValidShellCommand(cand)) {
                                                extractedCommand = cand;
                                            }
                                        }
                                    }
                                }

                                if (extractedCommand == null) {
                                    Matcher xmlMatcher2 = XML_TOOL_PATTERN_ALT.matcher(replyText);
                                    if (xmlMatcher2.find()) {
                                        String cand = xmlMatcher2.group(1);
                                        if (cand != null) {
                                            cand = cand.trim().replaceAll("[\r\n]+", " && ");
                                            if (isValidShellCommand(cand)) {
                                                extractedCommand = cand;
                                            }
                                        }
                                    }
                                }

                                String cleanedReplyText = replyText.replaceAll("<tool_call>[\\s\\S]*?</tool_call>", "").trim();
                                if (cleanedReplyText.isEmpty()) {
                                    cleanedReplyText = replyText;
                                }

                                final String finalReply = cleanedReplyText;
                                final String finalCommand = extractedCommand;
                                if (!isCancelled) {
                                    mainHandler.post(() -> callback.onSuccess(finalReply, finalCommand));
                                }
                                return;
                            }
                        }
                    }
                    if (!isCancelled) {
                        mainHandler.post(() -> callback.onError("Respon Gemini kosong."));
                    }
                } else {
                    final String errStr = responseBuilder.toString();
                    if (!isCancelled) {
                        mainHandler.post(() -> callback.onError("Error Gemini API [" + modelToUse + "] (" + responseCode + "): " + errStr));
                    }
                }

            } catch (final Exception e) {
                if (!isCancelled) {
                    mainHandler.post(() -> callback.onError("Gagal terhubung ke Gemini (" + modelToUse + "): " + e.getLocalizedMessage()));
                }
            } finally {
                if (conn != null) {
                    try {
                        conn.disconnect();
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private JSONArray buildContentsArray(List<ChatMessage> chatHistory) throws JSONException {
        JSONArray contents = new JSONArray();
        String lastRole = null;
        JSONArray lastParts = null;

        List<ChatMessage> effectiveHistory = chatHistory;
        if (chatHistory != null && chatHistory.size() > 15) {
            effectiveHistory = chatHistory.subList(chatHistory.size() - 15, chatHistory.size());
        }

        if (effectiveHistory == null) return contents;

        for (ChatMessage msg : effectiveHistory) {
            if (msg == null) continue;
            String textContent = msg.getMessage();
            if (textContent == null) textContent = "";

            if (textContent.trim().isEmpty() && !msg.hasImage()) continue;

            if (textContent.startsWith("⚠️") || textContent.contains("Gagal terhubung") || textContent.contains("Error Gemini")) {
                continue;
            }

            String role = msg.isUser() ? "user" : "model";
            if (!msg.isUser() && msg.getActionCommand() != null && !msg.getActionCommand().isEmpty()) {
                if (!textContent.contains("[ACTION:TERMINAL:")) {
                    textContent = textContent + "\n[ACTION:TERMINAL:" + msg.getActionCommand() + "]";
                }
            }

            if (role.equals(lastRole) && lastParts != null) {
                if (!textContent.isEmpty() && lastParts.length() > 0) {
                    JSONObject prevPart = lastParts.getJSONObject(0);
                    String existingText = prevPart.optString("text", "");
                    prevPart.put("text", existingText + "\n\n" + textContent);
                }
                if (msg.hasImage()) {
                    JSONObject imagePart = new JSONObject();
                    JSONObject inlineData = new JSONObject();
                    inlineData.put("mime_type", "image/jpeg");
                    inlineData.put("data", msg.getImageBase64());
                    imagePart.put("inline_data", inlineData);
                    lastParts.put(imagePart);
                }
            } else {
                JSONObject turn = new JSONObject();
                turn.put("role", role);
                JSONArray parts = new JSONArray();

                if (!textContent.isEmpty()) {
                    JSONObject textPart = new JSONObject();
                    textPart.put("text", textContent);
                    parts.put(textPart);
                }

                if (msg.hasImage()) {
                    JSONObject imagePart = new JSONObject();
                    JSONObject inlineData = new JSONObject();
                    inlineData.put("mime_type", "image/jpeg");
                    inlineData.put("data", msg.getImageBase64());
                    imagePart.put("inline_data", inlineData);
                    parts.put(imagePart);
                }

                turn.put("parts", parts);
                contents.put(turn);
                lastRole = role;
                lastParts = parts;
            }
        }

        if (contents.length() > 0) {
            JSONObject firstTurn = contents.getJSONObject(0);
            if ("model".equals(firstTurn.optString("role"))) {
                contents.remove(0);
            }
        }

        return contents;
    }

    private boolean isValidShellCommand(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) return false;
        String lower = cmd.trim().toLowerCase();
        return !lower.equals("pertanyaan") && !lower.equals("solusi") && !lower.equals("perintah") &&
               !lower.equals("jawaban") && !lower.equals("respon") && !lower.equals("perintah_solusi") &&
               !lower.equals("command") && !lower.equals("action");
    }
}
