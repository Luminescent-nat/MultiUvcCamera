/*
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Licensed under the Apache License, Version 2.0.
 */
package com.serenegiant.usb;

import android.view.Surface;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Per-camera serialized API. Call from a channel worker, never from the UI thread. */
public final class UvcCameraEngine implements AutoCloseable {
    private final UVCCamera camera = new UVCCamera();
    private boolean connected;
    private boolean streaming;
    private boolean destroyed;

    public synchronized UvcTopology connect(USBMonitor.UsbControlBlock controlBlock)
            throws UvcException {
        ensureUsable();
        if (connected) throw new UvcException("E_DEVICE_BUSY", "Already connected", 0);
        if (controlBlock == null) {
            throw new UvcException("E_INVALID_ARGUMENT", "Control block is null", 0);
        }
        try {
            camera.open(controlBlock);
            connected = true;
            return getTopology();
        } catch (UvcException e) {
            throw e;
        } catch (RuntimeException e) {
            camera.close();
            throw new UvcException("E_NATIVE_IO", "USB connection failed", e);
        }
    }

    public synchronized List<UvcMode> getCapabilities() throws UvcException {
        ensureConnected();
        final UvcMode[] modes = camera.getCapabilities();
        if (modes == null) throw new UvcException("E_NATIVE_IO", "Capability enumeration failed", 0);
        return Collections.unmodifiableList(Arrays.asList(modes.clone()));
    }

    public synchronized UvcTopology getTopology() throws UvcException {
        ensureConnected();
        return camera.getTopology();
    }

    public synchronized UvcMode open(UvcMode mode, Surface surface, long poolBudgetBytes)
            throws UvcException {
        ensureConnected();
        if (streaming) throw new UvcException("E_DEVICE_BUSY", "Preview is already running", 0);
        if (mode == null) throw new UvcException("E_INVALID_ARGUMENT", "Mode is null", 0);
        if (surface == null || !surface.isValid()) {
            throw new UvcException("E_SURFACE_UNAVAILABLE", "Surface is invalid", 0);
        }
        if (poolBudgetBytes < mode.estimatePreviewPoolBytes()) {
            throw new UvcException("E_MEMORY_BUDGET", "Four preview slots exceed the budget", 0);
        }
        final UvcMode actual = camera.startPreview(mode, surface, poolBudgetBytes);
        if (actual == null) throw new UvcException("E_STREAM_START_FAILED", "No negotiated mode", 0);
        streaming = true;
        return actual;
    }

    /** Returns a non-destructive cumulative snapshot; callers compute per-second deltas. */
    public synchronized UvcStats readStats() throws UvcException {
        ensureConnected();
        if (!streaming) throw new UvcException("E_NOT_STREAMING", "Preview is not running", 0);
        final UvcStats stats = camera.readStats();
        if (stats == null) throw new UvcException("E_NATIVE_IO", "Statistics read failed", 0);
        return stats;
    }

    @Override
    public synchronized void close() {
        if (!destroyed) {
            camera.close();
            connected = false;
            streaming = false;
        }
    }

    public synchronized void destroy() {
        if (!destroyed) {
            camera.destroy();
            connected = false;
            streaming = false;
            destroyed = true;
        }
    }

    private void ensureConnected() throws UvcException {
        ensureUsable();
        if (!connected) throw new UvcException("E_NOT_CONNECTED", "Camera is not connected", 0);
    }

    private void ensureUsable() throws UvcException {
        if (destroyed) throw new UvcException("E_DESTROYED", "Engine is destroyed", 0);
    }
}
