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

    Rail(List<String> labels, boolean selectOnFocus, OnChoose onChoose) {
        this.labels = labels; this.selectOnFocus = selectOnFocus; this.onChoose = onChoose;
    }

    void setSelected(int i) { int old = selected; selected = i; notifyItemChanged(old); notifyItemChanged(i); }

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
        t.setOnFocusChangeListener((v, has) -> {
            v.setBackgroundColor(has ? 0x22FFB545 : 0x00000000);
            if (has && selectOnFocus) { setSelected(pos); onChoose.choose(pos); }
        });
        t.setOnClickListener(v -> { setSelected(pos); onChoose.choose(pos); });
    }

    static final class VH extends RecyclerView.ViewHolder { VH(View v) { super(v); } }
}
