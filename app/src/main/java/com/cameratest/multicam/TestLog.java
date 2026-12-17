package com.cameratest.multicam;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Debug;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import com.cameratest.core.CsvWriter;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Bounded local diagnostics. No image bytes are ever passed to this logger. */
public final class TestLog implements Closeable {
    private static final String TAG = "MultiUvcLog";
    private static final long SEGMENT_LIMIT = 16L * 1024 * 1024;
    private static final long SESSION_LIMIT = 128L * 1024 * 1024;
    private static final long GLOBAL_LIMIT = 256L * 1024 * 1024;
    private static final int QUEUE_LIMIT = 4608;
    private static final long FLUSH_INTERVAL_NS = 1_000_000_000L;

    private final Context appContext;
    private final BlockingQueue<Record> queue = new ArrayBlockingQueue<Record>(QUEUE_LIMIT);
    private final File sessionDir;
    private final String sessionId;
    private final RotatingFile events;
    private final RotatingFile stats;
    private final RotatingFile memory;
    private final RotatingFile diagnostic;
    private final Thread writerThread;
    private volatile boolean running = true;
    private volatile boolean rotationDiscarded;
    private volatile long droppedRecords;

    public TestLog(Context context) throws IOException {
        appContext = context.getApplicationContext();
        sessionId = String.format(Locale.ROOT, "%d-%d", System.currentTimeMillis(), SystemClock.elapsedRealtimeNanos());
        File root = context.getExternalFilesDir("logs");
        if (root == null) root = new File(context.getFilesDir(), "logs");
        sessionDir = new File(root, sessionId);
        if (!sessionDir.mkdirs() && !sessionDir.isDirectory()) throw new IOException("无法创建日志目录");
        events = new RotatingFile("events", "timestampWallMs,timestampMonoNs,channelId,eventType,details");
        stats = new RotatingFile("stats", "timestampWallMs,timestampMonoNs,channelId,state,format,width,height,configuredFps,measuredFps,theoreticalBps,measuredBps,frames,dropped,framesRendered,nativeErrorCount,lastFrameAgeMs");
        memory = new RotatingFile("memory", "timestampWallMs,timestampMonoNs,javaUsedBytes,javaMaxBytes,nativeAllocatedBytes,nativeFreeBytes,pssTotalBytes,systemAvailableBytes,activeStreams,channelCount");
        diagnostic = new RotatingFile("diagnostic", null);
        pruneGlobal();
        writerThread = new Thread(this::writeLoop, "camera-log-writer");
        writerThread.start();
        event(null, "APP_START", "session=" + sessionId);
    }

    public String getSessionId() { return sessionId; }
    public boolean isRotationDiscarded() { return rotationDiscarded; }
    public long getDroppedRecords() { return droppedRecords; }

    public void event(Integer channelId, String type, String details) {
        enqueue(new Record(Kind.EVENT, channelId, type, details, System.currentTimeMillis(), SystemClock.elapsedRealtimeNanos()), true);
    }

    public void error(Integer channelId, String type, Throwable error) {
        StringBuilder details = new StringBuilder(type == null ? "ERROR" : type);
        if (error != null) details.append(':').append(error);
        event(channelId, "ERROR", details.toString());
        enqueue(new Record(Kind.DIAGNOSTIC, channelId, type, stackTrace(error), System.currentTimeMillis(), SystemClock.elapsedRealtimeNanos()), true);
    }

    public void stats(int channelId, String state, String format, int width, int height,
                      double configuredFps, Double measuredFps, Long theoreticalBps,
                      Long measuredBps, long frames, long droppedFrames, long framesRendered,
                      long nativeErrorCount, Long lastFrameAgeMs) {
        Object[] fields = {channelId, state, format, width, height,
                String.format(Locale.ROOT, "%.3f", configuredFps), measuredFps,
                theoreticalBps, measuredBps, frames, droppedFrames, framesRendered,
                nativeErrorCount, lastFrameAgeMs};
        enqueue(new Record(Kind.STATS, channelId, "STATS", row(fields), System.currentTimeMillis(), SystemClock.elapsedRealtimeNanos()), false);
    }

    public void memory(int activeStreams, int channelCount) {
        Runtime runtime = Runtime.getRuntime();
        long javaUsed = runtime.totalMemory() - runtime.freeMemory();
        Object[] fields = {javaUsed, runtime.maxMemory(), Debug.getNativeHeapAllocatedSize(),
                Debug.getNativeHeapFreeSize(), readPssBytes(), readSystemAvailableBytes(),
                activeStreams, channelCount};
        enqueue(new Record(Kind.MEMORY, null, "MEMORY", row(fields), System.currentTimeMillis(), SystemClock.elapsedRealtimeNanos()), false);
    }

    private long readPssBytes() {
        try {
            android.app.ActivityManager manager = (android.app.ActivityManager) appContext.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null) return -1L;
            android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            Debug.MemoryInfo process = new Debug.MemoryInfo();
            Debug.getMemoryInfo(process);
            int pssKb;
            if (Build.VERSION.SDK_INT >= 23) {
                pssKb = process.getTotalPss();
            } else {
                pssKb = process.dalvikPss + process.nativePss + process.otherPss;
            }
            return pssKb * 1024L;
        } catch (RuntimeException error) {
            return -1L;
        }
    }

    private long readSystemAvailableBytes() {
        try {
            android.app.ActivityManager manager = (android.app.ActivityManager) appContext.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null) return -1L;
            android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            return info.availMem;
        } catch (RuntimeException error) {
            return -1L;
        }
    }

    private void enqueue(Record record, boolean important) {
        if (!running) return;
        if (!queue.offer(record)) {
            droppedRecords++;
            rotationDiscarded = true;
            if (important) Log.e(TAG, "重要日志队列已满，记录未写入：" + record.type);
        }
    }

    private void writeLoop() {
        long lastFlushNs = SystemClock.elapsedRealtimeNanos();
        while (running || !queue.isEmpty()) {
            try {
                Record record = queue.poll(200, TimeUnit.MILLISECONDS);
                if (record != null) write(record);
                long now = SystemClock.elapsedRealtimeNanos();
                if (record == null || now - lastFlushNs >= FLUSH_INTERVAL_NS) {
                    flushFiles();
                    lastFlushNs = now;
                }
            } catch (InterruptedException interrupted) {
                if (running) Log.w(TAG, "日志线程被中断", interrupted);
            } catch (IOException error) {
                Log.e(TAG, "日志写入失败", error);
                rotationDiscarded = true;
            }
        }
        syncFiles();
        closeFiles();
    }

    private synchronized void write(Record record) throws IOException {
        String prefix = record.wallMs + "," + record.monoNs + ",";
        switch (record.kind) {
            case EVENT:
                events.append(row(record.wallMs, record.monoNs,
                        record.channelId, record.type, record.details));
                break;
            case STATS:
                stats.append(prefix + record.details);
                break;
            case MEMORY:
                memory.append(prefix + record.details);
                break;
            case DIAGNOSTIC:
                diagnostic.append(prefix + record.type + "\n" + record.details + "\n");
                break;
        }
        if (record.kind != Kind.STATS) syncFiles();
        if (events.totalBytes + stats.totalBytes + memory.totalBytes + diagnostic.totalBytes > SESSION_LIMIT) {
            pruneSession();
        }
    }

    /** Writes a fatal record synchronously before the default handler terminates the process. */
    public synchronized void crash(Thread thread, Throwable error) {
        if (!running) return;
        long wall = System.currentTimeMillis();
        long mono = SystemClock.elapsedRealtimeNanos();
        String details = "thread=" + (thread == null ? "unknown" : thread.getName())
                + ",error=" + error;
        try {
            write(new Record(Kind.EVENT, null, "FATAL", details, wall, mono));
            write(new Record(Kind.DIAGNOSTIC, null, "FATAL", stackTrace(error), wall, mono));
            syncFiles();
        } catch (IOException failure) {
            Log.e(TAG, "崩溃日志写入失败", failure);
        }
    }

    private synchronized void flushFiles() {
        try { events.flush(); stats.flush(); memory.flush(); diagnostic.flush(); }
        catch (IOException error) { Log.e(TAG, "日志 flush 失败", error); }
    }

    private synchronized void syncFiles() {
        try { events.sync(); stats.sync(); memory.sync(); diagnostic.sync(); }
        catch (IOException error) { Log.e(TAG, "日志 sync 失败", error); }
    }

    private void closeFiles() {
        events.closeQuietly(); stats.closeQuietly(); memory.closeQuietly(); diagnostic.closeQuietly();
    }

    public void export(Context context, Uri destination) throws IOException, InterruptedException {
        final IOException[] failure = new IOException[1];
        CountDownLatch done = new CountDownLatch(1);
        Thread exportThread = new Thread(() -> {
            synchronized (this) {
                syncFiles();
                try (OutputStream raw = context.getContentResolver().openOutputStream(destination, "w")) {
                    if (raw == null) throw new IOException("无法打开导出位置");
                    writeZip(raw);
                } catch (IOException error) { failure[0] = error; }
                finally { done.countDown(); }
            }
        }, "camera-log-export");
        exportThread.start();
        done.await();
        if (failure[0] != null) throw failure[0];
    }

    private void writeZip(OutputStream output) throws IOException {
        List<File> files = new ArrayList<File>();
        collectFiles(sessionDir, files);
        StringBuilder manifest = new StringBuilder();
        manifest.append("{\n  \"schemaVersion\":1,\n  \"sessionId\":\"").append(json(sessionId)).append("\",");
        manifest.append("\n  \"exportedAtWallMs\":").append(System.currentTimeMillis()).append(',');
        manifest.append("\n  \"rotationDiscarded\":").append(rotationDiscarded).append(',');
        manifest.append("\n  \"droppedRecords\":").append(droppedRecords).append(",\n  \"files\":[\n");
        List<String> entries = new ArrayList<String>();
        for (File file : files) {
            entries.add("    {\"path\":\"" + json(file.getName()) + "\",\"bytes\":" + file.length()
                    + ",\"sha256\":\"" + sha256(file) + "\"}");
        }
        manifest.append(TextUtils.join(",\n", entries)).append("\n  ]\n}\n");
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(output))) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (File file : files) {
                zip.putNextEntry(new ZipEntry(file.getName()));
                try (BufferedInputStream input = new BufferedInputStream(new FileInputStream(file))) {
                    byte[] buffer = new byte[16 * 1024];
                    int read;
                    while ((read = input.read(buffer)) >= 0) zip.write(buffer, 0, read);
                }
                zip.closeEntry();
            }
            zip.finish();
        }
    }

    private static void collectFiles(File dir, List<File> result) {
        File[] files = dir.listFiles();
        if (files == null) return;
        Arrays.sort(files, Comparator.comparing(File::getName));
        for (File file : files) if (file.isFile()) result.add(file);
    }

    private void pruneSession() {
        List<File> files = new ArrayList<File>();
        collectFiles(sessionDir, files);
        files.sort(Comparator.comparingLong(File::lastModified));
        long total = directoryBytes(sessionDir);
        for (File file : files) {
            if (total <= SESSION_LIMIT) break;
            if (file.equals(events.current) || file.equals(stats.current) || file.equals(memory.current) || file.equals(diagnostic.current)) continue;
            long length = file.length();
            if (file.delete()) { total -= length; rotationDiscarded = true; }
        }
    }

    private void pruneGlobal() {
        File root = sessionDir.getParentFile();
        File[] sessions = root.listFiles();
        if (sessions == null) return;
        Arrays.sort(sessions, Comparator.comparingLong(File::lastModified));
        long total = directoryBytes(root);
        for (File old : sessions) {
            if (total <= GLOBAL_LIMIT) break;
            if (old.equals(sessionDir)) continue;
            long bytes = directoryBytes(old);
            deleteTree(old);
            total -= bytes;
            rotationDiscarded = true;
        }
    }

    private static long directoryBytes(File dir) {
        long total = 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        for (File file : files) total += file.isDirectory() ? directoryBytes(file) : file.length();
        return total;
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        if (!file.delete()) Log.w(TAG, "无法删除旧日志：" + file);
    }

    @Override public void close() {
        if (!running) return;
        running = false;
        writerThread.interrupt();
        try { writerThread.join(5000); } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
    }

    private enum Kind { EVENT, STATS, MEMORY, DIAGNOSTIC }
    private static final class Record {
        final Kind kind; final Integer channelId; final String type; final String details; final long wallMs; final long monoNs;
        Record(Kind kind, Integer channelId, String type, String details, long wallMs, long monoNs) {
            this.kind = kind; this.channelId = channelId; this.type = type; this.details = details; this.wallMs = wallMs; this.monoNs = monoNs;
        }
    }

    private final class RotatingFile {
        final String base; final String header; int index; File current; FileOutputStream fileOutput; BufferedOutputStream output; long currentBytes; long totalBytes;
        RotatingFile(String base, String header) throws IOException {
            this.base = base; this.header = header; openCurrent();
        }
        void openCurrent() throws IOException {
            current = new File(sessionDir, base + "." + index + (header == null ? ".log" : ".csv"));
            currentBytes = current.length();
            fileOutput = new FileOutputStream(current, true);
            output = new BufferedOutputStream(fileOutput);
            if (header != null && currentBytes == 0) append(header + "\r\n");
        }
        void append(String row) throws IOException {
            byte[] bytes = row.getBytes(StandardCharsets.UTF_8);
            if (currentBytes > 0 && currentBytes + bytes.length > SEGMENT_LIMIT) {
                output.flush(); output.close(); index++; openCurrent();
            }
            output.write(bytes); currentBytes += bytes.length; totalBytes += bytes.length;
        }
        void flush() throws IOException { output.flush(); }
        void sync() throws IOException { output.flush(); fileOutput.getFD().sync(); }
        void closeQuietly() { try { output.close(); } catch (IOException error) { Log.w(TAG, "关闭日志失败", error); } }
    }

    private static String row(Object... fields) {
        List<String> values = new ArrayList<String>(fields.length);
        for (Object field : fields) values.add(field == null ? null : String.valueOf(field));
        return CsvWriter.writeRow(values);
    }

    private static String stackTrace(Throwable error) {
        if (error == null) return "";
        java.io.StringWriter text = new java.io.StringWriter();
        error.printStackTrace(new java.io.PrintWriter(text));
        return text.toString();
    }
    private static String json(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r"); }
    private static String sha256(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (FileInputStream input = new FileInputStream(file)) {
                byte[] buffer = new byte[16 * 1024]; int read;
                while ((read = input.read(buffer)) >= 0) digest.update(buffer, 0, read);
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
    }
}
