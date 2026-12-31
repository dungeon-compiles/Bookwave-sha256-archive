package app.voxlo.voicebridge;

import static android.provider.DocumentsContract.*;
import static app.voxlo.voicebridge.Catalog.*;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.util.zip.*;
import org.libtorrent4j.*;

public class Transfer extends Service {
  static final Set<String> active = ConcurrentHashMap.newKeySet(),
      pause = ConcurrentHashMap.newKeySet(),
      cancel = ConcurrentHashMap.newKeySet();
  static final Map<String, String> live = new ConcurrentHashMap<>();
  final ExecutorService queue = Executors.newSingleThreadExecutor();
  SharedPreferences prefs;
  NotificationManager nm;
  String id, title;
  File dir;
  long last;

  public IBinder onBind(Intent in) {
    return null;
  }

  public void onCreate() {
    super.onCreate();
    prefs = getSharedPreferences("vox", 0);
    nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(
        new NotificationChannel(
            "books", "Audiobook downloads", NotificationManager.IMPORTANCE_LOW));
  }

  Notification note(String name, String msg, boolean busy) {
    Intent i =
        new Intent(this, Home.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("downloads", true);
    return new Notification.Builder(this, "books")
        .setSmallIcon(R.drawable.note)
        .setContentTitle(name)
        .setContentText(msg)
        .setOngoing(busy)
        .setAutoCancel(!busy)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
        .build();
  }

  public int onStartCommand(Intent in, int flags, int start) {
    startForeground(7, note("Bookwave", "Preparing downloads", true));
    String key = in.getStringExtra("id");
    boolean fresh = active.add(key);
    if (fresh) {
      pause.remove(key);
      cancel.remove(key);
      live.put(key, "Queued");
    }
    queue.execute(
        () -> {
          if (fresh) runJob(key);
          stopSelfResult(start);
        });
    return START_NOT_STICKY;
  }

  public void onDestroy() {
    queue.shutdownNow();
    super.onDestroy();
  }

  public void onTimeout(int startId, int type) {
    pause.addAll(active);
    stopSelf();
  }

  void check() throws InterruptedIOException {
    if (cancel.contains(id) || pause.contains(id) || Thread.currentThread().isInterrupted())
      throw new InterruptedIOException("Paused");
  }

  synchronized void status(String s) throws IOException {
    check();
    live.put(id, s);
    long now = SystemClock.elapsedRealtime();
    if (now - last > 1000) {
      last = now;
      nm.notify(7, note(title, s, true));
    }
  }

  void runJob(String key) {
    id = key;
    title = prefs.getString("t" + id, "Audiobook");
    dir = new File(getFilesDir(), id);
    dir.mkdirs();
    String outcome = "Paused";
    boolean done = false;
    try {
      status("Checking Voice folder");
      String url = prefs.getString("u" + id, "");
      Uri tree = Uri.parse(prefs.getString("tree", "")),
          root = buildDocumentUriUsingTree(tree, getTreeDocumentId(tree));
      String name = clean(title);
      if (exists(root, name)) throw new IOException("This folder already exists. Check Voice.");
      File media = new File(dir, "media");
      media.mkdirs();
      if (url.startsWith("abb:")) url = publicMagnet(url.substring(4));
      if (url.startsWith("magnet:")) torrent(url, null, media);
      else if (extension(url).equals("torrent"))
        torrent(null, fetch(url, "source.torrent", "Torrent"), media);
      else if (url.startsWith("az:")) {
        status("Checking AudioAZ recording");
        AudioPage az = AudioPage.resolve(url.substring(3));
        media = chapters(az.urls, "aztracks", 0);
      } else if (url.startsWith("free:")) {
        String page = url.substring(5);
        List<String> files = chapterLinks(page, read(page, null));
        media = chapters(files, "classic", 0);
      } else if (url.startsWith("ia:")) {
        String item = url.substring(3);
        status("Finding audio formats");
        List<Edition> sets = formats(item, read("https://archive.org/metadata/" + item, null));
        if (sets.isEmpty()) throw new IOException("No open audio files available");
        String choice = prefs.getString("pick" + id, "");
        if (choice.isEmpty() && prefs.getString("mode", "Smallest").equals("Largest"))
          sets.sort(Comparator.comparingLong((Edition e) -> e.bytes).reversed());
        if (!choice.isEmpty()) {
          sets.removeIf(e -> !choice.equals(e.label));
          if (sets.isEmpty())
            throw new IOException("Chosen format unavailable. Select again in Discover.");
        }
        IOException error = null;
        for (int i = 0; i < sets.size(); i++) {
          Edition files = sets.get(i);
          try {
            String folderName = "edition-" + UUID.nameUUIDFromBytes(files.label.getBytes("UTF-8"));
            File upgraded = new File(dir, folderName);
            if (!upgraded.exists()) {
              for (int idx = 0; idx < 12; idx++) {
                File legacy = new File(dir, "format" + idx);
                File marker = new File(legacy, "0001." + extension(files.get(0)) + ".url");
                if (marker.isFile()
                    && new String(java.nio.file.Files.readAllBytes(marker.toPath()), "UTF-8")
                        .equals(
                            UUID.nameUUIDFromBytes(files.get(0).getBytes("UTF-8")).toString())) {
                  legacy.renameTo(upgraded);
                  break;
                }
              }
            }
            media = chapters(files, folderName, files.bytes);
            error = null;
            break;
          } catch (IOException e) {
            check();
            error = e;
            if (!String.valueOf(e.getMessage()).startsWith("Server returned")) break;
          }
        }
        if (error != null) throw error;
        try {
          fetch("https://archive.org/services/img/" + item, "cover.jpg", "Cover");
        } catch (IOException ignored) {
          check();
        }
      } else {
        String ex = extension(url);
        if (ex.isEmpty()) ex = "mp3";
        File f = fetch(url, "content." + ex, "Audio");
        if (ex.equals("zip")) unpack(f, media);
        else media = f;
      }
      List<File> tracks = new ArrayList<>();
      collect(media, tracks, 0);
      if (tracks.isEmpty()) throw new IOException("No supported audio tracks found");
      tracks.sort((a, b) -> natural(a.getPath(), b.getPath()));
      long bytes = 0;
      for (File t : tracks) bytes += t.length();
      publish(root, name, tracks);
      prefs.edit().putLong("bytes" + id, bytes).apply();
      done = true;
      outcome = "Saved for Voice";
    } catch (Exception | LinkageError e) {
      outcome =
          cancel.contains(id)
              ? "Cancelled"
              : pause.contains(id)
                  ? "Paused"
                  : "Retry · "
                      + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
    } finally {
      if (done || cancel.contains(id)) clear(dir);
      prefs.edit().putString("s" + id, outcome).commit();
      active.remove(id);
      live.remove(id);
      nm.notify(100 + (key.hashCode() & 65535), note(title, outcome, false));
    }
  }

  static void clear(File f) {
    if (java.nio.file.Files.isSymbolicLink(f.toPath())) {
      f.delete();
      return;
    }
    File[] a = f.listFiles();
    if (a != null) for (File x : a) clear(x);
    f.delete();
  }

  static String size(long b) {
    return b < 1048576 ? (b / 1024) + " KB" : String.format(Locale.US, "%.1f MB", b / 1048576.0);
  }

  static String progress(long b, long total, long speed) {
    String eta = "";
    if (speed > 0 && total > b) {
      long sec = (total - b) / speed;
      eta = " · " + (sec > 60 ? sec / 60 + " min" : sec + " s");
    }
    return (total > 0 ? (100 * b / total) + "% · " + size(b) + " / " + size(total) : size(b))
        + " · "
        + size(speed)
        + "/s"
        + eta;
  }

  static class Meter {
    long started = SystemClock.elapsedRealtime(), last, bytes, total, resumed;
    int done, count;
    Map<String, Long> positions = new HashMap<>();
    long received;

    void set(String key, long value) {
      bytes += value - positions.getOrDefault(key, 0L);
      positions.put(key, value);
    }

    Meter(long total, int count) {
      this.total = total;
      this.count = count;
    }
  }

  File chapters(List<String> files, String path, long bytes) throws Exception {
    File folder = new File(dir, path);
    folder.mkdirs();
    Meter meter = new Meter(bytes, files.size());
    if (bytes <= 0) prefs.edit().remove("bytes" + id).apply();
    if (bytes > 0) prefs.edit().putLong("bytes" + id, bytes).apply();
    status(files.size() + " tracks" + (bytes > 0 ? " · " + size(bytes) : "") + " · Connecting");
    Parallel.run(
        files.size(),
        j -> {
          check();
          String u = files.get(j);
          String target = path + "/" + String.format(Locale.US, "%04d.", j + 1) + extension(u);
          File f = fetch(u, target, "Audio", files.size() == 1 ? null : meter);
          synchronized (meter) {
            meter.set(target, f.length());
            meter.done++;
            meter.resumed += f.length();
            int complete = meter.done;
            status(
                complete
                    + " / "
                    + meter.count
                    + " tracks · "
                    + size(meter.resumed)
                    + (bytes > 0 ? " / " + size(bytes) : ""));
          }
        });
    File[] obsolete = folder.listFiles();
    if (obsolete != null)
      for (File f : obsolete)
        if (!f.getName().endsWith(".url") && !f.getName().endsWith(".partial")) {
          int pos = f.getName().indexOf('.');
          if (pos > 0 && f.getName().substring(0, pos).matches("[0-9]+")) {
            int j = Integer.parseInt(f.getName().substring(0, pos)) - 1;
            if (j >= files.size()
                || j < 0
                || !extension(f.getName()).equals(extension(files.get(j)))) f.delete();
          }
        }
    return folder;
  }

  File fetch(String url, String path, String label) throws Exception {
    return fetch(url, path, label, null);
  }

  File fetch(String url, String path, String label, Meter meter) throws Exception {
    File target = new File(dir, path),
        part = new File(dir, path + ".partial"),
        ref = new File(dir, path + ".url");
    String hash = UUID.nameUUIDFromBytes(url.getBytes("UTF-8")).toString();
    if (!ref.isFile()
        || !hash.equals(new String(java.nio.file.Files.readAllBytes(ref.toPath()), "UTF-8"))) {
      part.delete();
      target.delete();
      java.nio.file.Files.write(ref.toPath(), hash.getBytes("UTF-8"));
    }
    if (target.isFile()) return target;
    for (int attempt = 0; ; attempt++) {
      if (meter == null) status(label + " · Connecting");
      else check();
      HttpURLConnection h = null;
      try {
        long off = part.length();
        h = open(url, off, null);
        if (h.getResponseCode() == 200) off = 0;
        else if (!String.valueOf(h.getHeaderField("Content-Range"))
            .startsWith("bytes " + off + "-")) {
          part.delete();
          throw new IOException("Invalid resume range");
        }
        String type = String.valueOf(h.getContentType()).toLowerCase(Locale.ROOT);
        if (type.startsWith("text/") || type.contains("json") || type.contains("xml"))
          throw new IOException("Server returned a page instead of audio");
        long total = h.getContentLengthLong();
        if (total >= 0) total += off;
        final long length = total;
        final long start = SystemClock.elapsedRealtime();
        long prev = start;
        String tag = h.getHeaderField("ETag");
        if (meter == null && total > 0 && !path.endsWith(".jpg") && !path.endsWith(".torrent"))
          prefs.edit().putLong("bytes" + id, total).apply();
        if (attempt == 0
            && meter == null
            && off == 0
            && total >= 16777216
            && tag != null
            && tag.startsWith("\"")
            && "bytes".equalsIgnoreCase(h.getHeaderField("Accept-Ranges"))) {
          File split = new File(dir, path + ".ranges");
          URL direct = h.getURL();
          h.disconnect();
          final java.util.concurrent.atomic.AtomicLong previous =
              new java.util.concurrent.atomic.AtomicLong();
          final java.util.concurrent.atomic.AtomicLong maximum =
              new java.util.concurrent.atomic.AtomicLong();
          try {
            Parallel.ranges(
                direct,
                tag,
                length,
                split,
                b -> {
                  check();
                  long ms = SystemClock.elapsedRealtime() - start;
                  long mark = previous.get();
                  long sofar = maximum.accumulateAndGet(b, Math::max);
                  if (ms - mark > 500 && previous.compareAndSet(mark, ms))
                    status(progress(sofar, length, sofar * 1000 / ms));
                });
            if (!split.renameTo(part)) throw new IOException("Could not assemble ranges");
          } catch (IOException ex) {
            split.delete();
            check();
            status("Switching to one connection");
            continue;
          }
        } else {

          try (InputStream src = h.getInputStream();
              OutputStream dst = new FileOutputStream(part, off > 0)) {
            byte[] buf = new byte[65536];
            int n;
            long count = off;
            while ((n = src.read(buf)) != -1) {
              check();
              dst.write(buf, 0, n);
              count += n;
              if (meter != null)
                synchronized (meter) {
                  meter.set(path, count);
                  meter.received += n;
                  long time = SystemClock.elapsedRealtime();
                  if (time - meter.last > 550) {
                    meter.last = time;
                    status(
                        meter.done
                            + "/"
                            + meter.count
                            + " tracks · "
                            + progress(
                                meter.bytes,
                                meter.total,
                                meter.received * 1000 / Math.max(1, time - meter.started)));
                  }
                }
              if ((path.endsWith(".torrent") || path.equals("cover.jpg")) && count > 16000000)
                throw new IOException("Metadata too large");
              long now = SystemClock.elapsedRealtime();
              if (meter == null && now - prev > 500) {
                status(
                    label + " · " + progress(count, total, (count - off) * 1000 / (now - start)));
                prev = now;
              }
            }
            if (count == 0 || (total >= 0 && total != count))
              throw new IOException("Incomplete download");
          }
        }
        if (!path.endsWith(".torrent") && !path.endsWith(".jpg") && !path.endsWith(".zip")) {
          try (FileInputStream test = new FileInputStream(part)) {
            byte[] prefix = new byte[64];
            int len = test.read(prefix);
            if (len < 4 || new String(prefix, 0, len, "ISO-8859-1").trim().startsWith("<")) {
              part.delete();
              throw new IOException("Server returned non-audio content");
            }
          }
        }
        if (!part.renameTo(target)) throw new IOException("Cannot finish file");
        return target;
      } catch (IOException e) {
        check();
        if (String.valueOf(e.getMessage()).contains("416")) part.delete();
        if (path.equals("cover.jpg")
            || attempt >= 2
            || String.valueOf(e.getMessage()).startsWith("Server returned 4")) throw e;
        status("Reconnecting");
        Thread.sleep(1200L * (attempt + 1));
      } finally {
        if (h != null) h.disconnect();
      }
    }
  }

  void torrent(String magnet, File file, File media) throws Exception {
    status("Starting peer discovery");
    SessionManager session = new SessionManager(false);
    try {
      SettingsPack settings = new SettingsPack();
      settings.setEnableDht(true);
      settings.connectionsLimit(150);
      settings.setInteger(
          org.libtorrent4j.swig.settings_pack.int_types.dht_search_branching.swigValue(), 6);
      session.start(new SessionParams(settings));
      Sha1Hash hash;
      if (file == null) {
        hash = Peers.add(session, magnet, media);
      } else {
        TorrentInfo info = new TorrentInfo(file);
        hash = info.infoHash();
        session.download(info, media);
      }
      boolean awake = false, reannounced = false, known = false;
      long began = SystemClock.elapsedRealtime();
      long changed = SystemClock.elapsedRealtime(), bytes = -1;
      while (true) {
        Thread.sleep(1000);
        check();
        TorrentHandle handle = session.find(hash);
        if (handle != null) {
          if (!awake) {
            if (file == null) Peers.wake(handle);
            else handle.resume();
            awake = true;
          }
          TorrentStatus s = handle.status(true);
          if (!known && s.totalWanted() > 0 && s.hasMetadata()) {
            prefs.edit().putLong("bytes" + id, s.totalWanted()).apply();
            known = true;
          }
          if (s.errorCode().isError()) throw new IOException(s.errorCode().getMessage());
          if (!reannounced && s.numPeers() == 0 && SystemClock.elapsedRealtime() - began > 30000) {
            if (file == null && !s.hasMetadata()) handle.forceDHTAnnounce();
            handle.forceReannounce();
            reannounced = true;
          }
          if (s.hasMetadata() && s.isFinished() && s.totalWanted() > 0) break;
          if (s.totalWantedDone() != bytes) {
            bytes = s.totalWantedDone();
            changed = SystemClock.elapsedRealtime();
          }
          status(
              (s.hasMetadata()
                      ? progress(bytes, s.totalWanted(), s.downloadRate())
                      : "Finding metadata · " + session.dhtNodes() + " DHT nodes")
                  + " · "
                  + s.numPeers()
                  + " peers · "
                  + s.numSeeds()
                  + " seeds");
        }
        if (handle == null && SystemClock.elapsedRealtime() - began > 18000)
          throw new IOException("Magnet was not added. Try a direct source.");
        if (SystemClock.elapsedRealtime() - changed > 120000)
          throw new IOException("No peer progress for 2 min. Try a direct source.");
      }
    } finally {
      session.stop();
    }
  }

  void unpack(File f, File media) throws Exception {
    clear(media);
    media.mkdirs();
    status("Extracting audio");
    try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(f)))) {
      ZipEntry e;
      int i = 0;
      long remaining = Math.min(dir.getUsableSpace() / 2, 12000000000L);
      while ((e = in.getNextEntry()) != null) {
        check();
        if (++i > 4000) throw new IOException("Too many ZIP entries");
        String n = e.getName();
        if (e.isDirectory() || n.contains("__MACOSX") || n.contains("/.") || n.startsWith("."))
          continue;
        String ex = extension(n);
        boolean art = n.toLowerCase(Locale.ROOT).endsWith("cover.jpg");
        if (!art && (ex.isEmpty() || ex.equals("zip") || ex.equals("torrent"))) continue;
        File out =
            art ? new File(dir, "cover.jpg") : new File(media, clean(n) + "_" + i + "." + ex);
        try (FileOutputStream os = new FileOutputStream(out)) {
          byte[] block = new byte[65536];
          int nread;
          while ((nread = in.read(block)) != -1) {
            check();
            remaining -= nread;
            if (remaining < 0)
              throw new IOException("Not enough space to extract and save this book");
            os.write(block, 0, nread);
          }
        }
      }
    }
  }

  void collect(File f, List<File> a, int depth) throws IOException {
    check();
    if (depth > 20 || java.nio.file.Files.isSymbolicLink(f.toPath())) return;
    if (f.isDirectory()) {
      File[] files = f.listFiles();
      if (files != null) for (File child : files) collect(child, a, depth + 1);
    } else if (f.length() > 0
        && extension(f.getName()).matches("mp3|m4b|m4a|ogg|opus|flac|wav|aac")) a.add(f);
  }

  void copy(InputStream in, OutputStream out) throws IOException {
    byte[] b = new byte[65536];
    int n;
    while ((n = in.read(b)) != -1) {
      check();
      if (dir.getUsableSpace() < 33554432) throw new IOException("Free more phone storage");
      out.write(b, 0, n);
    }
  }

  boolean exists(Uri root, String name) throws Exception {
    Uri children = buildChildDocumentsUriUsingTree(root, getDocumentId(root));
    try (Cursor c =
        getContentResolver()
            .query(children, new String[] {Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
      if (c == null) throw new IOException("Choose Voice folder again");
      while (c.moveToNext()) if (name.equalsIgnoreCase(c.getString(0))) return true;
    }
    return false;
  }

  void write(Uri folder, String n, String type, File f) throws Exception {
    ContentResolver r = getContentResolver();
    Uri u = createDocument(r, folder, type, n);
    if (u == null) throw new IOException("Folder is not writable");
    try (InputStream in = new FileInputStream(f);
        OutputStream out = r.openOutputStream(u)) {
      copy(in, out);
    }
  }

  void publish(Uri root, String name, List<File> tracks) throws Exception {
    status("Saving to Voice");
    ContentResolver r = getContentResolver();
    if (exists(root, name)) throw new IOException("Book already exists");
    Uri folder = createDocument(r, root, Document.MIME_TYPE_DIR, ".voxlo-" + UUID.randomUUID());
    if (folder == null) throw new IOException("Choose a writable local folder");
    try {
      File cover = new File(dir, "cover.jpg");
      if (cover.isFile()) write(folder, "cover.jpg", "image/jpeg", cover);
      int i = 0;
      for (File f : tracks) {
        status("Saving chapter " + (++i) + " of " + tracks.size());
        String ext = extension(f.getName());
        String type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        write(
            folder,
            String.format(Locale.US, "%03d", i) + " - " + name + "." + ext,
            type == null ? "audio/mp4" : type,
            f);
      }
      if (renameDocument(r, folder, name) == null) throw new IOException("Folder rename failed");
    } catch (Exception e) {
      try {
        deleteDocument(r, folder);
      } catch (Exception ignored) {
      }
      throw e;
    }
  }
}
