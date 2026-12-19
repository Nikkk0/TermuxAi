package com.termux.app.api.openai;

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
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class OpenAiApiClient {

    private static final String TAG = "TermuxAi_CustomOpenAI";

    public interface OpenAiCallback {
        void onSuccess(String responseText, String actionCommand);
        void onError(String errorMessage);
    }

    public interface OpenAiModelsCallback {
        void onModelsLoaded(List<String> models);
        void onError(String error);
    }

    public static final String DEFAULT_BASE_URL = "https://token-plan-sgp.xiaomimimo.com/v1";
    public static final String OPENCODE_BASE_URL = "https://opencode.ai/zen/go/v1";

    public static final String[] CANDIDATE_OPENAI_MODELS = {
        "mimo-v2.6-pro",
        "mimo-v1",
        "mimo-v2-flash",
        "gpt-4o-mini",
        "gpt-4o",
        "deepseek-chat"
    };

    public static final String[] CANDIDATE_OPENCODE_MODELS = {
        "claude-3-5-sonnet",
        "gpt-4o",
        "gpt-4o-mini",
        "deepseek-chat",
        "claude-3-opus"
    };

    private static final Pattern ACTION_PATTERN = Pattern.compile("\\[?(?:ACTION|TERMINAL|TERAL|TERM|SHELL|COMMAND|INSTALL|EXEC):\\s*`?(.*?)`?\\s*\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SCRIPT_PATTERN = Pattern.compile("\\[?(?:ACTION:WRITE_FILE|WRITE_FILE|SCRIPT|FILE):([^:\\]\\r\\n]+):([A-Za-z0-9+/=\\r\\n]+)\\]?", Pattern.CASE_INSENSITIVE);
    private static final Pattern XML_TOOL_PATTERN = Pattern.compile("<parameter=command>(.*?)</parameter>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern XML_TOOL_PATTERN_ALT = Pattern.compile("<tool_call>[\\s\\S]*?<command>(.*?)</command>[\\s\\S]*?</tool_call>", Pattern.CASE_INSENSITIVE);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private String baseUrl = DEFAULT_BASE_URL;
    private String activeModel = CANDIDATE_OPENAI_MODELS[0];

    public static String resolveBaseUrlForKey(String apiKey) {
        if (apiKey != null && apiKey.trim().startsWith("oc_sk_")) {
            return OPENCODE_BASE_URL;
        }
        return DEFAULT_BASE_URL;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String url) {
        if (url != null && !url.trim().isEmpty()) {
            String trimmed = url.trim();
            if (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            this.baseUrl = trimmed;
        }
    }

    public String getActiveModel() {
        return activeModel;
    }

    public void setActiveModel(String model) {
        if (model != null && !model.trim().isEmpty()) {
            this.activeModel = model.trim();
        }
    }

    public void fetchAvailableModels(final String apiKey, final OpenAiModelsCallback callback) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            callback.onError("API Key kosong");
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(baseUrl + "/models");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
                if (apiKey.trim().startsWith("oc_sk_") || baseUrl.contains("opencode.ai")) {
                    conn.setRequestProperty("x-opencode-session", "termux-ai-" + UUID.randomUUID().toString());
                }
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);

                int responseCode = conn.getResponseCode();
                Log.d(TAG, "Fetch OpenAI Models HTTP Code: " + responseCode);

                if (responseCode >= 200 && responseCode < 300) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    reader.close();

                    JSONObject root = new JSONObject(sb.toString());
                    JSONArray dataArr = root.optJSONArray("data");
                    if (dataArr == null) {
                        dataArr = root.optJSONArray("models");
                    }

                    List<String> list = new ArrayList<>();
                    if (dataArr != null) {
                        for (int i = 0; i < dataArr.length(); i++) {
                            JSONObject m = dataArr.getJSONObject(i);
                            String id = m.optString("id", m.optString("name", m.optString("model", "")));
                            if (!id.isEmpty() && !list.contains(id)) {
                                list.add(id);
                            }
                        }
                    }
                    if (!list.isEmpty()) {
                        Collections.sort(list);
                        mainHandler.post(() -> callback.onModelsLoaded(list));
                    } else {
                        mainHandler.post(() -> callback.onError("Daftar model kosong dari server"));
                    }
                } else {
                    mainHandler.post(() -> callback.onError("Gagal memuat model (" + responseCode + ")"));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Error: " + e.getLocalizedMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public void sendMessage(final String apiKey, final List<ChatMessage> chatHistory, final boolean isRooted, final OpenAiCallback callback) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            callback.onError("API Key belum diatur.");
            return;
        }

        if (chatHistory == null || chatHistory.isEmpty()) {
            callback.onError("Pesan tidak boleh kosong.");
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(baseUrl + "/chat/completions");
                Log.d(TAG, "Sending Custom OpenAI Chat to: " + url + " | Model: " + activeModel);

                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
                if (apiKey.trim().startsWith("oc_sk_") || baseUrl.contains("opencode.ai")) {
                    conn.setRequestProperty("x-opencode-session", "termux-ai-" + UUID.randomUUID().toString());
                }
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setDoOutput(true);

                JSONArray messagesArray = new JSONArray();

                // System Instruction Message
                JSONObject sysMsg = new JSONObject();
                sysMsg.put("role", "system");
                String rootStatusText = isRooted ?
                        "STATUS ROOT PERANGKAT: ROOTED (Gunakan 'su -c <perintah>' untuk hak akses superuser)." :
                        "STATUS ROOT PERANGKAT: NON-ROOT.";

                String sysText = "Anda adalah asisten AI cerdas (TermuxAi) yang terhubung secara LIVE ke terminal shell Android Termux di HP pengguna.\n" +
                        rootStatusText + "\n\n" +
                        "ATURAN SANGAT PENTING UTAMA EKSEKUSI:\n" +
                        "Setiap kali pengguna meminta Anda mengeksekusi perintah terminal, memeriksa RAM/memori, CPU, storage, file, paket, atau tugas shell: ANDA WAJIB MENYERTAKAN TAG PERINTAH TERMINAL DI AKHIR PESAN ANDA.\n" +
                        "Format tag: [ACTION:TERMINAL:perintah]\n\n" +
                        "CONTOH PENULISAN TAG PERINTAH:\n" +
                        "- Pengguna: Cek RAM\n" +
                        "  Jawaban: Memeriksa penggunaan memori RAM... [ACTION:TERMINAL:free -m]\n" +
                        "- Pengguna: Cek storage\n" +
                        "  Jawaban: Memeriksa penyimpanan sistem... [ACTION:TERMINAL:df -h]\n" +
                        "- Pengguna: Cek paket\n" +
                        "  Jawaban: Memeriksa daftar paket terinstal... [ACTION:TERMINAL:pkg list-installed]\n" +
                        "- Pengguna: Cek aplikasi netflix\n" +
                        "  Jawaban: Memeriksa aplikasi terpasang... [ACTION:TERMINAL:su -c pm list packages | grep -i netflix]\n\n" +
                        "KATEGORI TAG AKSI KONTROL TERMINAL TERSEDIA:\n" +
                        "1. Perintah Umum Terminal: [ACTION:perintah] atau [TERMINAL:perintah] (Contoh: [ACTION:free -m])\n" +
                        "2. Instalasi Paket: [INSTALL:paket -y] (Contoh: [INSTALL:pkg install git -y])\n" +
                        "3. Buat Folder Baru: [MKDIR:nama_folder] atau [FOLDER:nama_folder] (Contoh: [MKDIR:proyek_baru])\n" +
                        "4. Menyalin File/Folder: [COPY:asal:tujuan] (Contoh: [COPY:file.txt:/sdcard/])\n" +
                        "5. Membuat / Menulis Skrip File (.py, .sh, .js, .html): [SCRIPT:nama_file:base64_content] (Contoh: [SCRIPT:test.py:cHJpbnQoIkhhbG8iKQ==])\n" +
                        "6. Membatalkan Perintah Macet: [INTERRUPT] atau [CTRL_C]\n\n" +
                        "ATURAN FORMAL:\n" +
                        "1. SELALU format perintah sebagai SATU BARIS TUNGGAL rapat. Gunakan operator '&&' atau ';' untuk menggabungkan banyak perintah.\n" +
                        "2. JANGAN PERNAH menyisakan tanda kutip (\") atau (') terbuka tanpa pasangan penutup.\n" +
                        "3. UNTUK PEMINDAIAN NMAP: SELALU tambahkan flag '--stats-every 2s'.\n" +
                        "4. UNTUK INSTALASI PAKET (pkg/apt): SELALU sertakan flag non-interaktif (-y -o Dpkg::Options::=\"--force-confdef\" -o Dpkg::Options::=\"--force-confnew\").\n" +
                        "5. Berikan penjelasan yang ramah, ringkas, solutif, dan praktis dalam bahasa Indonesia.";
                sysMsg.put("content", sysText);
                messagesArray.put(sysMsg);

                // User and Assistant Multi-Turn Messages
                for (ChatMessage msg : chatHistory) {
                    if (msg == null) continue;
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
                rootJson.put("model", activeModel);
                rootJson.put("messages", messagesArray);
                rootJson.put("temperature", 0.7);

                byte[] bodyBytes = rootJson.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bodyBytes, 0, bodyBytes.length);
                }

                int responseCode = conn.getResponseCode();
                Log.d(TAG, "Custom OpenAI HTTP Response Code: " + responseCode);

                InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder responseBuilder = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    responseBuilder.append(line);
                }
                reader.close();

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject responseJson = new JSONObject(responseBuilder.toString());
                    JSONArray choices = responseJson.optJSONArray("choices");
                    String replyText = "";
                    if (choices != null && choices.length() > 0) {
                        JSONObject choice0 = choices.getJSONObject(0);
                        JSONObject msgObj = choice0.optJSONObject("message");
                        if (msgObj != null) {
                            replyText = msgObj.optString("content", "");
                        }
                    }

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
                    mainHandler.post(() -> callback.onSuccess(finalReply, finalCommand));
                } else {
                    mainHandler.post(() -> callback.onError("Error Custom API (" + responseCode + "): " + responseBuilder));
                }

            } catch (Exception e) {
                Log.e(TAG, "Custom OpenAI API Exception: " + e.getLocalizedMessage(), e);
                mainHandler.post(() -> callback.onError("Gagal terhubung ke Custom API (" + baseUrl + "): " + e.getLocalizedMessage()));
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
