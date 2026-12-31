package app.voxlo.voicebridge;

import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;

final class AudioPage {
  final String title, author;
  final List<String> urls;

  AudioPage(String title, String author, List<String> urls) {
    this.title = title;
    this.author = author;
    this.urls = urls;
  }

  static String page(String value) {
    try {
      URI uri = new URI(value.trim());
      if (!"https".equalsIgnoreCase(uri.getScheme())
          || uri.getUserInfo() != null
          || uri.getPort() != -1
          || !("audioaz.com".equalsIgnoreCase(uri.getHost())
              || "www.audioaz.com".equalsIgnoreCase(uri.getHost()))) return null;
      String path = uri.getRawPath().replaceFirst("/+$", "");
      if (!path.matches("/(?:[a-zA-Z-]{2,10}/)?audiobook/[a-zA-Z0-9_%.-]+")
          || path.endsWith("/.")
          || path.endsWith("/..")) return null;
      return "https://audioaz.com" + path;
    } catch (Exception e) {
      return null;
    }
  }

  static String audio(String url) throws IOException {
    try {
      URI u = new URI(url);
      String host = u.getHost().toLowerCase(Locale.ROOT);
      if ("https".equalsIgnoreCase(u.getScheme())
          && u.getUserInfo() == null
          && u.getPort() == -1
          && (host.equals("archive.org")
              || host.endsWith(".archive.org")
              || host.equals("api.spreaker.com")
              || host.endsWith(".libsyn.com")
              || host.equals("librivox.org")
              || host.endsWith(".librivox.org")
              || host.equals("freeclassicaudiobooks.com")
              || host.equals("www.freeclassicaudiobooks.com"))
          && Catalog.extension(url).matches("mp3|m4b|m4a|ogg|opus|aac|flac|wav")) return url;
    } catch (Exception ignored) {
    }
    throw new IOException("This edition has no supported public download for every chapter.");
  }

  static AudioPage resolve(String input) throws Exception {
    String u = page(input);
    if (u == null) throw new IOException("Use an AudioAZ audiobook page.");
    return parse(Catalog.read(u, null));
  }

  static AudioPage parse(String html) throws Exception {
    Document d = Jsoup.parse(html);
    String title =
        d.select("h1").first() == null
            ? ""
            : d.select("h1")
                .first()
                .ownText()
                .replaceFirst("(?i)\\s*-\\s*free audiobook$", "")
                .trim();
    String author = d.select("a[href*=/author/]").eachText().stream().findFirst().orElse("");
    StringBuilder payload = new StringBuilder();
    for (Element s : d.select("script")) {
      String text = s.data();
      String marker = "self.__next_f.push([1,";
      int pos = text.indexOf(marker);
      if (pos >= 0)
        try {
          Object decoded = new JSONTokener(text.substring(pos + marker.length())).nextValue();
          if (decoded instanceof String) payload.append(decoded);
        } catch (JSONException ignored) {
        }
      else if (text.contains("\"tracks\"")) payload.append(text);
    }
    String text = payload.toString();
    int start = 0;
    while ((start = text.indexOf("\"tracks\":[", start)) != -1) {
      start += 9;
      JSONArray list;
      try {
        list = new JSONArray(new JSONTokener(text.substring(start)));
      } catch (JSONException e) {
        continue;
      }
      if (list.length() == 0
          || list.optJSONObject(0) == null
          || !list.getJSONObject(0).has("audio_url")) continue;
      TreeMap<Integer, String> tracks = new TreeMap<>();
      for (int i = 0; i < list.length(); i++) {
        JSONObject row = list.getJSONObject(i);
        if (tracks.put(row.optInt("order", i + 1), audio(row.optString("audio_url"))) != null)
          throw new IOException("Ambiguous chapter order.");
      }
      if (tracks.lastKey() - tracks.firstKey() + 1 != tracks.size())
        throw new IOException("Missing chapters in this edition.");
      return new AudioPage(title, author, new ArrayList<>(tracks.values()));
    }
    throw new IOException(
        "No complete public MP3 or audiobook download found. Try another edition.");
  }
}
