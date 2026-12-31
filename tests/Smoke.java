package app.voxlo.voicebridge;

import static app.voxlo.voicebridge.Catalog.*;

import java.io.*;
import java.util.*;

public class Smoke {
  public static void main(String[] args) throws Exception {
    String page = "https://audioaz.com/en/audiobook/example";
    assert AudioPage.page(page + "/?utm_test=value#ref").equals(page);
    assert AudioPage.page("https://audioaz.com.example.org/en/audiobook/example") == null;
    assert AudioPage.page("https://audioaz.com@other.com/en/audiobook/example") == null;
    String root = "https://archive.org/download/example/";
    String title = "<h1>Test title</h1><a href='/en/author/example'>Test Author</a>";
    String payload =
        "<script>{\"tracks\":[{\"order\":2,\"audio_url\":\""
            + root
            + "2.mp3\"},{\"order\":1,\"audio_url\":\""
            + root
            + "1.mp3\"}]}</script>";
    AudioPage book = AudioPage.parse(title + payload);
    assert book.urls.equals(Arrays.asList(root + "1.mp3", root + "2.mp3"));
    assert book.author.equals("Test Author") && book.title.equals("Test title");
    for (String invalid :
        new String[] {
          title,
          payload.replace("2.mp3", "2.m3u8"),
          payload.replace("https://", "http://"),
          payload.replace("archive.org", "example.org")
        }) {
      try {
        AudioPage.parse(invalid);
        throw new AssertionError("Unexpected audio");
      } catch (IOException expected) {
      }
    }
    for (int k : new int[] {0, 7, 8})
      Suggest.load(
          k,
          new FileInputStream(
              "project/assets/" + (k == 0 ? "lv" : k == 7 ? "ai" : "human") + ".tsv"));
    List<Integer> sources = Arrays.asList(0, 7, 8);
    for (String q :
        new String[] {
          "medit",
          "marcus aur",
          "medit aureli",
          "jane aust",
          "sherlock hol",
          "lewis car",
          "pride prej"
        }) {
      List<Suggest.Hit> hits = Suggest.suggest(q, sources);
      assert hits.size() > 0 && hits.size() <= 6;
      System.out.println(q + " -> " + hits.get(0).book.title + " / " + hits.get(0).author);
      if (q.startsWith("medit") || q.startsWith("marcus"))
        assert hits.stream()
            .anyMatch(
                t -> t.book.title.equals("Meditations") && t.author.contains("Marcus Aurelius"));
    }
    assert Suggest.suggest("a", sources).isEmpty();
    assert Suggest.suggest("alice", Collections.singletonList(8)).stream().allMatch(h -> h.k == 8);
    System.out.println("PASS");
  }
}
