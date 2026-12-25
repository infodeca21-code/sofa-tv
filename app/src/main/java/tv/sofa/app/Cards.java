package tv.sofa.app;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import tv.sofa.app.core.Item;

/** Rejilla de tarjetas para canales, películas, series o episodios. */
final class Cards extends RecyclerView.Adapter<Cards.VH> {
    interface OnPick { void pick(Item item); }
    interface OnLong { void onLong(Item item); }

    private final List<Item> items;
    private final OnPick onPick;
    private OnLong onLong;

    Cards(List<Item> items, OnPick onPick) { this.items = items; this.onPick = onPick; }
    Cards onLong(OnLong l) { this.onLong = l; return this; }

    @Override public int getItemCount() { return items.size(); }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        Context c = parent.getContext();
        FrameLayout card = new FrameLayout(c);
        card.setLayoutParams(new RecyclerView.LayoutParams(300, 210));
        card.setPadding(10, 10, 10, 10);
        card.setBackgroundColor(0xFF1B2231);
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);

        ImageView logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120);
        card.addView(logo, lp);

        TextView name = new TextView(c);
        name.setTextColor(0xFFEEF1F6); name.setTextSize(14);
        name.setMaxLines(2); name.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.gravity = Gravity.BOTTOM; card.addView(name, np);

        return new VH(card, logo, name);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int pos) {
        Item it = items.get(pos);
        h.name.setText(it.name);
        ImageLoader.into(h.logo, it.logo);
        View card = h.itemView;
        card.setOnFocusChangeListener((v, has) -> {
            v.setBackgroundColor(has ? 0xFFFFB545 : 0xFF1B2231);
            h.name.setTextColor(has ? 0xFF1C1405 : 0xFFEEF1F6);
            h.name.setTypeface(null, has ? Typeface.BOLD : Typeface.NORMAL);
            v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
        });
        card.setOnClickListener(v -> onPick.pick(it));
        card.setOnLongClickListener(v -> { if (onLong != null) { onLong.onLong(it); return true; } return false; });
    }

    static final class VH extends RecyclerView.ViewHolder {
        final ImageView logo; final TextView name;
        VH(View v, ImageView logo, TextView name) { super(v); this.logo = logo; this.name = name; }
    }
}
