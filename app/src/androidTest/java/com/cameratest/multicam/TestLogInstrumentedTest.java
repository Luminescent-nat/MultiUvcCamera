package com.cameratest.multicam;

import android.content.Context;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class TestLogInstrumentedTest {
    @Test public void importantRecordsAreVisibleWithoutWaitingForQueueIdle() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        TestLog log = new TestLog(context);
        try {
            log.event(1, "TEST_EVENT", "immediate");
            log.memory(1, 2);
            File dir = sessionDir(context, log.getSessionId());
            assertTrue(waitForContent(new File(dir, "events.0.csv"), "TEST_EVENT"));
            assertTrue(waitForContent(new File(dir, "memory.0.csv"), "javaUsedBytes"));
        } finally {
            log.close();
        }
    }

    @Test public void crashRecordIsFlushedSynchronously() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        TestLog log = new TestLog(context);
        try {
            log.crash(Thread.currentThread(), new IllegalStateException("crash-test"));
            File dir = sessionDir(context, log.getSessionId());
            assertTrue(contains(new File(dir, "events.0.csv"), "FATAL"));
            assertTrue(contains(new File(dir, "diagnostic.0.log"), "crash-test"));
        } finally {
            log.close();
        }
    }

    @Test public void exportManifestAndChecksumsAreValidOnDevice() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File dest = new File(context.getCacheDir(), "export-compat-test.zip");
        if (dest.exists()) assertTrue(dest.delete());
        TestLog log = new TestLog(context);
        try {
            log.event(1, "EXPORT_TEST", "compat");
            log.memory(1, 2);
            log.export(context, Uri.fromFile(dest));
        } finally {
            log.close();
        }
        assertTrue(dest.isFile());
        try (ZipFile zip = new ZipFile(dest)) {
            ZipEntry manifestEntry = zip.getEntry("manifest.json");
            assertNotNull(manifestEntry);
            String manifest = readAll(zip.getInputStream(manifestEntry));
            assertTrue(manifest.contains("\"schemaVersion\":1"));
            assertTrue(manifest.contains("\"files\":["));
            assertTrue(manifest.contains("sha256"));
            int listed = 0;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.getName().equals("manifest.json")) continue;
                listed++;
                assertTrue("manifest 缺少文件 " + entry.getName(),
                        manifest.contains("\"path\":\"" + entry.getName() + "\""));
                assertTrue("manifest 字节数不符 " + entry.getName(),
                        manifest.contains("\"bytes\":" + entry.getSize()));
                String expected = sha256(readAllBytes(zip.getInputStream(entry)));
                assertTrue("manifest sha256 不符 " + entry.getName(),
                        manifest.contains("\"sha256\":\"" + expected + "\""));
            }
            assertTrue(listed >= 2);
            assertTrue("多文件 manifest 应以逗号换行连接", manifest.contains(",\n"));
        } finally {
            assertTrue(dest.delete());
        }
    }

    private static String readAll(InputStream input) throws IOException {
        return new String(readAllBytes(input), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static byte[] readAllBytes(InputStream input) throws IOException {
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) >= 0) buffer.write(chunk, 0, read);
            return buffer.toByteArray();
        } finally {
            input.close();
        }
    }

    private static String sha256(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(data);
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return hex.toString();
    }

    private static File sessionDir(Context context, String sessionId) {
        File root = context.getExternalFilesDir("logs");
        if (root == null) root = new File(context.getFilesDir(), "logs");
        File dir = new File(root, sessionId);
        assertTrue(dir.isDirectory());
        return dir;
    }

    private static boolean waitForContent(File file, String marker) throws InterruptedException, IOException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (contains(file, marker)) return true;
            Thread.sleep(50);
        }
        return contains(file, marker);
    }

    private static boolean contains(File file, String marker) throws IOException {
        if (!file.isFile()) return false;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) if (line.contains(marker)) return true;
        }
        return false;
    }
}
