package tv.sofa.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import tv.sofa.app.core.Item;

/** Rejilla de tarjetas: póster (pelis/series) o logo (TV en directo). */
final class Cards extends RecyclerView.Adapter<Cards.VH> {
    interface OnPick { void pick(Item item); }
    interface OnLong { void onLong(Item item); }

    private final List<Item> items;
    private final OnPick onPick;
    private final boolean poster;
    private OnLong onLong;

    Cards(List<Item> items, OnPick onPick) { this(items, onPick, false); }

    Cards(List<Item> items, OnPick onPick, boolean poster) {
        this.items = items; this.onPick = onPick; this.poster = poster;
    }

    Cards onLong(OnLong l) { this.onLong = l; return this; }

    @Override public int getItemCount() { return items.size(); }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        Context c = parent.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        // Ancho = MATCH_PARENT para que cada tarjeta llene su columna de la parrilla.
        // Alto fijo en dp (escala con la densidad de la tele). Antes eran px fijos y no llenaban.
        int h = (int) ((poster ? 320 : 170) * d), imgH = (int) ((poster ? 250 : 120) * d);
        int pad = (int) (8 * d);
        FrameLayout card = new FrameLayout(c);
        card.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(bg(0xFF1B2231));
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);

        ImageView logo = new ImageView(c);
        logo.setScaleType(poster ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, imgH);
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
        if (it.logo == null || it.logo.isEmpty()) {
            h.logo.setImageDrawable(null);
            h.logo.setBackgroundColor(0xFF232C3E);   // marcador cuando no hay carátula
        } else {
            h.logo.setBackgroundColor(0x00000000);
            ImageLoader.into(h.logo, it.logo);
        }
        View card = h.itemView;
        card.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? bgFocus() : bg(0xFF1B2231));
            v.setElevation(has ? 16f : 0f);
            h.name.setTextColor(has ? 0xFF1C1405 : 0xFFEEF1F6);
            h.name.setTypeface(null, has ? Typeface.BOLD : Typeface.NORMAL);
            v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
        });
        card.setOnClickListener(v -> onPick.pick(it));
        card.setOnLongClickListener(v -> { if (onLong != null) { onLong.onLong(it); return true; } return false; });
    }

    private static GradientDrawable bg(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(16f);
        return g;
    }

    private static GradientDrawable bgFocus() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFFFB545); g.setCornerRadius(16f);
        g.setStroke(4, 0xFFFFFFFF);
        return g;
    }

    static final class VH extends RecyclerView.ViewHolder {
        final ImageView logo; final TextView name;
        VH(View v, ImageView logo, TextView name) { super(v); this.logo = logo; this.name = name; }
    }
}
