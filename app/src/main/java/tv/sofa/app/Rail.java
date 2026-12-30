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
    private final boolean horizontal;
    private int selected = 0;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    Rail(List<String> labels, boolean selectOnFocus, OnChoose onChoose) {
        this(labels, selectOnFocus, false, onChoose);
    }

    Rail(List<String> labels, boolean selectOnFocus, boolean horizontal, OnChoose onChoose) {
        this.labels = labels; this.selectOnFocus = selectOnFocus; this.horizontal = horizontal; this.onChoose = onChoose;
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
        RecyclerView.LayoutParams lp;
        if (horizontal) {
            lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(8, 2, 8, 2);
            t.setLayoutParams(lp);
            t.setPadding(40, 18, 40, 18);
            t.setTextSize(17); t.setGravity(Gravity.CENTER);
        } else {
            lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(10, 3, 10, 3);
            t.setLayoutParams(lp);
            t.setPadding(28, 22, 28, 22);
            t.setTextSize(17); t.setGravity(Gravity.CENTER_VERTICAL);
        }
        t.setFocusable(true); t.setFocusableInTouchMode(true);
        return new VH(t);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int pos) {
        TextView t = (TextView) h.itemView;
        t.setText(labels.get(pos));
        apply(t, pos, t.hasFocus());
        t.setOnFocusChangeListener((v, has) -> {
            apply((TextView) v, pos, has);
            if (has && selectOnFocus) { setSelected(pos); onChoose.choose(pos); }
        });
        t.setOnClickListener(v -> { setSelected(pos); onChoose.choose(pos); });
    }

    /** Estilo de cada fila según foco/selección: enfocada = pastilla ámbar rellena; seleccionada = tenue. */
    private void apply(TextView t, int pos, boolean focused) {
        boolean sel = pos == selected;
        if (focused) {
            t.setBackground(railBg(0xFFFFB545)); t.setTextColor(0xFF161003);
            t.setTypeface(null, android.graphics.Typeface.BOLD);
        } else if (sel) {
            t.setBackground(railBg(0x2BFFB545)); t.setTextColor(0xFFFFC970);
            t.setTypeface(null, android.graphics.Typeface.BOLD);
        } else {
            t.setBackground(null); t.setTextColor(0xFFD3DAE6);
            t.setTypeface(null, android.graphics.Typeface.NORMAL);
        }
    }

    private static android.graphics.drawable.GradientDrawable railBg(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color); g.setCornerRadius(14f);
        return g;
    }

    static final class VH extends RecyclerView.ViewHolder { VH(View v) { super(v); } }
}
