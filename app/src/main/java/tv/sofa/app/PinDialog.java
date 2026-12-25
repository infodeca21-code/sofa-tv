package tv.sofa.app;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import tv.sofa.app.core.Pin;

/** Pide el PIN para entrar en Adultos, o crea uno la primera vez. */
final class PinDialog {
    interface Ok { void run(); }

    static void unlock(Context ctx, Store store, Ok ok) {
        if (!store.hasPin()) { set(ctx, store, ok); return; }
        ask(ctx, ctx.getString(R.string.pin_enter), pin -> {
            if (Pin.check(pin, store.pinHash())) ok.run();
            else Toast.makeText(ctx, R.string.pin_wrong, Toast.LENGTH_SHORT).show();
        });
    }

    static void set(Context ctx, Store store, Ok ok) {
        ask(ctx, ctx.getString(R.string.pin_set), pin -> {
            if (pin.length() < 4) { Toast.makeText(ctx, "El PIN debe tener al menos 4 dígitos", Toast.LENGTH_SHORT).show(); return; }
            store.setPin(Pin.hash(pin));
            if (ok != null) ok.run();
        });
    }

    /** Cambiar PIN: primero el actual, luego el nuevo. */
    static void change(Context ctx, Store store) {
        if (!store.hasPin()) { set(ctx, store, null); return; }
        ask(ctx, "PIN actual", pin -> {
            if (!Pin.check(pin, store.pinHash())) { Toast.makeText(ctx, R.string.pin_wrong, Toast.LENGTH_SHORT).show(); return; }
            set(ctx, store, null);
        });
    }

    private interface Got { void run(String pin); }

    private static void ask(Context ctx, String title, Got got) {
        EditText in = new EditText(ctx);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(in)
                .setPositiveButton("Aceptar", (d, w) -> got.run(in.getText().toString().trim()))
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
