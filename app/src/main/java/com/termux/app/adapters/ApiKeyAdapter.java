package com.termux.app.adapters;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.api.gemini.ApiKeyManager;

import java.util.ArrayList;
import java.util.List;

public class ApiKeyAdapter extends RecyclerView.Adapter<ApiKeyAdapter.ViewHolder> {

    public interface OnApiKeyActionListener {
        void onSelectKey(int position);
        void onDeleteKey(int position);
    }

    private final List<String> keysList = new ArrayList<>();
    private int activeIndex = 0;
    private final OnApiKeyActionListener listener;

    public ApiKeyAdapter(OnApiKeyActionListener listener) {
        this.listener = listener;
    }

    public void setKeys(List<String> keys, int activeIndex) {
        this.keysList.clear();
        if (keys != null) {
            this.keysList.addAll(keys);
        }
        this.activeIndex = activeIndex;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_api_key, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String rawKey = keysList.get(position);
        boolean isActive = (position == activeIndex);

        holder.tvMaskedKey.setText((position + 1) + ". " + ApiKeyManager.maskApiKey(rawKey));
        holder.rbSelectKey.setChecked(isActive);

        if (holder.tvProviderBadge != null) {
            String tag = ApiKeyManager.getKeyProviderTag(rawKey);
            holder.tvProviderBadge.setText(tag);
            if (tag.contains("OpenCode")) {
                holder.tvProviderBadge.setBackgroundResource(R.drawable.bg_badge_opencode);
                holder.tvProviderBadge.setTextColor(0xFF9333EA); // purple
            } else if (tag.contains("Mimo")) {
                holder.tvProviderBadge.setBackgroundResource(R.drawable.bg_badge_mimo);
                holder.tvProviderBadge.setTextColor(0xFF059669);
            } else {
                holder.tvProviderBadge.setBackgroundResource(R.drawable.bg_badge_gemini);
                holder.tvProviderBadge.setTextColor(0xFF0284C7);
            }
        }

        if (isActive) {
            holder.itemView.setBackgroundColor(0xFFE0F2FE); // light blue accent tint
            holder.tvMaskedKey.setTypeface(null, Typeface.BOLD);
            holder.tvMaskedKey.setTextColor(0xFF0284C7);
            holder.rbSelectKey.setChecked(true);
        } else {
            holder.itemView.setBackgroundColor(0xFFFFFFFF);
            holder.tvMaskedKey.setTypeface(null, Typeface.NORMAL);
            holder.tvMaskedKey.setTextColor(0xFF1E293B);
            holder.rbSelectKey.setChecked(false);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onSelectKey(holder.getAdapterPosition());
            }
        });

        holder.rbSelectKey.setOnClickListener(v -> {
            if (listener != null) {
                listener.onSelectKey(holder.getAdapterPosition());
            }
        });

        holder.btnDeleteKey.setOnClickListener(v -> {
            if (listener != null) {
                listener.onDeleteKey(holder.getAdapterPosition());
            }
        });
    }

    @Override
    public int getItemCount() {
        return keysList.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final RadioButton rbSelectKey;
        final TextView tvMaskedKey;
        final TextView tvProviderBadge;
        final ImageButton btnDeleteKey;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            rbSelectKey = itemView.findViewById(R.id.rb_select_key);
            tvMaskedKey = itemView.findViewById(R.id.tv_masked_key);
            tvProviderBadge = itemView.findViewById(R.id.tv_provider_badge);
            btnDeleteKey = itemView.findViewById(R.id.btn_delete_key);
        }
    }
}
