package app.voxlo.voicebridge;

import static app.voxlo.voicebridge.Catalog.*;

import java.io.*;
import java.util.*;

final class Suggest {
  static final class Hit {
    final Book book;
    final String author;
    final int k;
    final int score;

    Hit(Book b, String a, int k, int s) {
      book = b;
      author = a;
      this.k = k;
      score = s;
    }
  }

  static final Map<Integer, List<String[]>> rows = new HashMap<>();

  static synchronized void load(int k, InputStream file) throws IOException {
    try (BufferedReader r = new BufferedReader(new InputStreamReader(file, "UTF-8"))) {
      if (rows.containsKey(k)) return;
      List<String[]> data = new ArrayList<>();
      String line;
      while ((line = r.readLine()) != null) {
        String[] f = line.split("\t", -1);
        if (f.length < 3) continue;
        if (f.length == 3) f = new String[] {f[0], f[1], f[2], More.fold(f[1]), More.fold(f[2])};
        data.add(f);
      }
      rows.put(k, data);
    }
  }

  static synchronized List<Hit> suggest(String term, List<Integer> sources) {
    String q = More.fold(term);
    String[] words = q.split(" ");
    List<Hit> best = new ArrayList<>();
    if (q.length() < 2) return best;
    for (int k : sources) {
      List<String[]> list = rows.get(k);
      if (list == null) continue;
      next:
      for (String[] f : list) {
        for (String w : words) if (!f[3].contains(w) && !f[4].contains(w)) continue next;
        int score =
            (f[3].equals(q)
                        ? 0
                        : f[3].startsWith(q)
                            ? 1
                            : f[4].startsWith(q) ? 2 : f[3].contains(q) ? 3 : 4)
                    * 1000
                + f[1].length()
                + (k == 0 ? 0 : 15);
        if (best.size() == 6 && best.get(5).score <= score) continue;
        String source = names[k] + (f[2].isEmpty() ? "" : " · " + f[2]);
        Book b =
            new Book(
                f[1], source, (k == 8 ? "web:https://www.gutenberg.org/ebooks/" : "ia:") + f[0]);
        best.add(new Hit(b, f[2], k, score));
        best.sort(Comparator.comparingInt(h -> h.score));
        if (best.size() > 6) best.remove(6);
      }
    }
    return best;
  }
}
