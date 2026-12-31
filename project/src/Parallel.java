package app.voxlo.voicebridge;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

final class Parallel {
  interface Work {
    void run(int i) throws Exception;
  }

  interface Progress {
    void update(long bytes) throws IOException;
  }

  static void run(int count, Work action) throws Exception {
    if (count == 1) {
      action.run(0);
      return;
    }
    ExecutorService pool = Executors.newFixedThreadPool(Math.min(count, 3));
    CompletionService<Void> done = new ExecutorCompletionService<>(pool);
    try {
      for (int i = 0; i < count; i++) {
        final int j = i;
        done.submit(
            () -> {
              action.run(j);
              return null;
            });
      }
      for (int i = 0; i < count; i++) done.take().get();
    } catch (ExecutionException e) {
      if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
      throw new IOException(e.getCause());
    } finally {
      pool.shutdownNow();
      boolean interrupted = false;
      while (!pool.isTerminated())
        try {
          pool.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
          interrupted = true;
        }
      if (interrupted) Thread.currentThread().interrupt();
    }
  }

  static void ranges(URL url, String etag, long total, File tmp, Progress progress)
      throws Exception {
    AtomicLong transferred = new AtomicLong();
    try (RandomAccessFile dst = new RandomAccessFile(tmp, "rw")) {
      dst.setLength(total);
    }
    run(
        3,
        i -> {
          long start = total * i / 3, end = total * (i + 1) / 3 - 1;
          HttpURLConnection h = (HttpURLConnection) url.openConnection();
          h.setConnectTimeout(10000);
          h.setReadTimeout(18000);
          h.setInstanceFollowRedirects(false);
          h.setRequestProperty("User-Agent", "Bookwave/1.3 (Android)");
          h.setRequestProperty("Accept-Encoding", "identity");
          h.setRequestProperty("Range", "bytes=" + start + "-" + end);
          h.setRequestProperty("If-Range", etag);
          try {
            if (h.getResponseCode() != 206
                || !etag.equals(h.getHeaderField("ETag"))
                || !("bytes " + start + "-" + end + "/" + total)
                    .equals(h.getHeaderField("Content-Range")))
              throw new IOException("Ranges unavailable");
            try (RandomAccessFile dst = new RandomAccessFile(tmp, "rw");
                InputStream in = h.getInputStream()) {
              dst.seek(start);
              long remaining = end - start + 1;
              byte[] buf = new byte[131072];
              while (remaining > 0) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                int n = in.read(buf, 0, (int) Math.min(remaining, buf.length));
                if (n < 0) throw new EOFException();
                dst.write(buf, 0, n);
                remaining -= n;
                progress.update(transferred.addAndGet(n));
              }
            }
          } finally {
            h.disconnect();
          }
        });
  }
}
