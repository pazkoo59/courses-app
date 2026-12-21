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
    private static final String[] SORTS = {"Par rayon", "Récents d'abord", "Anciens d'abord", "A → Z"};
    private int sortMode;
    private TextView sortBtn;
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
        checkUpdate();
    }

    // ---- mise à jour de l'appli : compare avec la dernière release GitHub

    private static final String REPO = "pazkoo59/courses-app";
    private boolean updateAsked;

    private int buildOf(String v) {
        try {
            return Integer.parseInt(v.substring(v.lastIndexOf('.') + 1).replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    private void checkUpdate() {
        if (updateAsked) return;
        Request req = new Request.Builder()
                .url("https://api.github.com/repos/" + REPO + "/releases/tags/latest").build();
        http.newCall(req).enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException e) { }
            @Override public void onResponse(Call call, Response r) throws IOException {
                try {
                    JSONObject j = new JSONObject(r.body().string());
                    final String latest = j.optString("name", "");
                    String mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                    if (buildOf(latest) <= buildOf(mine)) return;
                    runOnUiThread(() -> askUpdate(latest));
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void askUpdate(String latest) {
        if (updateAsked || isFinishing()) return;
        updateAsked = true;
        new AlertDialog.Builder(this)
                .setTitle("Nouvelle version disponible")
                .setMessage(latest + "\n\nL'APK se télécharge, puis l'installation se lance toute seule : confirme-la. Tes réglages sont conservés.")
                .setPositiveButton("Mettre à jour", (d, w) -> {
                    try {
                        android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                        android.app.DownloadManager.Request q = new android.app.DownloadManager.Request(
                                android.net.Uri.parse("https://github.com/" + REPO + "/releases/download/latest/Courses.apk"));
                        q.setTitle("Courses – mise à jour");
                        q.setMimeType("application/vnd.android.package-archive");
                        q.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                        q.setDestinationInExternalFilesDir(this, null, "Courses.apk");
                        final long id = dm.enqueue(q);
                        status.setText("Téléchargement de la mise à jour…");
                        android.content.BroadcastReceiver done = new android.content.BroadcastReceiver() {
                            @Override public void onReceive(Context c, android.content.Intent i) {
                                if (i.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return;
                                try {
                                    unregisterReceiver(this);
                                } catch (Exception ignored) {
                                }
                                android.net.Uri apk = dm.getUriForDownloadedFile(id);
                                if (apk == null) {
                                    status.setText("Téléchargement échoué");
                                    return;
                                }
                                android.content.Intent inst = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                                inst.setDataAndType(apk, "application/vnd.android.package-archive");
                                inst.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(inst);
                            }
                        };
                        android.content.IntentFilter f = new android.content.IntentFilter(
                                android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE);
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            registerReceiver(done, f, Context.RECEIVER_EXPORTED);
                        } else {
                            registerReceiver(done, f);
                        }
                    } catch (Exception e) {
                        startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://github.com/" + REPO + "/releases/latest")));
                    }
                })
                .setNegativeButton("Plus tard", null)
                .show();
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
        head.addView(iconButton("📤", v -> exportList()));
        head.addView(iconButton("💡", v -> showHabits()));
        head.addView(iconButton("↻", v -> refresh()));
        head.addView(iconButton("⚙", v -> showSettings()));
        root.addView(head);

        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setTextSize(13);
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(0, dp(4), 0, dp(8));
        statusRow.addView(status, new LinearLayout.LayoutParams(0, -2, 1f));
        sortMode = prefs.getInt("sort", 0);
        sortBtn = new TextView(this);
        sortBtn.setTextColor(LIGHT);
        sortBtn.setTextSize(14);
        sortBtn.setBackgroundColor(CARD);
        sortBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        sortBtn.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % SORTS.length;
            prefs.edit().putInt("sort", sortMode).apply();
            render();
        });
        statusRow.addView(sortBtn);
        root.addView(statusRow);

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
        sortBtn.setText("Tri : " + SORTS[sortMode] + " ▾");
        renderSorted();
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

    // ---- tri : rayon (viande, épicerie…), ordre d'ajout (l'ordre de la liste Home Assistant), A-Z

    private static final String[] CATS = {"Viande et poisson", "Fruits et légumes", "Crèmerie et œufs",
            "Boulangerie", "Épicerie", "Boissons", "Maison et hygiène", "Autres"};

    // Chaque rayon : mots-clés (un mot entier, avec s/x final accepté ; « * » = début de mot).
    // L'ordre des tests compte : « sauce tomate » doit tomber en épicerie avant « tomate ».
    private static final int[] CAT_ORDER = {6, 4, 5, 2, 3, 0, 1};
    private static final String[][] KEYS = {
            {"pintade", "poulet", "jambon", "chorizo", "saucisse*", "steak", "boeuf", "porc", "veau", "agneau",
                    "dinde", "canard", "lardon*", "bacon", "poisson", "saumon", "thon", "crevette", "cabillaud",
                    "merguez", "viande", "roti", "cote*", "escalope", "magret", "saint-jacques", "jacques", "coquille*"},
            {"pomme", "banane", "oignon", "ail", "echalote", "salade", "tomate", "champignon*", "morille*",
                    "carotte", "courgette", "citron", "orange", "raisin", "basilic", "persil", "poire", "fraise",
                    "poireau", "chou*", "haricot*", "aubergine", "poivron", "concombre", "avocat", "laitue",
                    "ciboulette", "legume*", "fruit*", "kiwi", "mandarine", "clementine", "ananas", "mangue"},
            {"lait", "creme", "beurre", "fromage", "gruyere", "comte", "emmental", "parmesan", "mozzarella",
                    "yaourt*", "oeuf", "margarine", "mascarpone", "chevre", "camembert", "raclette", "fromage*"},
            {"pain", "baguette", "brioche", "croissant*", "biscotte*", "tartine*"},
            {"riz", "tagliatelle*", "pate", "pates", "spaghetti", "sucre", "farine", "huile", "sauce", "ketchup",
                    "mayonnaise", "moutarde", "nutella", "cafe", "the", "curry", "sel", "poivre", "conserve*",
                    "chocolat", "confiture", "fond", "vinaigre", "cereale*", "biscuit*", "gateau*", "epice*",
                    "lentille*", "pois", "macedoine", "mais", "cornichon*", "flageolet*", "semoule", "chips", "bonbon*", "miel", "levure", "bouillon", "puree"},
            {"eau", "vin", "biere", "jus", "soda", "cristaline", "porto", "whisky", "rhum", "champagne",
                    "cidre", "limonade", "coca", "sirop", "perrier", "evian", "badoit", "cola", "alcool"},
            {"sopalin", "papier*", "sac", "lessive", "produit*", "eponge*", "savon", "dentifrice", "shampoing",
                    "shampooing", "mouchoir*", "essuie-tout", "javel", "nettoyant", "deodorant", "adoucissant",
                    "pile*", "ampoule*", "gel", "coton*", "rasoir*"}
    };

    private static String plain(String s) {
        String n = java.text.Normalizer.normalize(s.toLowerCase(), java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "").replace("œ", "oe");
    }

    private int category(String summary) {
        String[] words = plain(summary).split("[^a-z-]+");
        for (int k : CAT_ORDER) {
            for (String kw : KEYS[k]) {
                boolean prefix = kw.endsWith("*");
                String base = prefix ? kw.substring(0, kw.length() - 1) : kw;
                for (String w : words) {
                    if (w.isEmpty()) continue;
                    if (prefix ? w.startsWith(base) : (w.equals(base) || w.equals(base + "s") || w.equals(base + "x"))) {
                        return k;
                    }
                }
            }
        }
        return 7;
    }

    private TextView header(String label) {
        TextView h = new TextView(this);
        h.setText(label);
        h.setTextColor(LIGHT);
        h.setTextSize(14);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(dp(4), dp(14), 0, dp(2));
        return h;
    }

    /** Texte de la liste (articles à prendre), groupé par rayon, pour le partage. */
    private String listText() {
        StringBuilder sb = new StringBuilder("Liste de courses\n");
        List<List<Item>> groups = new ArrayList<>();
        for (int i = 0; i < CATS.length; i++) groups.add(new ArrayList<>());
        int n = 0;
        for (Item it : items) {
            if (it.done) continue;
            groups.get(category(it.summary)).add(it);
            n++;
        }
        if (n == 0) return sb.append("(vide)").toString();
        for (int i = 0; i < CATS.length; i++) {
            List<Item> g = groups.get(i);
            if (g.isEmpty()) continue;
            java.util.Collections.sort(g, (a, b) -> plain(a.summary).compareTo(plain(b.summary)));
            sb.append("\n").append(CATS[i]).append("\n");
            for (Item it : g) sb.append("☐ ").append(it.summary).append("\n");
        }
        return sb.toString().trim();
    }

    private void exportList() {
        android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(android.content.Intent.EXTRA_SUBJECT, "Liste de courses");
        send.putExtra(android.content.Intent.EXTRA_TEXT, listText());
        startActivity(android.content.Intent.createChooser(send, "Partager la liste"));
    }

    private void renderSorted() {
        List<Item> open = new ArrayList<>();
        List<Item> done = new ArrayList<>();
        for (Item it : items) (it.done ? done : open).add(it);

        if (sortMode == 0) {
            // Par rayon : A→Z dans chaque rayon
            List<List<Item>> groups = new ArrayList<>();
            for (int i = 0; i < CATS.length; i++) groups.add(new ArrayList<>());
            for (Item it : open) groups.get(category(it.summary)).add(it);
            for (int i = 0; i < CATS.length; i++) {
                List<Item> g = groups.get(i);
                if (g.isEmpty()) continue;
                java.util.Collections.sort(g, (a, b) -> plain(a.summary).compareTo(plain(b.summary)));
                listBox.addView(header(CATS[i] + " (" + g.size() + ")"));
                for (Item it : g) listBox.addView(row(it));
            }
        } else {
            if (sortMode == 1) java.util.Collections.reverse(open);
            if (sortMode == 3) {
                java.util.Collections.sort(open, (a, b) -> plain(a.summary).compareTo(plain(b.summary)));
            }
            for (Item it : open) listBox.addView(row(it));
        }
        if (!done.isEmpty()) {
            listBox.addView(header("Cochés (" + done.size() + ")"));
            for (Item it : done) listBox.addView(row(it));
        }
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

    // ---- statistiques : date de chaque ajout, pour proposer ce qu'il est temps de racheter

    private static final long DAY = 24L * 3600 * 1000;

    private static String habitKey(String summary) {
        return plain(summary.replaceAll("\\(.*?\\)", "")).trim().replaceAll("\\s+", " ");
    }

    private static String habitName(String summary) {
        String n = summary.replaceAll("\\(.*?\\)", "").trim();
        return n.isEmpty() ? summary : n;
    }

    private JSONObject habits() {
        try {
            return new JSONObject(prefs.getString("habits", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** Mémorise un ajout (date et heure) ; un même article ajouté deux fois en moins d'une heure compte une fois. */
    private void recordAdd(String summary, long when) {
        String key = habitKey(summary);
        if (key.isEmpty()) return;
        JSONObject h = habits();
        try {
            JSONObject e = h.optJSONObject(key);
            if (e == null) {
                e = new JSONObject();
                e.put("n", habitName(summary));
                e.put("t", new JSONArray());
            }
            JSONArray t = e.getJSONArray("t");
            long last = t.length() > 0 ? t.getLong(t.length() - 1) : 0;
            if (when - last < 3600L * 1000) return;
            t.put(when);
            while (t.length() > 30) t.remove(0);
            e.put("n", habitName(summary));
            h.put(key, e);
            prefs.edit().putString("habits", h.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void showHabits() {
        final long now = System.currentTimeMillis();
        JSONObject h = habits();
        final List<String> names = new ArrayList<>();
        final List<Double> score = new ArrayList<>();
        final List<String> info = new ArrayList<>();
        java.util.Iterator<String> keys = h.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject e = h.optJSONObject(key);
            if (e == null) continue;
            JSONArray t = e.optJSONArray("t");
            if (t == null || t.length() < 2) continue;
            long first = t.optLong(0);
            long last = t.optLong(t.length() - 1);
            double avg = Math.max(1.0, (double) (last - first) / (t.length() - 1) / DAY);
            double since = (double) (now - last) / DAY;
            if (since < 0.75 * avg) continue;
            boolean already = false;
            for (Item it : items) {
                if (!it.done && habitKey(it.summary).equals(key)) already = true;
            }
            if (already) continue;
            names.add(e.optString("n", key));
            score.add(since / avg);
            info.add("tous les " + Math.round(avg) + " j · dernier ajout il y a " + Math.round(since) + " j");
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) order.add(i);
        java.util.Collections.sort(order, (a, b) -> Double.compare(score.get(b), score.get(a)));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        final List<CheckBox> boxes = new ArrayList<>();
        final List<String> chosen = new ArrayList<>();
        for (int i = 0; i < order.size() && i < 20; i++) {
            int idx = order.get(i);
            CheckBox cb = new CheckBox(this);
            cb.setText(names.get(idx) + "\n" + info.get(idx));
            cb.setChecked(true);
            box.addView(cb);
            boxes.add(cb);
            chosen.add(names.get(idx));
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Il est peut-être temps de racheter");
        if (boxes.isEmpty()) {
            b.setMessage("Pas encore assez d'historique : l'appli note la date de chaque ajout et "
                    + "proposera ici les articles que tu rachètes régulièrement, dès qu'ils reviennent à échéance.")
                    .setPositiveButton("OK", null);
        } else {
            ScrollView sv = new ScrollView(this);
            sv.addView(box);
            b.setView(sv).setPositiveButton("Ajouter la sélection", (d, w) -> {
                for (int i = 0; i < boxes.size(); i++) {
                    if (boxes.get(i).isChecked()) addText(chosen.get(i));
                }
            }).setNegativeButton("Fermer", null);
        }
        b.show();
    }

    private void learn(String text) {
        recordAdd(text, System.currentTimeMillis());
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

    // ---- correction automatique des accents et de l'orthographe courante

    private static final String[][] FIX = {
            {"cafe", "café"}, {"oeuf", "œuf"}, {"boeuf", "bœuf"}, {"coeur", "cœur"}, {"creme", "crème"},
            {"echalote", "échalote"}, {"gruyere", "gruyère"}, {"fraiche", "fraîche"}, {"epaisse", "épaisse"},
            {"legume", "légume"}, {"the", "thé"}, {"biere", "bière"}, {"pates", "pâtes"}, {"cereale", "céréale"},
            {"rape", "râpé"}, {"rapee", "râpée"}, {"hygienique", "hygiénique"}, {"macedoine", "macédoine"},
            {"clementine", "clémentine"}, {"mais", "maïs"}, {"epice", "épice"}, {"eponge", "éponge"},
            {"deodorant", "déodorant"}, {"gateau", "gâteau"}, {"puree", "purée"}, {"specialite", "spécialité"},
            {"poiree", "poirée"}, {"edulcorant", "édulcorant"}, {"entrecote", "entrecôte"}, {"cote", "côte"},
            {"tomate pelee", "tomate pelée"}, {"pelee", "pelée"}, {"ecrase", "écrasé"}, {"emince", "émincé"},
            {"fume", "fumé"}, {"fumee", "fumée"}, {"sucre", "sucre"}, {"cafeine", "caféine"},
            {"yaourt", "yaourt"}, {"pomme de terre", "pomme de terre"}, {"fenouil", "fenouil"}
    };

    private static String fixWord(String w) {
        String lower = w.toLowerCase();
        String fixed = null;
        for (String[] f : FIX) {
            if (f[0].equals(lower)) fixed = f[1];
        }
        if (fixed == null && lower.length() > 3 && (lower.endsWith("s") || lower.endsWith("x"))) {
            String base = lower.substring(0, lower.length() - 1);
            for (String[] f : FIX) {
                if (f[0].equals(base)) fixed = f[1] + lower.charAt(lower.length() - 1);
            }
        }
        if (fixed == null) return w;
        if (Character.isUpperCase(w.charAt(0))) fixed = fixed.substring(0, 1).toUpperCase() + fixed.substring(1);
        return fixed;
    }

    static String fixSpelling(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\p{L}+").matcher(text);
        StringBuffer sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(fixWord(m.group())));
        m.appendTail(sb);
        return sb.toString();
    }

    private void addText(String raw) {
        final String text = fixSpelling(raw.trim());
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
                // Articles ajoutés ailleurs (Alexa, Home Assistant) : on note la 1re fois qu'on les voit
                for (Item it : items) {
                    if (!it.done && !habits().has(habitKey(it.summary))) {
                        recordAdd(it.summary, System.currentTimeMillis());
                    }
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
