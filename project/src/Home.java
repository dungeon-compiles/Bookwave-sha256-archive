package app.voxlo.voicebridge;

import static app.voxlo.voicebridge.Catalog.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public class Home extends Activity {
  int ink = 0xff152043,
      blue = 0xff263f9d,
      dim = 0xff566484,
      paper = 0xfff3f5fb,
      white = 0xffffffff,
      mint = 0xffb2f4dc;
  static final String voice = "de.ph1b.audiobook";
  int theme, hero = 0xff263f9d;
  static final String[] themes = {"Light", "Grey Dark", "AMOLED Black"};

  void applyPalette() {
    theme = p.getInt("theme", 0);
    if (theme == 0) return;
    setTheme(android.R.style.Theme_Material_NoActionBar);
    ink = 0xfff2f4ff;
    dim = 0xffbec5d6;
    blue = 0xffadc6ff;
    mint = 0xff18554b;
    paper = theme == 2 ? Color.BLACK : 0xff242629;
    white = theme == 2 ? Color.BLACK : 0xff32353a;
    hero = theme == 2 ? Color.BLACK : 0xff383e49;
  }

  final ExecutorService net = Executors.newFixedThreadPool(4);
  final Handler timer = new Handler(Looper.getMainLooper());
  final List<Book> results = new ArrayList<>();
  final Map<String, List<Book>> cache = new LinkedHashMap<>();
  final Map<String, Long> times = new HashMap<>();
  SharedPreferences p;
  LinearLayout root, body, nav, items;
  TextView hint, heading;
  EditText field;
  int page, gen, waiting;
  String query = "", errors = "", snapshot = "";
  Book pending;
  String[] labels = {"Discover", "Downloads", "Library", "Settings"};

  int dp(int x) {
    return Math.round(getResources().getDisplayMetrics().density * x);
  }

  void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  GradientDrawable pill(int c, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setCornerRadius(dp(r));
    g.setColor(c);
    if (theme == 2 && c == Color.BLACK) g.setStroke(dp(1), 0xff383b44);
    return g;
  }

  LinearLayout box(LinearLayout parent, boolean row) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(row ? 0 : 1);
    if (row) v.setGravity(Gravity.CENTER_VERTICAL);
    if (parent != null) parent.addView(v, new LinearLayout.LayoutParams(-1, -2));
    return v;
  }

  void flex(View v) {
    v.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
  }

  void space(LinearLayout l, int h) {
    l.addView(new Space(this), new LinearLayout.LayoutParams(1, dp(h)));
  }

  TextView txt(LinearLayout l, String s, int sz, int c, boolean bold) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextColor(c);
    t.setTextSize(sz);
    t.setLineSpacing(0, 1.08f);
    if (bold) t.setTypeface(Typeface.create("sans-serif-medium", 0));
    l.addView(t);
    return t;
  }

  TextView button(LinearLayout l, String s, int bg, int fg, Runnable fn) {
    TextView v = txt(l, s, 14, fg, true);
    v.setGravity(Gravity.CENTER);
    pad(v, 12, 9);
    v.setMinHeight(dp(46));
    v.setBackground(pill(bg, 14));
    v.setOnClickListener(x -> fn.run());
    v.setFocusable(true);
    return v;
  }

  LinearLayout card(LinearLayout l) {
    LinearLayout b = box(l, false);
    b.setBackground(pill(white, 18));
    pad(b, 16, 16);
    space(l, 10);
    return b;
  }

  void say(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  public void onCreate(Bundle b) {
    p = getSharedPreferences("vox", 0);
    applyPalette();
    super.onCreate(b);
    getWindow().setBackgroundDrawable(new ColorDrawable(paper));
    root = box(null, false);
    root.setBackgroundColor(paper);
    setContentView(root);
    getWindow().getDecorView().setSystemUiVisibility(theme == 0 ? 0x2000 | 0x10 : 0);
    getWindow().setStatusBarColor(paper);
    getWindow().setNavigationBarColor(white);
    if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
    if (Build.VERSION.SDK_INT >= 35)
      root.setOnApplyWindowInsetsListener(
          (v, i) -> {
            android.graphics.Insets z =
                i.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            v.setPadding(z.left, z.top, z.right, z.bottom);
            return i;
          });
    if (b != null) {
      query = b.getString("q", "");
      if (b.containsKey("url"))
        pending = new Book(b.getString("title"), b.getString("source"), b.getString("url"));
    }
    show(b == null ? (getIntent().getBooleanExtra("downloads", false) ? 1 : 0) : b.getInt("page"));
    if (Build.VERSION.SDK_INT >= 33 && !p.getBoolean("asked", false)) {
      p.edit().putBoolean("asked", true).apply();
      requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 8);
    }
  }

  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putInt("page", page);
    b.putString("q", query);
    if (pending != null) {
      b.putString("title", pending.title);
      b.putString("source", pending.source);
      b.putString("url", pending.url);
    }
  }

  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    show(1);
  }

  protected void onDestroy() {
    gen++;
    timer.removeCallbacksAndMessages(null);
    revision++;
    lookups.shutdownNow();
    net.shutdownNow();
    super.onDestroy();
  }

  void show(int n) {
    gen++;
    timer.removeCallbacksAndMessages(null);
    page = n;
    root.removeAllViews();
    LinearLayout top = box(root, true);
    pad(top, 18, 10);
    ImageView icon = new ImageView(this);
    icon.setImageResource(R.drawable.icon);
    top.addView(icon, dp(32), dp(32));
    TextView brand = txt(top, "  Bookwave", 21, ink, true);
    brand.setSingleLine();
    brand.setAutoSizeTextTypeUniformWithConfiguration(
        12, 21, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    flex(brand);
    button(top, "Open Voice  ↗", mint, ink, this::launch);
    ScrollView scroll = new ScrollView(this);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    body = box(null, false);
    scroll.addView(body);
    pad(body, 16, 9);
    nav = box(root, true);
    nav.setBackgroundColor(white);
    pad(nav, 4, 7);
    for (int i = 0; i < 4; i++) {
      int j = i;
      TextView v =
          button(nav, labels[i], i == n ? blue : white, i == n ? white : dim, () -> show(j));
      v.setTextSize(12);
      pad(v, 1, 8);
      flex(v);
    }
    if (n == 0) discover();
    else {
      txt(body, n == 2 ? "Saved for Voice" : labels[n], 28, ink, true);
      space(body, 15);
      if (n == 3) settings();
      else {
        if (n == 1) {
          LinearLayout controls = card(body);
          txt(controls, "Audiobook size", 18, ink, true);
          space(controls, 6);
          txt(
              controls,
              "For new Internet Archive and LibriVox downloads with multiple formats.",
              13,
              dim,
              false);
          space(controls, 8);
          LinearLayout chooseSize = box(controls, true);
          for (String mode : new String[] {"Smallest", "Ask me", "Largest"}) {
            boolean on = p.getString("mode", "Smallest").equals(mode);
            TextView option =
                button(
                    chooseSize,
                    mode,
                    on ? mint : white,
                    ink,
                    () -> {
                      p.edit().putString("mode", mode).apply();
                      show(1);
                    });
            pad(option, 1, 8);
            flex(option);
          }
          button(
              body,
              "+   Add a link",
              blue,
              white,
              () -> {
                show(0);
                link();
              });
          space(body, 12);
        } else {
          txt(
              body,
              "Completed downloads on this device. Manage your books and playback in Voice.",
              14,
              dim,
              false);
          space(body, 12);
        }
        items = box(body, false);
        snapshot = "";
        tick.run();
      }
    }
  }

  void external(String source) {
    net.execute(
        () -> {
          try {
            String m =
                source.startsWith("abb:")
                    ? publicMagnet(source.substring(4))
                    : Peers.normalize(source);
            runOnUiThread(
                () -> {
                  if (isDestroyed()) return;
                  try {
                    startActivity(
                        Intent.createChooser(
                            new Intent(Intent.ACTION_VIEW, Uri.parse(m)),
                            "Open magnet in a torrent app"));
                  } catch (Exception e) {
                    say("No torrent app available.");
                  }
                });
          } catch (Exception e) {
            runOnUiThread(() -> say("No public magnet found. Try a direct source."));
          }
        });
  }

  void web(String u) {
    try {
      startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
    } catch (Exception e) {
      say("No browser found.");
    }
  }

  void launch() {
    Intent i = getPackageManager().getLaunchIntentForPackage(voice);
    if (i != null) startActivity(i);
    else say("Voice was not found. Check that Voice is installed.");
  }

  void choose() {
    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(195), 42);
  }

  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != 42) return;
    if (result != RESULT_OK || data == null) {
      pending = null;
      return;
    }
    try {
      Uri u = data.getData();
      getContentResolver().takePersistableUriPermission(u, 3);
      String old = p.getString("tree", "");
      p.edit().putString("tree", u.toString()).apply();
      if (!old.isEmpty() && !old.equals(u.toString()))
        try {
          getContentResolver().releasePersistableUriPermission(Uri.parse(old), 3);
        } catch (Exception ignored) {
        }
      if (pending != null) {
        Book b = pending;
        pending = null;
        start(b);
      } else show(page);
    } catch (Exception e) {
      say("Choose a local folder with read and write access.");
    }
  }

  void settings() {
    LinearLayout a = card(body);
    txt(a, "Appearance", 19, ink, true);
    space(a, 8);
    for (int idx = 0; idx < themes.length; idx++) {
      final int current = idx;
      LinearLayout line = box(a, true);
      pad(line, 4, 5);
      line.setBackground(pill(theme == idx ? mint : white, 13));
      View preview = new View(this);
      GradientDrawable dot = pill(new int[] {0xfff3f5fb, 0xff34363a, 0xff000000}[idx], 15);
      dot.setStroke(dp(1), dim);
      preview.setBackground(dot);
      line.addView(preview, dp(24), dp(24));
      TextView name = txt(line, "   " + themes[idx], 16, ink, true);
      name.setMinHeight(dp(38));
      name.setGravity(Gravity.CENTER_VERTICAL);
      flex(name);
      if (theme == idx) txt(line, "✓  ", 19, ink, true);
      line.setOnClickListener(
          v -> {
            if (theme != current) {
              p.edit().putInt("theme", current).apply();
              recreate();
            }
          });
      space(a, 4);
    }
    a = card(body);
    txt(a, "Search sources", 19, ink, true);
    space(a, 8);
    txt(
        a,
        "Suggestions use local titles. When you select AudioAZ alone, it receives typed queries"
            + " after three characters. AudioAZ and AudioBookBay receive searches only when"
            + " enabled.",
        14,
        dim,
        false);
    for (int i = 0; i < names.length; i++) {
      if (i == 6) continue;
      final int k = i;
      Switch toggle = new Switch(this);
      toggle.setText(names[k]);
      toggle.setTextSize(15);
      toggle.setTextColor(ink);
      toggle.setMinHeight(dp(48));
      toggle.setChecked(enabled(k));
      toggle.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean("src" + k, on).apply());
      a.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
    }
    button(a, "Browse web directory  ↗", paper, blue, this::directory);
    a = card(body);
    txt(a, "Voice folder", 19, ink, true);
    space(a, 7);
    txt(
        a,
        "Pick the same local folder used by Voice. In Voice, set it to “Every folder is a book”.",
        15,
        dim,
        false);
    space(a, 14);
    String u = p.getString("tree", "");
    if (!u.isEmpty()) {
      txt(a, DocumentsContract.getTreeDocumentId(Uri.parse(u)), 14, blue, true);
      space(a, 12);
    }
    button(
        a,
        u.isEmpty() ? "Choose folder" : "Change folder",
        blue,
        white,
        () -> {
          if (Transfer.active.isEmpty()) choose();
          else say("Wait for the queue to finish first.");
        });
    a = card(body);
    txt(a, "Archive language", 18, ink, true);
    space(a, 10);
    String[] langs = {"All", "English", "Hindi", "Marathi"};
    LinearLayout row = box(a, true);
    for (String lang : langs) {
      boolean selected = p.getString("lang", "All").equals(lang);
      TextView t =
          button(
              row,
              lang,
              selected ? mint : white,
              ink,
              () -> {
                p.edit().putString("lang", lang).apply();
                show(3);
              });
      pad(t, 1, 8);
      t.setTextSize(13);
      flex(t);
    }
    a = card(body);
    Switch sw = new Switch(this);
    sw.setText("Search AudioBookBay");
    sw.setTextColor(ink);
    sw.setTextSize(16);
    sw.setChecked(p.getBoolean("abb", false));
    sw.setOnCheckedChangeListener((v, yes) -> p.edit().putBoolean("abb", yes).apply());
    a.addView(sw);
    space(a, 8);
    txt(
        a,
        "Optional public magnets only. Searches send your query to this site. Torrent downloads"
            + " share your IP address and can upload data to peers.",
        14,
        dim,
        false);
    a = card(body);
    txt(a, "More free audio", 18, ink, true);
    space(a, 6);
    txt(
        a,
        "Open a catalog, copy a direct HTTPS audio link, then use Add link in Discover.",
        14,
        dim,
        false);
    space(a, 8);
    button(
        a,
        "LearnOutLoud · Free  ↗",
        paper,
        blue,
        () -> web("https://www.learnoutloud.com/Free-Audiobooks"));
    space(a, 6);
    button(
        a,
        "Free Classic AudioBooks  ↗",
        paper,
        blue,
        () -> web("https://freeclassicaudiobooks.com/"));
    space(a, 6);
    button(a, "Lit2Go  ↗", paper, blue, () -> web("https://etc.usf.edu/lit2go/"));
    space(a, 6);
    button(
        a,
        "Project Gutenberg  ↗",
        paper,
        blue,
        () -> web("https://www.gutenberg.org/browse/categories/1"));
    a = card(body);
    txt(a, "Storage & privacy", 18, ink, true);
    space(a, 7);
    txt(
        a,
        "Only download audio you have permission to use. Your queue and links stay on this device."
            + " Allow room for both the temporary and final files.",
        14,
        dim,
        false);
    space(a, 12);
    button(
        a,
        "Clear completed history",
        paper,
        blue,
        () -> {
          for (String id : keys())
            if ("Saved for Voice".equals(p.getString("s" + id, ""))) forget(id);
          say("History cleared. Your audio files are unchanged.");
        });
    space(body, 6);
    txt(body, "Bookwave   /   1.3   ·   Independent build", 12, dim, false);
  }

  boolean enabled(int k) {
    return k == 6 ? p.getBoolean("abb", false) : p.getBoolean("src" + k, k != 9);
  }

  void directory() {
    String[] titles = new String[More.directory.length];
    for (int i = 0; i < titles.length; i++) titles[i] = More.directory[i][0] + "  ↗";
    new AlertDialog.Builder(this)
        .setTitle("Web directory · external sites")
        .setItems(
            titles,
            (d, i) -> {
              String u = More.directory[i][1];
              String t = field == null ? query : field.getText().toString().trim();
              if (i == 0 && !t.isEmpty()) u += "&q=" + Uri.encode(t);
              web(u);
            })
        .setNegativeButton("Close", null)
        .show();
  }

  void selectSource() {
    ArrayList<String> labels = new ArrayList<>();
    ArrayList<Integer> ids = new ArrayList<>();
    labels.add("All enabled sources");
    ids.add(-1);
    for (int k = 0; k < names.length; k++)
      if (enabled(k)) {
        labels.add(names[k]);
        ids.add(k);
      }
    labels.add("Search settings");
    ids.add(-2);
    new AlertDialog.Builder(this)
        .setTitle("Search in")
        .setItems(
            labels.toArray(new String[0]),
            (d, i) -> {
              int selected = ids.get(i);
              query = field.getText().toString().trim();
              if (selected == -2) {
                show(3);
                return;
              }
              p.edit().putInt("scope", selected).apply();
              show(0);
            })
        .show();
  }

  int scope() {
    int s = p.getInt("scope", -1);
    return s >= 0 && s < names.length && enabled(s) ? s : -1;
  }

  final ExecutorService lookups = Executors.newSingleThreadExecutor();
  volatile int revision;

  void autocomplete(LinearLayout panel) {
    final EditText box = field;
    box.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            final int screen = gen;
            if (box != field || page != 0 || !box.isFocused()) return;
            int rev = ++revision;
            String term = s.toString().trim();
            panel.removeAllViews();
            if (term.length() < 2 || screen != gen) return;
            timer.postDelayed(
                () -> {
                  if (screen != gen || rev != revision) return;
                  int selected = scope();
                  List<Integer> sources = new ArrayList<>();
                  for (int k : new int[] {0, 7, 8})
                    if (enabled(k) && (selected < 0 || selected == k)) sources.add(k);
                  if (!sources.isEmpty())
                    lookups.execute(
                        () -> {
                          if (rev != revision) return;
                          for (int k : sources)
                            try {
                              Suggest.load(
                                  k,
                                  getAssets()
                                      .open(k == 0 ? "lv.tsv" : k == 7 ? "ai.tsv" : "human.tsv"));
                            } catch (java.io.IOException ignored) {
                            }
                          if (rev != revision) return;
                          List<Suggest.Hit> hits = Suggest.suggest(term, sources);
                          runOnUiThread(
                              () -> {
                                if (screen != gen || rev != revision) return;
                                for (Suggest.Hit h : hits) suggestion(panel, h.book, h.k);
                              });
                        });
                  if (selected == 9 && term.length() >= 3)
                    timer.postDelayed(
                        () -> {
                          if (screen != gen || rev != revision) return;
                          net.execute(
                              () -> {
                                try {
                                  List<Book> results =
                                      More.audioAz(
                                          read(
                                              "https://audioaz.com/en/search?q=" + enc(term),
                                              null));
                                  runOnUiThread(
                                      () -> {
                                        if (screen == gen && rev == revision)
                                          for (int i = 0; i < Math.min(5, results.size()); i++)
                                            suggestion(panel, results.get(i), 9);
                                      });
                                } catch (Exception ignored) {
                                }
                              });
                        },
                        330);
                },
                170);
          }
        });
  }

  void suggestion(LinearLayout panel, Book b, int k) {
    LinearLayout tile = box(panel, false);
    tile.setBackground(pill(white, 12));
    pad(tile, 12, 8);
    TextView t = txt(tile, b.title, 15, ink, true);
    t.setMaxLines(2);
    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    TextView sub = txt(tile, b.source, 13, dim, false);
    sub.setMaxLines(2);
    sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
    space(panel, 3);
    tile.setOnClickListener(
        v -> {
          revision++;
          gen++;
          panel.removeAllViews();
          field.clearFocus();
          field.setText(b.title);
          field.setSelection(field.length());
          query = b.title;
          ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
              .hideSoftInputFromWindow(field.getWindowToken(), 0);
          field.clearFocus();
          results.clear();
          items.removeAllViews();
          heading.setText("Selected recording");
          errors = "";
          waiting = 1;
          append(Collections.singletonList(b), k);
          hint.setText("Tap Search to see more editions.");
          if (k == 9) importPage(b.url.substring(4), "");
        });
  }

  void importPage(String raw, String customTitle) {
    String page = AudioPage.page(raw);
    if (page == null) {
      say("Paste an AudioAZ audiobook page.");
      return;
    }
    AlertDialog progress =
        new AlertDialog.Builder(this)
            .setTitle("Checking AudioAZ chapters…")
            .setNegativeButton("Cancel", null)
            .show();
    net.execute(
        () -> {
          try {
            AudioPage found = AudioPage.resolve(page);
            runOnUiThread(
                () -> {
                  if (isDestroyed() || !progress.isShowing()) return;
                  progress.dismiss();
                  EditText title = new EditText(this);
                  title.setSingleLine();
                  title.setHint("Book title");
                  title.setText(
                      !customTitle.isEmpty()
                          ? customTitle
                          : found.title + (found.author.isEmpty() ? "" : " - " + found.author));
                  LinearLayout form = box(null, false);
                  pad(form, 20, 8);
                  txt(
                      form,
                      found.urls.size()
                          + " audio file"
                          + (found.urls.size() == 1 ? "" : "s")
                          + " · "
                          + Uri.parse(found.urls.get(0)).getHost(),
                      14,
                      dim,
                      false);
                  form.addView(title);
                  txt(
                      form,
                      "Save to your Voice folder only if you have permission to download this"
                          + " recording.",
                      14,
                      dim,
                      false);
                  new AlertDialog.Builder(this)
                      .setTitle("AudioAZ download")
                      .setView(form)
                      .setPositiveButton(
                          "Download",
                          (d, w) -> {
                            String name = title.getText().toString().trim();
                            if (name.isEmpty()) {
                              say("Enter a book title.");
                              return;
                            }
                            start(new Book(name, "AudioAZ", "az:" + page));
                          })
                      .setNegativeButton("Cancel", null)
                      .show();
                });
          } catch (Exception e) {
            runOnUiThread(
                () -> {
                  if (isDestroyed() || !progress.isShowing()) return;
                  progress.dismiss();
                  new AlertDialog.Builder(this)
                      .setTitle("AudioAZ download unavailable")
                      .setMessage(
                          "Bookwave could not verify a complete set of public audio files. Check"
                              + " the page or choose another recording.")
                      .setPositiveButton("Open page", (d, w) -> web(page))
                      .setNegativeButton("Close", null)
                      .show();
                });
          }
        });
  }

  void discover() {
    LinearLayout head = box(body, false);
    head.setBackground(pill(hero, 22));
    pad(head, 17, 17);
    txt(head, "Find an audiobook", 24, Color.WHITE, true);
    space(head, 13);
    LinearLayout row = box(head, true);
    row.setBackground(pill(white, 14));
    pad(row, 4, 4);
    field = new EditText(this);
    field.setSingleLine();
    field.setText(query);
    field.setHint("Title or author");
    field.setTextColor(ink);
    field.setHintTextColor(dim);
    field.setTextSize(16);
    field.setBackground(null);
    pad(field, 10, 6);
    row.addView(field);
    flex(field);
    field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    field.setOnEditorActionListener(
        (v, i, e) -> {
          find();
          return true;
        });
    button(row, "Search", mint, ink, this::find);
    LinearLayout suggestions = box(head, false);
    autocomplete(suggestions);
    space(head, 6);
    row = box(head, true);
    button(row, "+  Add link", hero, 0xffa4f6d9, this::link);
    button(
        row,
        "Explore",
        hero,
        Color.WHITE,
        () -> {
          field.setText("");
          find();
        });
    space(body, 14);
    int selected = scope();
    LinearLayout controls = box(body, true);
    flex(
        button(
            controls,
            selected < 0 ? "All sources  ▾" : names[selected] + "  ▾",
            white,
            blue,
            this::selectSource));
    button(controls, "Web directory  ↗", paper, blue, this::directory);
    space(body, 12);
    if (!p.contains("tree")) {
      button(body, "Choose your Voice folder  →", mint, ink, this::choose);
      space(body, 12);
    }
    heading = txt(body, query.isEmpty() ? "Explore audio" : "Search results", 21, ink, true);
    space(body, 5);
    hint = txt(body, "", 13, dim, false);
    space(body, 10);
    items = box(body, false);
    load();
  }

  void find() {
    query = field.getText().toString().trim();
    ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(field.getWindowToken(), 0);
    show(0);
  }

  void load() {
    final int ticket = gen;
    results.clear();
    errors = "";
    String lang = p.getString("lang", "All");
    final String filter =
        lang.equals("All")
            ? ""
            : lang.equals("English")
                ? "eng OR English"
                : lang.equals("Hindi") ? "hin OR Hindi" : "mar OR Marathi";
    final String term = query;
    ArrayList<Integer> selected = new ArrayList<>();
    for (int k = 0; k < names.length; k++) {
      if (!enabled(k) || (scope() != -1 && scope() != k)) continue;
      if (term.isEmpty() && (k == 6 || k == 9 || ((k == 7 || k == 8) && scope() < 0))) continue;
      selected.add(k);
    }
    waiting = selected.size();
    if (waiting == 0) {
      hint.setText(
          term.isEmpty()
              ? "Enter a title or enable sources in Settings."
              : "Enable a source in Settings.");
      return;
    }
    int count = waiting;
    hint.setText("Looking for recordings…");
    for (int i = 0; i < count; i++) {
      final int k = selected.get(i);
      String key = k + ":" + filter + ":" + term;
      if (cache.containsKey(key) && SystemClock.elapsedRealtime() - times.get(key) < 180000) {
        append(cache.get(key), k);
        continue;
      }
      net.execute(
          () -> {
            try {
              List<Book> list =
                  (k == 7 || k == 8)
                      ? More.offline(getAssets().open(k == 7 ? "ai.tsv" : "human.tsv"), k, term)
                      : k == 9
                          ? More.audioAz(read("https://audioaz.com/en/search?q=" + enc(term), null))
                          : search(k, term, filter);
              runOnUiThread(
                  () -> {
                    if (ticket != gen) return;
                    if (cache.size() > 32) {
                      cache.clear();
                      times.clear();
                    }
                    cache.put(key, list);
                    times.put(key, SystemClock.elapsedRealtime());
                    append(list, k);
                  });
            } catch (Exception e) {
              runOnUiThread(
                  () -> {
                    if (ticket == gen) {
                      errors += " " + names[k];
                      append(Collections.emptyList(), k);
                    }
                  });
            }
          });
    }
  }

  void append(List<Book> list, int k) {
    for (Book b : list) {
      boolean dupe = false;
      for (Book old : results)
        if (old.url.equals(b.url)) {
          dupe = true;
          break;
        }
      if (dupe) continue;
      results.add(b);
      LinearLayout a = card(items);
      txt(a, b.source, 12, blue, true);
      space(a, 5);
      txt(a, b.title, 18, ink, true);
      space(a, 12);
      LinearLayout row = box(a, true);
      if (b.url.startsWith("web:")) {
        if (AudioPage.page(b.url.substring(4)) != null)
          flex(button(row, "Download ↓", paper, blue, () -> importPage(b.url.substring(4), "")));
        else flex(txt(row, "Website", 13, dim, false));
        button(row, "Open  ↗", paper, blue, () -> web(b.url.substring(4)));
        continue;
      }
      flex(
          txt(
              row,
              k == 6
                  ? "Public magnet"
                  : k < 2 || k == 5 || k == 7
                      ? "Audio archive"
                      : b.source.equals("RSS audio") ? "Episode" : "Short fiction",
              13,
              dim,
              false));
      button(row, "Download  ↓", paper, blue, () -> confirm(b));
    }
    waiting--;
    hint.setText(
        (results.size() == 0 && waiting == 0 ? "No matches" : results.size() + " recordings")
            + (waiting > 0 ? "   ·   Searching…" : "")
            + (errors.isEmpty() ? "" : "\nUnavailable:" + errors));
  }

  void link() {
    LinearLayout form = box(null, false);
    pad(form, 20, 4);
    EditText url = new EditText(this), title = new EditText(this);
    url.setHint("AudioAZ page, HTTPS or magnet");
    title.setHint("Title (optional for AudioAZ)");
    form.addView(url);
    form.addView(title);
    txt(
        form,
        "Paste an AudioAZ audiobook page for automatic title and chapter detection. Direct audio,"
            + " ZIP, .torrent and magnet links also work. For a podcast or Audiobookshelf, paste an"
            + " HTTPS RSS feed and choose Browse RSS.",
        14,
        dim,
        false);
    new AlertDialog.Builder(this)
        .setTitle("Add a download")
        .setView(form)
        .setNeutralButton("Browse RSS", (dialog, which) -> browse(url.getText().toString().trim()))
        .setNegativeButton("Cancel", null)
        .setPositiveButton(
            "Next",
            (d, w) -> {
              String u = url.getText().toString().trim(), t = title.getText().toString().trim();
              if (AudioPage.page(u) != null) {
                importPage(u, t);
                return;
              }
              if (!u.startsWith("https://")) {
                try {
                  u = Peers.normalize(u);
                } catch (Exception ex) {
                  say("Enter HTTPS, a v1 magnet or its info hash.");
                  return;
                }
              }
              if (t.isEmpty() || !(u.startsWith("https://") || u.startsWith("magnet:?"))) {
                say("Enter a title and a secure link.");
                return;
              }
              confirm(new Book(t, "Your link", u));
            })
        .show();
  }

  void browse(String u) {
    if (!u.startsWith("https://")) {
      say("Enter an HTTPS feed address.");
      return;
    }
    final int request = ++gen;
    heading.setText("RSS episodes");
    hint.setText("Reading audio feed…");
    items.removeAllViews();
    results.clear();
    waiting = 1;
    errors = "";
    net.execute(
        () -> {
          try {
            List<Book> list = feed(read(u, null), "RSS audio", "");
            runOnUiThread(
                () -> {
                  if (gen == request) append(list, 2);
                });
          } catch (Exception e) {
            runOnUiThread(
                () -> {
                  if (gen == request) hint.setText("Feed unavailable. Check its address.");
                });
          }
        });
  }

  void confirm(Book b) {
    if (Transfer.active.contains(b.key())) {
      show(1);
      return;
    }
    if (b.url.startsWith("ia:") && p.getString("mode", "Smallest").equals("Ask me")) {
      String item = b.url.substring(3);
      AlertDialog loading =
          new AlertDialog.Builder(this)
              .setTitle("Checking file sizes…")
              .setNegativeButton("Cancel", null)
              .show();
      net.execute(
          () -> {
            try {
              List<Edition> choices =
                  formats(item, read("https://archive.org/metadata/" + item, null));
              if (choices.isEmpty()) throw new java.io.IOException();
              String[] labels = new String[choices.size()];
              for (int i = 0; i < labels.length; i++) {
                Edition e = choices.get(i);
                labels[i] =
                    (e.bytes > 0 ? Transfer.size(e.bytes) : "Size unknown")
                        + " · "
                        + e.label
                        + " · "
                        + e.size()
                        + " tracks";
              }
              runOnUiThread(
                  () -> {
                    if (isDestroyed() || !loading.isShowing()) return;
                    loading.dismiss();
                    new AlertDialog.Builder(this)
                        .setTitle("Choose download size")
                        .setItems(
                            labels,
                            (d, i) -> {
                              p.edit().putString("pick" + b.key(), choices.get(i).label).apply();
                              confirmSave(b);
                            })
                        .setNegativeButton("Cancel", null)
                        .show();
                  });
            } catch (Exception e) {
              runOnUiThread(
                  () -> {
                    if (!isDestroyed() && loading.isShowing()) {
                      loading.dismiss();
                      say("Could not get file sizes. Try another recording.");
                    }
                  });
            }
          });
      return;
    }
    if (b.url.startsWith("ia:")) p.edit().remove("pick" + b.key()).apply();
    confirmSave(b);
  }

  void confirmSave(Book b) {
    boolean peer =
        b.url.startsWith("magnet:")
            || b.url.startsWith("abb:")
            || extension(b.url).equals("torrent");
    new AlertDialog.Builder(this)
        .setTitle(b.title)
        .setMessage(
            (peer ? "Torrent peers can see your IP address and receive uploaded data. " : "")
                + "Only download audio you have permission to use. Save to your Voice folder?")
        .setPositiveButton("Download", (d, w) -> start(b))
        .setNegativeButton("Cancel", null)
        .show();
  }

  void start(Book b) {
    if (!p.contains("tree")) {
      pending = b;
      choose();
      return;
    }
    String id = b.key();
    if (Transfer.active.contains(id)) {
      show(1);
      return;
    }
    if ("Saved for Voice".equals(p.getString("s" + id, ""))) {
      say("Already saved. Check Voice.");
      return;
    }
    p.edit()
        .putString("t" + id, b.title)
        .putString("u" + id, b.url)
        .putString("s" + id, "Waiting")
        .putLong("d" + id, System.currentTimeMillis())
        .apply();
    startForegroundService(new Intent(this, Transfer.class).putExtra("id", id));
    show(1);
  }

  List<String> keys() {
    List<String> ids = new ArrayList<>();
    for (String k : p.getAll().keySet())
      if (k.startsWith("d") && k.length() == 37) ids.add(k.substring(1));
    ids.sort((a, b) -> Long.compare(p.getLong("d" + b, 0), p.getLong("d" + a, 0)));
    return ids;
  }

  void forget(String id) {
    p.edit()
        .remove("bytes" + id)
        .remove("pick" + id)
        .remove("t" + id)
        .remove("u" + id)
        .remove("d" + id)
        .remove("s" + id)
        .apply();
  }

  final Runnable tick =
      new Runnable() {
        public void run() {
          String now =
              p.getAll().toString() + Transfer.live.toString() + Transfer.active.toString();
          if (!now.equals(snapshot)) {
            snapshot = now;
            items.removeAllViews();
            for (String id : keys()) {
              String status = Transfer.live.getOrDefault(id, p.getString("s" + id, "Waiting"));
              boolean saved = status.equals("Saved for Voice");
              if (saved != (page == 2)) continue;
              String t = p.getString("t" + id, "");
              LinearLayout a = card(items);
              txt(a, t, 18, ink, true);
              long bytes = p.getLong("bytes" + id, 0);
              if (bytes > 0) txt(a, "Book size  ·  " + Transfer.size(bytes), 14, blue, true);
              space(a, 7);
              txt(
                  a,
                  status.equals("Waiting") ? "Waiting · tap Resume if interrupted" : status,
                  14,
                  dim,
                  false);
              space(a, 10);
              LinearLayout row = box(a, true);
              if (saved) {
                button(row, "Open Voice", mint, ink, Home.this::launch);
                continue;
              }
              String source = p.getString("u" + id, "");
              if (source.startsWith("abb:")
                  || source.startsWith("magnet:")
                  || extension(source).equals("torrent")) {
                if (!source.startsWith("https://"))
                  button(a, "Open magnet in another app  ↗", paper, blue, () -> external(source));
                button(
                    a,
                    "Find direct alternatives",
                    paper,
                    blue,
                    () -> {
                      p.edit().putInt("scope", -1).apply();
                      query = t.split(" - ", 2)[0];
                      show(0);
                    });
              }
              if (Transfer.active.contains(id)) {
                button(
                    row,
                    "Pause",
                    paper,
                    blue,
                    () -> {
                      Transfer.pause.add(id);
                      say("Pause requested");
                    });
                button(
                    row,
                    "Cancel",
                    white,
                    dim,
                    () -> {
                      Transfer.cancel.add(id);
                      say("Cancellation requested");
                    });
              } else {
                button(
                    row,
                    status.startsWith("Retry") || status.equals("Cancelled") ? "Retry" : "Resume",
                    mint,
                    ink,
                    () -> start(new Book(t, "", p.getString("u" + id, ""))));
                button(
                    row,
                    "Remove",
                    white,
                    dim,
                    () -> {
                      forget(id);
                      net.execute(() -> Transfer.clear(new java.io.File(getFilesDir(), id)));
                    });
              }
            }
            if (items.getChildCount() == 0)
              txt(
                  card(items),
                  page == 1
                      ? "Your queue is empty. Search for a book or add a direct link."
                      : "Your finished downloads will appear here.",
                  16,
                  dim,
                  false);
          }
          timer.postDelayed(this, 900);
        }
      };
}
