package com.termux.app.storage;

import android.content.Context;
import android.content.SharedPreferences;

import com.termux.app.models.ChatMessage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class ChatHistoryStorage {

    private static final String PREF_NAME = "gemini_chat_memory";
    private static final String KEY_HISTORY_JSON = "chat_history_list";

    public static void saveChatHistory(Context context, List<ChatMessage> messages) {
        if (context == null) return;
        try {
            JSONArray array = new JSONArray();
            if (messages != null) {
                for (ChatMessage msg : messages) {
                    if (msg == null || "typing_indicator".equals(msg.getId())) continue;
                    JSONObject obj = new JSONObject();
                    obj.put("id", msg.getId());
                    obj.put("sender", msg.getSender());
                    obj.put("message", msg.getMessage());
                    obj.put("actionCommand", msg.getActionCommand() != null ? msg.getActionCommand() : "");
                    obj.put("imageBase64", msg.getImageBase64() != null ? msg.getImageBase64() : "");
                    obj.put("modelName", msg.getModelName() != null ? msg.getModelName() : "");
                    obj.put("visible", msg.isVisible());
                    obj.put("timestamp", msg.getTimestamp());
                    array.put(obj);
                }
            }
            SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString(KEY_HISTORY_JSON, array.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static List<ChatMessage> loadChatHistory(Context context) {
        List<ChatMessage> list = new ArrayList<>();
        if (context == null) return list;
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            String jsonStr = prefs.getString(KEY_HISTORY_JSON, null);
            if (jsonStr != null && !jsonStr.trim().isEmpty()) {
                JSONArray array = new JSONArray(jsonStr);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject obj = array.getJSONObject(i);
                    String id = obj.optString("id");
                    String sender = obj.optString("sender");
                    String message = obj.optString("message");

                    if ("typing_indicator".equals(id) || (message != null && message.contains("sedang mengetik..."))) {
                        continue;
                    }
                    String actionCommand = obj.optString("actionCommand");
                    if (actionCommand.isEmpty()) actionCommand = null;
                    String imageBase64 = obj.optString("imageBase64");
                    if (imageBase64.isEmpty()) imageBase64 = null;
                    String modelName = obj.optString("modelName");
                    if (modelName.isEmpty()) modelName = null;
                    boolean visible = obj.optBoolean("visible", true);
                    long timestamp = obj.optLong("timestamp", System.currentTimeMillis());

                    list.add(new ChatMessage(id, sender, message, actionCommand, imageBase64, modelName, visible, timestamp));
                }
            }
        } catch (Exception ignored) {}
        return list;
    }

    public static void clearChatHistory(Context context) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(KEY_HISTORY_JSON).apply();
    }
}
