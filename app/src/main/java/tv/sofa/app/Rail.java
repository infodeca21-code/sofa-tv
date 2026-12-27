package tv.sofa.app;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

/** Lista vertical de opciones enfocables (secciones de la izquierda o categorías del centro). */
final class Rail extends RecyclerView.Adapter<Rail.VH> {
    interface OnChoose { void choose(int index); }

    private final List<String> labels;
    private final OnChoose onChoose;
    private final boolean selectOnFocus;
    private int selected = 0;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    Rail(List<String> labels, boolean selectOnFocus, OnChoose onChoose) {
        this.labels = labels; this.selectOnFocus = selectOnFocus; this.onChoose = onChoose;
    }

    void setSelected(int i) {
        final int old = selected;
        selected = i;
        // Aplazado: evita "Cannot call this method while RecyclerView is computing a layout or scrolling".
        handler.post(() -> {
            try { notifyItemChanged(old); notifyItemChanged(i); } catch (Throwable ignored) {}
        });
    }

    @Override public int getItemCount() { return labels.size(); }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        TextView t = new TextView(parent.getContext());
        t.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        t.setPadding(36, 26, 36, 26);
        t.setTextSize(18); t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true); t.setFocusableInTouchMode(true);
        return new VH(t);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int pos) {
        TextView t = (TextView) h.itemView;
        t.setText(labels.get(pos));
        boolean sel = pos == selected;
        t.setTextColor(sel ? 0xFFFFB545 : 0xFFEEF1F6);
        t.setTypeface(null, sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        t.setBackground(sel ? railBg(0x33FFB545) : null);
        t.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? railBg(0x55FFB545) : (pos == selected ? railBg(0x33FFB545) : null));
            if (has && selectOnFocus) { setSelected(pos); onChoose.choose(pos); }
        });
        t.setOnClickListener(v -> { setSelected(pos); onChoose.choose(pos); });
    }

    private static android.graphics.drawable.GradientDrawable railBg(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color); g.setCornerRadius(10f);
        return g;
    }

    static final class VH extends RecyclerView.ViewHolder { VH(View v) { super(v); } }
}
