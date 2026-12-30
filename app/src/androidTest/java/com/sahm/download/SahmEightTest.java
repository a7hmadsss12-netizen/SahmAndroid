package com.sahm.download;

import static org.junit.Assert.*;

import android.content.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class SahmEightTest {
  @Test
  public void publicPlatformsAndRangeValidation() throws Exception {
    assertEquals(
        4,
        SharedLinks.links(
                "https://www.tiktok.com/@account/video/123\n"
                    + "https://x.com/user/status/123 https://pin.it/key"
                    + " https://files.example/file.pdf?x=1")
            .size());
    assertFalse(SharedLinks.valid("https://instagram.com.example/fake"));
    assertFalse(SharedLinks.valid("https://name:secret@x.com/status/1"));
    assertTrue(FileTransfer.validRange("bytes 50-99/100", 50, 100, 50));
    assertFalse(FileTransfer.validRange("bytes 51-99/100", 50, 100, 49));
    assertTrue(Updates.newer("v8.0.1", "8.0.0"));
    assertFalse(Updates.newer("v7.9.4", "8.0.0"));
    assertEquals("sahm.apk", FileTransfer.fileName("https://files.example/a/sahm.apk"));
  }

  @Test
  public void persistentScheduledPauseResumeAndRemoval() throws Exception {
    Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
    String url = "https://files.example/test.zip";
    Jobs j = Jobs.add(c, url, -5, false, "", System.currentTimeMillis() + 3600000, true);
    try {
      assertEquals(j.id, Jobs.duplicate(c, url, -5, false, "").id);
      assertTrue(Jobs.read(c, j.id).wifi);
      assertEquals(Jobs.WAIT, j.state);
      Jobs.action(c, j.id, "pause");
      assertEquals(Jobs.PAUSE, Jobs.read(c, j.id).state);
      Jobs.action(c, j.id, "resume");
      Jobs next = Jobs.read(c, j.id);
      assertEquals(Jobs.WAIT, next.state);
      assertNotEquals(j.workerId, next.workerId);
      assertFalse(j.update(c, Jobs.DONE, 100, "stale"));
    } finally {
      Jobs.action(c, j.id, "remove");
    }
    assertNull(Jobs.read(c, j.id));
  }

  @Test
  public void streamingFileRoundTrip() throws Exception {
    com.google.crypto.tink.streamingaead.StreamingAeadConfig.register();
    com.google.crypto.tink.KeysetHandle key =
        com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.streamingaead.StreamingAeadKeyTemplates.AES128_GCM_HKDF_4KB);
    com.google.crypto.tink.StreamingAead streaming =
        key.getPrimitive(com.google.crypto.tink.StreamingAead.class);
    Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
    File f = File.createTempFile("demo", ".vault", c.getCacheDir());
    byte[] sample = new byte[65537];
    new Random(17).nextBytes(sample);
    try {
      try (OutputStream out =
          streaming.newEncryptingStream(new FileOutputStream(f), f.getName().getBytes("UTF-8"))) {
        out.write(sample);
      }
      try (DataInputStream in = Vault.reader(streaming, f)) {
        byte[] b = new byte[sample.length];
        in.readFully(b);
        assertArrayEquals(sample, b);
        assertEquals(-1, in.read());
      }
    } finally {
      f.delete();
    }
  }

  @Test
  public void interruptedTransferRestartsIfRemoteFileChanged() throws Exception {
    for (boolean replace : new boolean[] {false, true}) {
      Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
      File directory = new File(c.getCacheDir(), UUID.randomUUID().toString());
      assertTrue(directory.mkdirs());
      byte[] source = new byte[180731];
      new Random(414).nextBytes(source);
      System.arraycopy("%PDF-".getBytes("US-ASCII"), 0, source, 0, 5);
      byte[] changed = source.clone();
      changed[20] = 1;
      changed[21] = 1;
      java.util.concurrent.atomic.AtomicInteger calls =
          new java.util.concurrent.atomic.AtomicInteger();
      java.util.concurrent.atomic.AtomicBoolean paused =
          new java.util.concurrent.atomic.AtomicBoolean();
      okhttp3.OkHttpClient client =
          new okhttp3.OkHttpClient.Builder()
              .addInterceptor(
                  chain -> {
                    okhttp3.Request req = chain.request();
                    int index = calls.getAndIncrement();
                    int offset = (int) new File(directory, "direct.part").length();
                    if (index == 0 || index == 2) assertNull(req.header("Range"));
                    if (index == 1) {
                      assertTrue(offset > 0 && offset < source.length);
                      assertEquals("bytes=" + offset + "-", req.header("Range"));
                      assertEquals("\"original\"", req.header("If-Range"));
                    }
                    byte[] data = replace && index != 0 ? changed : source;
                    okhttp3.Response.Builder r =
                        new okhttp3.Response.Builder()
                            .request(req)
                            .protocol(okhttp3.Protocol.HTTP_1_1)
                            .message("OK")
                            .header("ETag", replace && index != 0 ? "\"changed\"" : "\"original\"");
                    if (index == 1) {
                      r.code(206)
                          .header(
                              "Content-Range",
                              "bytes " + offset + "-" + (data.length - 1) + "/" + data.length);
                      data = Arrays.copyOfRange(data, offset, data.length);
                    } else r.code(200);
                    return r.body(
                            okhttp3.ResponseBody.create(
                                okhttp3.MediaType.get("application/pdf"), data))
                        .build();
                  })
              .build();
      String url = "https://test.example/one.pdf";
      try {
        try {
          new FileTransfer(client).get(url, directory, paused::get, (n, t) -> paused.set(true));
          fail("pause not honored");
        } catch (IOException expected) {
          assertEquals("Cancelled", expected.getMessage());
        }
        File file = new FileTransfer(client).get(url, directory, () -> false, (n, t) -> {});
        assertArrayEquals(
            replace ? changed : source, java.nio.file.Files.readAllBytes(file.toPath()));
        assertEquals(replace ? 3 : 2, calls.get());
      } finally {
        Jobs.wipe(directory);
      }
    }
  }
}
