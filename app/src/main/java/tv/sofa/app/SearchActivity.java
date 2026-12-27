package tv.sofa.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import tv.sofa.app.core.Catalog;
import tv.sofa.app.core.Item;

/** Buscador. Nunca devuelve contenido para adultos (lo garantiza el núcleo). */
public final class SearchActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Catalog c = App.get(this).repo.current();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0E131C);
        root.setPadding(40, 30, 40, 20);

        EditText box = new EditText(this);
        box.setHint("Escribe para buscar canales, películas o series");
        box.setTextColor(0xFFEEF1F6); box.setHintTextColor(0xFF7F8aa0);
        box.setTextSize(20); box.setSingleLine(true);
        root.addView(box);

        TextView empty = new TextView(this);
        empty.setTextColor(0xFFAAB4C5); empty.setTextSize(16);
        empty.setGravity(Gravity.CENTER); empty.setPadding(0, 40, 0, 0);
        root.addView(empty);

        RecyclerView grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, 4));
        grid.setPadding(0, 20, 0, 0);
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c2) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void afterTextChanged(Editable e) {
                String q = e.toString().trim();
                if (c == null || q.length() < 2) { grid.setAdapter(null); empty.setText(""); return; }
                List<Item> res = c.search(q, 120);
                empty.setText(res.isEmpty() ? "Nada que coincida con «" + q + "»" : "");
                grid.setAdapter(new Cards(res, SearchActivity.this::pick).onLong(SearchActivity.this::addFav));
            }
        });
        box.requestFocus();
    }

    private void addFav(Item it) {
        final tv.sofa.app.core.Favorites favs = App.get(this).store.favorites();
        final java.util.List<String> names = new java.util.ArrayList<>();
        for (tv.sofa.app.core.Favorites.Folder f : favs.folders) names.add(f.name);
        names.add("+ Nueva carpeta");
        new android.app.AlertDialog.Builder(this).setTitle("Guardar \u00ab" + it.name + "\u00bb en")
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == names.size() - 1) {
                        final android.widget.EditText in = new android.widget.EditText(this);
                        in.setHint("Nombre de la carpeta");
                        new android.app.AlertDialog.Builder(this).setTitle("Nueva carpeta").setView(in)
                                .setPositiveButton("Crear", (d2, w2) -> {
                                    String name = in.getText().toString().trim();
                                    if (name.isEmpty()) return;
                                    favs.add(favs.folder(name), it); App.get(this).store.saveFavorites(favs);
                                    android.widget.Toast.makeText(this, "Guardado en " + name, android.widget.Toast.LENGTH_SHORT).show();
                                }).setNegativeButton("Cancelar", null).show();
                        return;
                    }
                    favs.add(favs.folder(names.get(w)), it); App.get(this).store.saveFavorites(favs);
                    android.widget.Toast.makeText(this, "Guardado en " + names.get(w), android.widget.Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void pick(Item it) {
        if (it.kind == Item.Kind.MOVIE || it.kind == Item.Kind.SERIES) {
            startActivity(new Intent(this, DetailActivity.class)
                    .putExtra(DetailActivity.URL, it.url).putExtra(DetailActivity.TITLE, it.name)
                    .putExtra(DetailActivity.LOGO, it.logo).putExtra(DetailActivity.KIND, it.kind.name()));
        } else {
            startActivity(new Intent(this, PlayerActivity.class)
                    .putExtra(PlayerActivity.URL, it.url).putExtra(PlayerActivity.TITLE, it.name));
        }
    }
}
