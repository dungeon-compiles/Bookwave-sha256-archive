package app.voxlo.voicebridge;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import org.libtorrent4j.*;

final class Peers {
  static String hex(String value) throws IOException {
    if (value.matches("(?i)[0-9a-f]{40}")) return value.toLowerCase(Locale.ROOT);
    if (!value.matches("(?i)[a-z2-7]{32}"))
      throw new IOException("Use a v1 or hybrid magnet with a BTIH");
    StringBuilder result = new StringBuilder();
    int buffer = 0, n = 0;
    for (char c : value.toUpperCase(Locale.ROOT).toCharArray()) {
      buffer = (buffer << 5) | "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c);
      n += 5;
      while (n >= 4) {
        n -= 4;
        result.append(Character.forDigit((buffer >> n) & 15, 16));
      }
    }
    return result.toString();
  }

  static String normalize(String link) throws IOException {
    link = link.trim().replace("&amp;", "&");
    if (link.matches("(?i)([a-f0-9]{40}|[a-z2-7]{32})")) link = "magnet:?xt=urn:btih:" + link;
    if (!link.regionMatches(true, 0, "magnet:?", 0, 8)) throw new IOException("Invalid magnet");
    String hash = null;
    StringBuilder extra = new StringBuilder();
    for (String part : link.substring(8).split("&")) {
      int equals = part.indexOf('=');
      if (equals < 1) continue;
      String key = part.substring(0, equals).toLowerCase(Locale.ROOT),
          raw = part.substring(equals + 1);
      if (key.equals("xt")) {
        String token = URLDecoder.decode(raw, "UTF-8");
        if (token.regionMatches(true, 0, "urn:btih:", 0, 9)) hash = hex(token.substring(9));
      } else if (key.matches("tr|dn|ws|xs|x.pe"))
        extra.append("&").append(key).append("=").append(raw.replace(" ", "%20"));
    }
    if (hash == null) throw new IOException("Missing v1 hash. Use a .torrent file for v2.");
    return "magnet:?xt=urn:btih:" + hash + extra;
  }

  static Sha1Hash add(SessionManager session, String uri, File media) throws IOException {
    String m = normalize(uri);
    Sha1Hash h = Sha1Hash.parseHex(m.substring("magnet:?xt=urn:btih:".length()).split("&")[0]);
    session.download(m, media, new org.libtorrent4j.swig.torrent_flags_t());
    return h;
  }

  static void wake(TorrentHandle handle) {
    handle.unsetFlags(TorrentFlags.AUTO_MANAGED);
    handle.resume();
    handle.forceDHTAnnounce();
  }
}
