package com.cameratest.core;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CsvAndLogPolicyTest {
    @Test
    public void plainFieldDoesNotNeedQuotes() {
        assertEquals("camera", CsvWriter.escape("camera"));
    }

    @Test
    public void commaQuotesAndNewlinesFollowRfc4180() {
        assertEquals("\"a,b\"", CsvWriter.escape("a,b"));
        assertEquals("\"a\"\"b\"", CsvWriter.escape("a\"b"));
        assertEquals("\"a\nb\"", CsvWriter.escape("a\nb"));
        assertEquals("\"a\rb\"", CsvWriter.escape("a\rb"));
    }

    @Test
    public void rowUsesCommaDelimiterAndCrLf() {
        assertEquals("1,\"A,B\",\"line1\nline2\"\r\n",
                CsvWriter.writeRow(Arrays.asList("1", "A,B", "line1\nline2")));
    }

    @Test
    public void nullFieldIsEmptyAndEmptyRowIsCrLf() {
        assertEquals(",x\r\n", CsvWriter.writeRow(Arrays.asList(null, "x")));
        assertEquals("\r\n", CsvWriter.writeRow(Collections.<String>emptyList()));
    }

    @Test
    public void utf8EncodingPreservesChineseAndSymbols() {
        String csv = CsvWriter.writeRow(Arrays.asList("通道一", "相机", "错误"));
        assertArrayEquals(csv.getBytes(StandardCharsets.UTF_8), CsvWriter.toUtf8(csv));
        assertEquals(csv.getBytes(StandardCharsets.UTF_8).length, CsvWriter.utf8ByteCount(csv));
    }

    @Test(expected = NullPointerException.class)
    public void nullRowRejected() {
        CsvWriter.writeRow(null);
    }

    @Test
    public void rotationAtExactLimitAndOneByteOver() {
        LogRotationPolicy policy = new LogRotationPolicy(100, 1000, 1000);
        assertFalse(policy.shouldRotate(0, 100));
        assertFalse(policy.shouldRotate(99, 1));
        assertTrue(policy.shouldRotate(99, 2));
        assertTrue(policy.shouldRotate(100, 1));
    }

    @Test
    public void oversizedRecordOnEmptySegmentDoesNotRotateEmptyForever() {
        LogRotationPolicy policy = new LogRotationPolicy(100, 1000, 1000);
        assertFalse(policy.shouldRotate(0, 101));
        assertTrue(policy.shouldRotate(101, 1));
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeRotationByteCountRejected() {
        new LogRotationPolicy().shouldRotate(-1, 0);
    }

    @Test
    public void retentionAtExactLimitsKeepsEverything() {
        LogRotationPolicy policy = new LogRotationPolicy(100, 100, 200);
        List<LogSegment> segments = Arrays.asList(
                segment("s1", "s1/0.csv", 1, 0, 100),
                segment("s2", "s2/0.csv", 2, 0, 100));
        assertTrue(policy.planRetention(segments).isEmpty());
    }

    @Test
    public void retentionDeletesOldestSessionOldestSegmentFirst() {
        LogRotationPolicy policy = new LogRotationPolicy(100, 100, 200);
        LogSegment oldest = segment("s1", "s1/0.csv", 1, 0, 60);
        LogSegment sameSessionNext = segment("s1", "s1/1.csv", 1, 1, 50);
        LogSegment newest = segment("s2", "s2/0.csv", 2, 0, 100);
        List<LogSegment> discarded = policy.planRetention(
                Arrays.asList(newest, sameSessionNext, oldest));
        assertEquals(1, discarded.size());
        assertEquals("s1/0.csv", discarded.get(0).getRelativePath());
    }

    @Test
    public void perSessionLimitAppliesEvenWhenGlobalHasSpace() {
        LogRotationPolicy policy = new LogRotationPolicy(100, 100, 1000);
        LogSegment first = segment("s1", "s1/0.csv", 1, 0, 60);
        LogSegment second = segment("s1", "s1/1.csv", 1, 1, 60);
        List<LogSegment> discarded = policy.planRetention(Arrays.asList(second, first));
        assertEquals(1, discarded.size());
        assertEquals(first.getRelativePath(), discarded.get(0).getRelativePath());
    }

    @Test
    public void globalRetentionCanDiscardMultipleSegmentsAcrossSessions() {
        LogRotationPolicy policy = new LogRotationPolicy(100, 1000, 150);
        List<LogSegment> discarded = policy.planRetention(Arrays.asList(
                segment("s1", "s1/0.csv", 1, 0, 80),
                segment("s1", "s1/1.csv", 1, 1, 80),
                segment("s2", "s2/0.csv", 2, 0, 80)));
        assertEquals(2, discarded.size());
        assertEquals("s1/0.csv", discarded.get(0).getRelativePath());
        assertEquals("s1/1.csv", discarded.get(1).getRelativePath());
    }

    @Test(expected = IllegalArgumentException.class)
    public void invalidLogLimitsRejected() {
        new LogRotationPolicy(0, 1, 1);
    }

    private static LogSegment segment(String session, String path, long started,
                                      long sequence, long bytes) {
        return new LogSegment(session, path, started, sequence, bytes);
    }
}
