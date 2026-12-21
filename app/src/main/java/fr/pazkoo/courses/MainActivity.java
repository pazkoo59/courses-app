package fr.pazkoo.courses;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.HorizontalScrollView;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Liste de courses Home Assistant : voir, ajouter, cocher, supprimer. */
public class MainActivity extends Activity {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final int BG = Color.parseColor("#0E1320");
    private static final int CARD = Color.parseColor("#1A2338");
    private static final int GREEN = Color.parseColor("#2F4A8A");
    private static final int LIGHT = Color.parseColor("#8FA3D0");
    private static final int TEXT = Color.parseColor("#E8ECF4");
    private static final int MUTED = Color.parseColor("#7F8AA6");
    private static final int RED = Color.parseColor("#E5636E");

    private static class Item {
        String uid;
        String summary;
        boolean done;
    }

    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build();
    private final List<Item> items = new ArrayList<>();
    private SharedPreferences prefs;
    private LinearLayout listBox;
    private EditText input;
    private TextView status;
    private Button clearBtn;
    private HorizontalScrollView sugScroll;
    private LinearLayout sugBox;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("courses", MODE_PRIVATE);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs.getString("token", "").isEmpty() || prefs.getString("url", "").isEmpty()) {
            status.setText("Ouvre ⚙ pour renseigner Home Assistant.");
        } else {
            refresh();
        }
    }

    // ------------------------------------------------------------------ interface

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(16), dp(16), dp(12));

        // Titre + boutons
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Liste de courses");
        title.setTextColor(TEXT);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(iconButton("↻", v -> refresh()));
        head.addView(iconButton("⚙", v -> showSettings()));
        root.addView(head);

        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setTextSize(13);
        status.setPadding(0, dp(4), 0, dp(8));
        root.addView(status);

        // Saisie
        LinearLayout add = new LinearLayout(this);
        add.setOrientation(LinearLayout.HORIZONTAL);
        add.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(this);
        input.setHint("Ajouter un article…");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setOnEditorActionListener((v, actionId, e) -> {
            addItem();
            return true;
        });
        add.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        add.addView(iconButton("🎤", v -> listen()));
        Button addBtn = new Button(this);
        addBtn.setText("Ajouter");
        addBtn.setTextColor(TEXT);
        addBtn.setBackgroundColor(GREEN);
        addBtn.setOnClickListener(v -> addItem());
        add.addView(addBtn);
        root.addView(add);

        // Suggestions d'après tes habitudes, dès que tu tapes
        sugScroll = new HorizontalScrollView(this);
        sugScroll.setHorizontalScrollBarEnabled(false);
        sugScroll.setVisibility(View.GONE);
        sugBox = new LinearLayout(this);
        sugBox.setOrientation(LinearLayout.HORIZONTAL);
        sugScroll.addView(sugBox);
        LinearLayout.LayoutParams sgp = new LinearLayout.LayoutParams(-1, -2);
        sgp.topMargin = dp(6);
        root.addView(sugScroll, sgp);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b2, int c) {
                updateSuggestions(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        // Liste
        ScrollView scroll = new ScrollView(this);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listBox);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1f);
        sp.topMargin = dp(8);
        root.addView(scroll, sp);

        // Vider les articles cochés
        clearBtn = new Button(this);
        clearBtn.setText("Supprimer les articles cochés");
        clearBtn.setTextColor(TEXT);
        clearBtn.setBackgroundColor(CARD);
        clearBtn.setVisibility(View.GONE);
        clearBtn.setOnClickListener(v -> clearDone());
        root.addView(clearBtn);

        // Android 15 dessine sous les barres système : on laisse la place en haut et en bas
        final int pl = root.getPaddingLeft();
        final int pt = root.getPaddingTop();
        final int pr = root.getPaddingRight();
        final int pb = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int l, t, r, b;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = ins.getInsets(
                        android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.ime());
                l = i.left;
                t = i.top;
                r = i.right;
                b = i.bottom;
            } else {
                l = ins.getSystemWindowInsetLeft();
                t = ins.getSystemWindowInsetTop();
                r = ins.getSystemWindowInsetRight();
                b = ins.getSystemWindowInsetBottom();
            }
            v.setPadding(pl + l, pt + t, pr + r, pb + b);
            return ins;
        });

        setContentView(root);
        root.requestApplyInsets();
    }

    private TextView iconButton(String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(LIGHT);
        t.setTextSize(24);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(6), dp(14), dp(6));
        t.setOnClickListener(l);
        return t;
    }

    private void render() {
        listBox.removeAllViews();
        int open = 0;
        int done = 0;
        for (Item it : items) {
            if (it.done) done++;
            else open++;
        }
        // Articles à prendre d'abord, puis les cochés
        for (int pass = 0; pass < 2; pass++) {
            for (final Item it : items) {
                if (it.done != (pass == 1)) continue;
                listBox.addView(row(it));
            }
        }
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("La liste est vide.");
            empty.setTextColor(MUTED);
            empty.setPadding(0, dp(24), 0, 0);
            empty.setGravity(Gravity.CENTER);
            listBox.addView(empty);
        }
        status.setText(open + " à prendre" + (done > 0 ? " · " + done + " coché" + (done > 1 ? "s" : "") : ""));
        clearBtn.setVisibility(done > 0 ? View.VISIBLE : View.GONE);
    }

    private View row(final Item it) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundColor(CARD);
        r.setPadding(dp(8), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        r.setLayoutParams(lp);

        CheckBox cb = new CheckBox(this);
        cb.setChecked(it.done);
        cb.setText(it.summary);
        cb.setTextSize(17);
        cb.setTextColor(it.done ? MUTED : TEXT);
        if (it.done) cb.setPaintFlags(cb.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        cb.setOnClickListener(v -> toggle(it, cb.isChecked()));
        r.addView(cb, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView del = new TextView(this);
        del.setText("✕");
        del.setTextColor(RED);
        del.setTextSize(20);
        del.setGravity(Gravity.CENTER);
        del.setPadding(dp(14), dp(10), dp(14), dp(10));
        del.setOnClickListener(v -> removeItems(java.util.Collections.singletonList(it)));
        r.addView(del);
        return r;
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText url = field(box, "Adresse de Home Assistant", prefs.getString("url", ""), false);
        final EditText token = field(box, "Jeton d'accès longue durée", prefs.getString("token", ""), true);
        final EditText entity = field(box, "Liste (entité todo)", prefs.getString("entity", "todo.liste_dachats"), false);
        new AlertDialog.Builder(this)
                .setTitle("Réglages")
                .setView(box)
                .setPositiveButton("Enregistrer", (d, w) -> {
                    prefs.edit()
                            .putString("url", url.getText().toString().trim())
                            .putString("token", token.getText().toString().trim())
                            .putString("entity", entity.getText().toString().trim())
                            .apply();
                    refresh();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private EditText field(LinearLayout parent, String hint, String value, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setInputType(secret
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        parent.addView(e);
        return e;
    }

    // ------------------------------------------------------------------ actions

    // ---- ajout vocal : « lait, pain et beurre » ajoute trois articles

    private static final int REQ_VOICE = 42;

    private void listen() {
        android.content.Intent i = new android.content.Intent(
                android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Quels articles ?");
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) {
            status.setText("Reconnaissance vocale indisponible sur ce téléphone.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE || res != RESULT_OK || data == null) return;
        ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty()) return;
        for (String part : r.get(0).split(",|\\bet\\b|\\bplus\\b")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            // « 2 baguettes » : on garde tel quel, majuscule en tête
            addText(Character.toUpperCase(t.charAt(0)) + t.substring(1));
        }
    }

    // ---- habitudes : chaque article ajouté est mémorisé (avec son nombre d'ajouts)

    private JSONObject history() {
        try {
            return new JSONObject(prefs.getString("history", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private void learn(String text) {
        JSONObject h = history();
        try {
            h.put(text, h.optInt(text, 0) + 1);
            prefs.edit().putString("history", h.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void updateSuggestions(String typed) {
        sugBox.removeAllViews();
        final String q = typed.trim().toLowerCase();
        if (q.isEmpty()) {
            sugScroll.setVisibility(View.GONE);
            return;
        }
        JSONObject h = history();
        final List<String> names = new ArrayList<>();
        java.util.Iterator<String> keys = h.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String low = k.toLowerCase();
            if (!low.contains(q) || low.equals(q)) continue;
            boolean already = false;
            for (Item it : items) {
                if (!it.done && it.summary.equalsIgnoreCase(k)) already = true;
            }
            if (!already) names.add(k);
        }
        final JSONObject hh = h;
        java.util.Collections.sort(names, (a, b2) -> {
            boolean pa = a.toLowerCase().startsWith(q);
            boolean pb = b2.toLowerCase().startsWith(q);
            if (pa != pb) return pa ? -1 : 1;
            return hh.optInt(b2, 0) - hh.optInt(a, 0);
        });
        for (int i = 0; i < names.size() && i < 6; i++) {
            final String n = names.get(i);
            TextView chip = new TextView(this);
            chip.setText(n);
            chip.setTextColor(TEXT);
            chip.setTextSize(14);
            chip.setBackgroundColor(GREEN);
            chip.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = dp(8);
            chip.setLayoutParams(cp);
            chip.setOnClickListener(v -> addText(n));
            sugBox.addView(chip);
        }
        sugScroll.setVisibility(names.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void addItem() {
        addText(input.getText().toString().trim());
    }

    private void addText(final String text) {
        if (text.isEmpty()) return;
        learn(text);
        input.setText("");
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        JSONObject body = new JSONObject();
        try {
            body.put("entity_id", entity());
            body.put("item", text);
        } catch (Exception ignored) {
        }
        call("add_item", body, false, json -> refresh());
    }

    private void toggle(Item it, boolean checked) {
        it.done = checked;
        render();
        JSONObject body = new JSONObject();
        try {
            body.put("entity_id", entity());
            body.put("item", it.uid);
            body.put("status", checked ? "completed" : "needs_action");
        } catch (Exception ignored) {
        }
        call("update_item", body, false, json -> refresh());
    }

    private void removeItems(List<Item> toRemove) {
        if (toRemove.isEmpty()) return;
        JSONArray uids = new JSONArray();
        for (Item it : toRemove) uids.put(it.uid);
        items.removeAll(toRemove);
        render();
        JSONObject body = new JSONObject();
        try {
            body.put("entity_id", entity());
            body.put("item", uids);
        } catch (Exception ignored) {
        }
        call("remove_item", body, false, json -> refresh());
    }

    private void clearDone() {
        List<Item> done = new ArrayList<>();
        for (Item it : items) if (it.done) done.add(it);
        removeItems(done);
    }

    private void refresh() {
        if (prefs.getString("token", "").isEmpty() || prefs.getString("url", "").isEmpty()) return;
        JSONObject body = new JSONObject();
        try {
            body.put("entity_id", entity());
        } catch (Exception ignored) {
        }
        call("get_items", body, true, json -> {
            try {
                JSONArray arr = json.getJSONObject("service_response")
                        .getJSONObject(entity()).getJSONArray("items");
                items.clear();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    Item it = new Item();
                    it.uid = o.optString("uid");
                    it.summary = o.optString("summary");
                    it.done = "completed".equals(o.optString("status"));
                    items.add(it);
                }
                JSONObject h = history();
                boolean changed = false;
                for (Item it : items) {
                    if (!h.has(it.summary)) {
                        h.put(it.summary, 1);
                        changed = true;
                    }
                }
                if (changed) prefs.edit().putString("history", h.toString()).apply();
                render();
            } catch (Exception e) {
                status.setText("Réponse inattendue de Home Assistant.");
            }
        });
    }

    // ------------------------------------------------------------------ réseau

    private interface Ok {
        void run(JSONObject json);
    }

    private String entity() {
        String e = prefs.getString("entity", "todo.liste_dachats").trim();
        return e.isEmpty() ? "todo.liste_dachats" : e;
    }

    private String baseUrl() {
        String u = prefs.getString("url", "").trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        return u;
    }

    private void call(String service, JSONObject body, boolean withResponse, final Ok ok) {
        String url = baseUrl() + "/api/services/todo/" + service + (withResponse ? "?return_response" : "");
        Request req;
        try {
            req = new Request.Builder().url(url)
                    .header("Authorization", "Bearer " + prefs.getString("token", ""))
                    .post(RequestBody.create(body.toString(), JSON)).build();
        } catch (Exception e) {
            status.setText("Adresse invalide : vérifie les réglages ⚙.");
            return;
        }
        http.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                runOnUiThread(() -> status.setText("Home Assistant injoignable."));
            }

            @Override
            public void onResponse(Call call, Response resp) throws IOException {
                final int code = resp.code();
                final String txt = resp.body() != null ? resp.body().string() : "";
                runOnUiThread(() -> {
                    if (code == 401) {
                        status.setText("Jeton refusé : vérifie les réglages ⚙.");
                    } else if (code >= 400) {
                        status.setText("Erreur " + code + " (liste ou adresse incorrecte ?).");
                    } else {
                        try {
                            ok.run(txt.trim().startsWith("{") ? new JSONObject(txt) : new JSONObject());
                        } catch (Exception e) {
                            status.setText("Réponse inattendue de Home Assistant.");
                        }
                    }
                });
            }
        });
    }
}
