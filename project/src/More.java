package app.voxlo.voicebridge;

import static app.voxlo.voicebridge.Catalog.*;

import java.io.*;
import java.util.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

final class More {
  static String fold(String s) {
    return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .toLowerCase(Locale.ROOT)
        .replaceAll("\\p{M}|['’]", "")
        .replaceAll("[^\\p{L}\\p{N}]+", " ")
        .trim();
  }

  static final Map<Integer, List<String[]>> cache = new HashMap<>();

  static synchronized List<Book> offline(InputStream file, int k, String term) throws IOException {
    List<String[]> rows = cache.get(k);
    try (BufferedReader in = new BufferedReader(new InputStreamReader(file, "UTF-8"))) {
      if (rows == null) {
        rows = new ArrayList<>();
        String line;
        while ((line = in.readLine()) != null) {
          String[] parts = line.split("\t", -1);
          if (parts.length != 3) continue;
          rows.add(new String[] {parts[0], parts[1], parts[2], fold(parts[1] + " " + parts[2])});
        }
        cache.put(k, rows);
      }
    }
    String[] words = fold(term).split(" ");
    List<Book> books = new ArrayList<>();
    scan:
    for (String[] f : rows) {
      for (String word : words) if (!f[3].contains(word)) continue scan;
      String u = k == 7 ? "ia:" + f[0] : "web:https://www.gutenberg.org/ebooks/" + f[0];
      books.add(new Book(f[1], names[k] + " · " + f[2], u));
      if (books.size() == 24) break;
    }
    return books;
  }

  static List<Book> audioAz(String html) {
    List<Book> books = new ArrayList<>();
    Set<String> found = new HashSet<>();
    for (Element a : Jsoup.parse(html).select("a.card-row-title[href^=/en/audiobook/]")) {
      String link = a.attr("href");
      if (!link.startsWith("/en/audiobook/") || !found.add(link) || a.text().isEmpty()) continue;
      String author = a.parent().select(".card-row-sub").text();
      books.add(new Book(a.text(), "AudioAZ · " + author, "web:https://audioaz.com" + link));
      if (books.size() == 20) break;
    }
    return books;
  }

  static final String[][] directory = {
    {"Audiobook CSE", "https://cse.google.com/cse?cx=006516753008110874046:cwbbza56vhd"},
    {"LearnOutLoud · Free Audiobooks", "https://www.learnoutloud.com/Free-Audiobooks"},
    {"Book Radio", "https://bookradio.vercel.app/"},
    {"AudioAZ", "https://audioaz.com/"},
    {"Project Gutenberg · Human readers", "https://www.gutenberg.org/browse/categories/1"},
    {"Free Classic AudioBooks", "https://freeclassicaudiobooks.com/"},
    {"LibriVox", "https://librivox.org/"},
    {"Storynory", "https://www.storynory.com/podcast/"},
    {"Audiobooks and Poetry", "https://archive.org/details/audio_bookspoetry"},
    {"r/audiobooksonyoutube", "https://www.reddit.com/r/audiobooksonyoutube/"},
    {"Mobilism · Audiobooks", "https://forum.mobilism.org/viewforum.php?f=124"},
    {"Golden Audiobooks", "https://goldenaudiobooks.com/"},
    {"Audiobooks For Soul", "https://audiobooks4soul.com/"},
    {"LitGu.ru", "https://litgu.ru/"},
    {"NEPU Audiobooks", "https://nepu.io/ebooks"},
    {"FullLengthAudiobooks", "https://fulllengthaudiobooks.com/"},
    {"Mapple", "https://mapple.fun/audiobooks"},
    {"HotAudioBooks", "https://hotaudiobooks.com/"},
    {"BookAudiobook", "https://bookaudiobooks.com/"},
    {"CozyAudiobooks · Mature content", "https://cozyaudiobooks.com/category/"},
    {"Audiozaic", "https://audiozaic.com/"},
    {"FMHY · Audiobook directory", "https://fmhy.net/reading#audiobooks"}
  };
}
