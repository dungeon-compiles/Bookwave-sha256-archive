package app.voxlo.voicebridge;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.parser.Parser;

final class Catalog {
  static class Book {
    String title, source, url;

    Book(String t, String s, String u) {
      title = t;
      source = s;
      url = u;
    }

    String key() {
      return UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8))
          .toString();
    }
  }

  static String clean(String s) {
    s =
        s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ")
            .replaceAll("\\s+", " ")
            .trim()
            .replaceAll("^[. ]+|[. ]+$", "");
    if (s.isEmpty()) s = "Audiobook";
    return s.substring(0, Math.min(72, s.length()));
  }

  static String enc(String s) throws Exception {
    return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
  }

  static HttpURLConnection open(String url, long offset, String body) throws Exception {
    URL u = new URL(url);
    for (int i = 0; i < 8; i++) {
      if (!"https".equals(u.getProtocol()) || u.getUserInfo() != null)
        throw new IOException("Only secure HTTPS links are supported");
      HttpURLConnection h = (HttpURLConnection) u.openConnection();
      h.setConnectTimeout(12000);
      h.setReadTimeout(25000);
      h.setInstanceFollowRedirects(false);
      h.setRequestProperty("User-Agent", "Bookwave/1.3 (Android)");
      h.setRequestProperty("Accept-Encoding", "identity");
      if (offset > 0) h.setRequestProperty("Range", "bytes=" + offset + "-");
      if (body != null) {
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream os = h.getOutputStream()) {
          os.write(body.getBytes("UTF-8"));
        }
      }
      int c = h.getResponseCode();
      if (c == 200 || c == 206) return h;
      String loc = h.getHeaderField("Location");
      h.disconnect();
      if (c >= 300 && c < 400 && loc != null) {
        u = new URL(u, loc);
        if (c != 307 && c != 308) body = null;
        continue;
      }
      throw new IOException("Server returned " + c);
    }
    throw new IOException("Too many redirects");
  }

  static String read(String url, String body) throws Exception {
    HttpURLConnection h = open(url, 0, body);
    try (InputStream in = h.getInputStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream()) {
      byte[] buf = new byte[16384];
      int n;
      while ((n = in.read(buf)) != -1) {
        b.write(buf, 0, n);
        if (b.size() > 8000000) throw new IOException("Catalog too large");
      }
      return b.toString("UTF-8");
    } finally {
      h.disconnect();
    }
  }

  static final String[] names = {
    "LibriVox",
    "Audiobooks and Poetry",
    "Escape Pod",
    "PodCastle",
    "Storynory",
    "Free Classic AudioBooks",
    "AudioBookBay",
    "Gutenberg · AI",
    "Gutenberg · Human",
    "AudioAZ"
  };

  static List<Book> search(int k, String q, String lang) throws Exception {
    String terms = q.replaceAll("[^\\p{L}\\p{N} ]", " ").trim().replaceAll("\\s+", " AND ");
    if (k < 2) {
      String filter =
          k == 0
              ? "collection:librivoxaudio"
              : "collection:audio_bookspoetry AND NOT collection:librivoxaudio";
      if (!terms.isEmpty()) filter += " AND (title:(" + terms + ") OR creator:(" + terms + "))";
      if (!lang.isEmpty()) filter += " AND language:(" + lang + ")";
      String url =
          "https://archive.org/advancedsearch.php?q="
              + enc(filter)
              + "&fl%5B%5D=identifier,title,creator&rows=24&output=json"
              + (terms.isEmpty() ? "&sort%5B%5D=publicdate%20desc" : "");
      return archive(read(url, null), k);
    }
    if (k < 4)
      return feed(
          read(k == 2 ? "https://escapepod.org/feed/" : "https://podcastle.org/feed/", null),
          names[k],
          q);
    if (k == 4) return feed(read("https://www.storynory.com/feeds/stories/", null), names[k], q);
    if (k == 5) return classics(q);
    ArrayList<Book> books = new ArrayList<>();
    if (q.isEmpty()) return books;
    String base = "https://audiobookbay.lu/";
    Document d = Jsoup.parse(read(base, "s=" + enc(q)), base);
    Set<String> seen = new HashSet<>();
    for (Element a : d.select("a[href*=/abss/]")) {
      String link = a.absUrl("href");
      if (!link.startsWith(base + "abss/") || a.text().length() < 4 || !seen.add(link)) continue;
      books.add(new Book(a.text(), "AudioBookBay · P2P", "abb:" + link));
      if (books.size() == 20) break;
    }
    return books;
  }

  static List<Book> archive(String json, int k) throws Exception {
    List<Book> list = new ArrayList<>();
    JSONArray a = new JSONObject(json).getJSONObject("response").getJSONArray("docs");
    for (int i = 0; i < a.length(); i++) {
      JSONObject o = a.getJSONObject(i);
      String id = o.optString("identifier");
      if (!id.matches("[\\w.-]+")) continue;
      String author = o.optString("creator", "").replaceAll("[\\[\\]\"]", "");
      list.add(
          new Book(
              o.optString("title", id),
              names[k] + (author.isEmpty() ? "" : "  ·  " + author),
              "ia:" + id));
    }
    return list;
  }

  static List<Book> feed(String xml, String source, String q) {
    List<Book> list = new ArrayList<>();
    for (Element e : Jsoup.parse(xml, "", Parser.xmlParser()).select("item")) {
      String title = e.select("title").text();
      String u = e.select("enclosure[url]").attr("url");
      if (u.startsWith("https://")
          && title.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))
        list.add(new Book(title, source, u));
    }
    return list;
  }

  static final String BASE = "https://freeclassicaudiobooks.com";
  static volatile List<Book> index;

  static synchronized List<Book> classics(String q) throws Exception {
    if (index == null) {
      ArrayList<Book> all = new ArrayList<>();
      for (String path : new String[] {"/", "/page2.htm", "/page3.htm"}) {
        try {
          all.addAll(classicIndex(read(BASE + path, null)));
        } catch (IOException e) {
          if (all.isEmpty()) throw e;
        }
      }
      if (all.isEmpty()) throw new IOException("Catalog unavailable");
      index = all;
    }
    List<Book> hits = new ArrayList<>();
    for (Book b : index)
      if (b.title.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))) hits.add(b);
    return hits;
  }

  static List<Book> classicIndex(String html) {
    List<Book> hits = new ArrayList<>();
    for (Element item : Jsoup.parse(html, BASE).select("li.book")) {
      String t = item.select(".book-title").text();
      for (Element a : item.select("a[href]")) {
        String u = a.absUrl("href");
        if (u.startsWith(BASE + "/audiobooks/") && u.endsWith("/mp3") && !t.isEmpty()) {
          hits.add(new Book(t, names[5], "free:" + u));
          break;
        }
      }
    }
    return hits;
  }

  static List<String> chapterLinks(String page, String html) throws Exception {
    Set<String> links = new LinkedHashSet<>();
    for (Element a : Jsoup.parse(html, page).select("a[href]")) {
      String u = a.absUrl("href").replace(" ", "%20");
      if (u.startsWith(page + "/") && extension(u).equals("mp3")) links.add(u);
    }
    if (links.isEmpty()) throw new IOException("No MP3 chapters found");
    return new ArrayList<>(links);
  }

  static String publicMagnet(String page) throws Exception {
    Document doc = Jsoup.parse(read(page, null));
    String m = doc.select("a[href^=magnet:]").attr("href");
    if (m.isEmpty()) {
      Matcher hit =
          Pattern.compile("(?i)info\\s*hash\\s*:?\\s*([0-9a-f]{40})\\b").matcher(doc.text());
      if (hit.find()) {
        m = Peers.normalize(hit.group(1));
        Matcher tr =
            Pattern.compile("(?i)(?:udp|https?)://[a-z0-9.-]+(?::[0-9]+)?/announce\\b")
                .matcher(doc.text());
        Set<String> found = new LinkedHashSet<>();
        while (tr.find() && found.size() < 8)
          if (found.add(tr.group())) m += "&tr=" + enc(tr.group());
      }
    }
    if (!m.startsWith("magnet:?")) throw new IOException("No public magnet. Try another source.");
    return m;
  }

  static class Edition extends ArrayList<String> {
    String label;
    long bytes;

    Edition(String n) {
      label = n;
    }
  }

  static List<Edition> formats(String id, String json) throws Exception {
    JSONArray arr = new JSONObject(json).getJSONArray("files");
    Map<String, Edition> groups = new LinkedHashMap<>();
    for (int i = 0; i < arr.length(); i++) {
      JSONObject o = arr.getJSONObject(i);
      String n = o.optString("name"), l = n.toLowerCase(Locale.ROOT);
      if (o.optBoolean("private") || !l.matches(".*\\.(mp3|m4b|m4a|ogg|flac)") || l.contains("../"))
        continue;
      String type = l.substring(l.lastIndexOf('.') + 1) + o.optString("format");
      Edition e =
          groups.computeIfAbsent(type, x -> new Edition(o.optString("format", extension(n))));
      e.add(n);
      long length = o.optLong("size", 0);
      e.bytes = e.bytes < 0 || length <= 0 ? -1 : e.bytes + length;
    }
    List<Edition> choices = new ArrayList<>(groups.values());
    choices.sort(Comparator.comparingInt(a -> rank(a.get(0))));
    List<Edition> result = new ArrayList<>();
    for (Edition files : choices) {
      if (files.size() > 1
          && rank(files.get(0)) == 0
          && choices.stream().anyMatch(a -> rank(a.get(0)) == 1)) continue;
      files.sort(Catalog::natural);
      Edition urls = new Edition(files.label);
      urls.bytes = files.bytes;
      for (String f : files)
        urls.add("https://archive.org/download/" + id + "/" + enc(f).replace("%2F", "/"));
      result.add(urls);
    }
    result.sort(Comparator.comparingLong(e -> e.bytes <= 0 ? Long.MAX_VALUE : e.bytes));
    return result;
  }

  static int rank(String f) {
    String s = f.toLowerCase(Locale.ROOT);
    return s.endsWith(".m4b") ? 0 : s.endsWith(".mp3") ? 1 : 2;
  }

  static int natural(String a, String b) {
    Matcher x = Pattern.compile("\\d+|\\D+").matcher(a), y = x.pattern().matcher(b);
    while (x.find() && y.find()) {
      String l = x.group(), r = y.group();
      int d = l.compareToIgnoreCase(r);
      if (l.matches("\\d+") && r.matches("\\d+"))
        d = new java.math.BigInteger(l).compareTo(new java.math.BigInteger(r));
      if (d != 0) return d;
    }
    return Integer.compare(a.length(), b.length());
  }

  static String extension(String u) {
    String name = u.split("[?#]", 2)[0].toLowerCase(Locale.ROOT);
    int i = name.lastIndexOf('.');
    String e = i < 0 ? "" : name.substring(i + 1);
    return e.matches("mp3|m4b|m4a|ogg|opus|flac|wav|aac|zip|torrent") ? e : "";
  }
}
