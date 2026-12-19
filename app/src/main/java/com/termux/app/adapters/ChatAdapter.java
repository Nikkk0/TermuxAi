package com.termux.app.adapters;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.models.ChatMessage;

import java.util.ArrayList;
import java.util.List;

public class ChatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_USER = 1;
    private static final int VIEW_TYPE_GEMINI = 2;

    public interface OnActionClickListener {
        void onActionClick(String command);
    }

    private final List<ChatMessage> messageList = new ArrayList<>();
    private final OnActionClickListener actionClickListener;

    public ChatAdapter(OnActionClickListener actionClickListener) {
        this.actionClickListener = actionClickListener;
    }

    private boolean isTypingShowing = false;

    public void addMessage(ChatMessage message) {
        removeTypingIndicator();
        messageList.add(message);
        notifyDataSetChanged();
    }

    public void setMessages(List<ChatMessage> list) {
        messageList.clear();
        if (list != null) {
            messageList.addAll(list);
        }
        notifyDataSetChanged();
    }

    public void showTypingIndicator() {
        showTypingIndicator("AI Assistant");
    }

    public void showTypingIndicator(String modelName) {
        removeTypingIndicator();
        isTypingShowing = true;
        String name = (modelName != null && !modelName.trim().isEmpty()) ? modelName.trim() : "AI Assistant";
        messageList.add(new ChatMessage("typing_indicator", ChatMessage.SENDER_GEMINI, "✨ " + name + " sedang mengetik...", null, System.currentTimeMillis()));
        notifyDataSetChanged();
    }

    public void removeTypingIndicator() {
        boolean removed = false;
        for (int i = messageList.size() - 1; i >= 0; i--) {
            ChatMessage msg = messageList.get(i);
            if (msg != null && ("typing_indicator".equals(msg.getId()) || (msg.getMessage() != null && msg.getMessage().contains("sedang mengetik...")))) {
                messageList.remove(i);
                removed = true;
            }
        }
        isTypingShowing = false;
        if (removed) {
            notifyDataSetChanged();
        }
    }

    public List<ChatMessage> getMessageList() {
        List<ChatMessage> list = new ArrayList<>();
        for (ChatMessage msg : messageList) {
            if (msg != null && !"typing_indicator".equals(msg.getId()) && (msg.getMessage() == null || !msg.getMessage().contains("sedang mengetik..."))) {
                list.add(msg);
            }
        }
        return list;
    }

    public void clearMessages() {
        int size = messageList.size();
        messageList.clear();
        notifyItemRangeRemoved(0, size);
    }

    private List<ChatMessage> getVisibleMessages() {
        List<ChatMessage> visible = new ArrayList<>();
        for (ChatMessage msg : messageList) {
            if (msg.isVisible() || "typing_indicator".equals(msg.getId())) {
                visible.add(msg);
            }
        }
        return visible;
    }

    @Override
    public int getItemViewType(int position) {
        return getVisibleMessages().get(position).isUser() ? VIEW_TYPE_USER : VIEW_TYPE_GEMINI;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_USER) {
            View view = inflater.inflate(R.layout.item_chat_user, parent, false);
            return new UserViewHolder(view);
        } else {
            View view = inflater.inflate(R.layout.item_chat_gemini, parent, false);
            return new GeminiViewHolder(view);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage message = getVisibleMessages().get(position);
        if (holder instanceof UserViewHolder) {
            ((UserViewHolder) holder).bind(message);
        } else if (holder instanceof GeminiViewHolder) {
            ((GeminiViewHolder) holder).bind(message, actionClickListener);
        }
    }

    @Override
    public int getItemCount() {
        return getVisibleMessages().size();
    }

    private static void copyToClipboard(Context context, String label, String text) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            ClipData clip = ClipData.newPlainText(label, text);
            clipboard.setPrimaryClip(clip);
            Toast.makeText(context, label + " disalin ke papan klip!", Toast.LENGTH_SHORT).show();
        }
    }

    static class UserViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvMessage;
        private final ImageView ivUserImage;

        public UserViewHolder(@NonNull View itemView) {
            super(itemView);
            tvMessage = itemView.findViewById(R.id.tv_user_message);
            ivUserImage = itemView.findViewById(R.id.iv_user_image);
        }

        public void bind(ChatMessage message) {
            tvMessage.setText(message.getMessage());

            View.OnLongClickListener copyListener = v -> {
                copyToClipboard(v.getContext(), "Pesan Pengguna", message.getMessage());
                return true;
            };
            itemView.setOnLongClickListener(copyListener);
            tvMessage.setOnLongClickListener(copyListener);

            if (message.hasImage()) {
                try {
                    byte[] imageBytes = Base64.decode(message.getImageBase64(), Base64.DEFAULT);
                    Bitmap bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length);
                    if (ivUserImage != null) {
                        ivUserImage.setImageBitmap(bitmap);
                        ivUserImage.setVisibility(View.VISIBLE);
                    }
                } catch (Exception e) {
                    if (ivUserImage != null) {
                        ivUserImage.setVisibility(View.GONE);
                    }
                }
            } else {
                if (ivUserImage != null) {
                    ivUserImage.setVisibility(View.GONE);
                }
            }
        }
    }

    static class GeminiViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvMessage;
        private final TextView tvModelName;
        private final LinearLayout layoutActionBox;
        private final TextView tvActionCommand;
        private final ImageView btnCopyAction;

        public GeminiViewHolder(@NonNull View itemView) {
            super(itemView);
            tvMessage = itemView.findViewById(R.id.tv_gemini_message);
            tvModelName = itemView.findViewById(R.id.tv_model_name);
            layoutActionBox = itemView.findViewById(R.id.layout_action_box);
            tvActionCommand = itemView.findViewById(R.id.tv_action_command);
            btnCopyAction = itemView.findViewById(R.id.btn_copy_action);
        }

        public void bind(final ChatMessage message, final OnActionClickListener actionClickListener) {
            tvMessage.setText(message.getMessage());

            if (!"typing_indicator".equals(message.getId())) {
                View.OnLongClickListener copyListener = v -> {
                    copyToClipboard(v.getContext(), "Pesan AI", message.getMessage());
                    return true;
                };
                itemView.setOnLongClickListener(copyListener);
                tvMessage.setOnLongClickListener(copyListener);
            }

            if (message.getModelName() != null && !message.getModelName().trim().isEmpty()) {
                if (tvModelName != null) {
                    tvModelName.setText("✨ " + message.getModelName());
                    tvModelName.setVisibility(View.VISIBLE);
                }
            } else {
                if (tvModelName != null) {
                    tvModelName.setVisibility(View.GONE);
                }
            }

            if ("typing_indicator".equals(message.getId())) {
                tvMessage.setTypeface(null, Typeface.ITALIC);
                layoutActionBox.setVisibility(View.GONE);
                return;
            } else {
                tvMessage.setTypeface(null, Typeface.NORMAL);
            }

            final String actionCommand = message.getActionCommand();
            if (actionCommand != null && !actionCommand.trim().isEmpty()) {
                layoutActionBox.setVisibility(View.VISIBLE);
                tvActionCommand.setText("[ACTION:TERMINAL:" + actionCommand + "]");

                layoutActionBox.setOnClickListener(v -> {
                    if (actionClickListener != null) {
                        actionClickListener.onActionClick(actionCommand);
                    }
                });

                btnCopyAction.setOnClickListener(v -> {
                    Context context = v.getContext();
                    ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        ClipData clip = ClipData.newPlainText("Terminal Command", actionCommand);
                        clipboard.setPrimaryClip(clip);
                        Toast.makeText(context, "Perintah disalin!", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                layoutActionBox.setVisibility(View.GONE);
            }
        }
    }
}
