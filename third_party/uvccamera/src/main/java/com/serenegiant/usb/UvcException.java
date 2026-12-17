/*
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Licensed under the Apache License, Version 2.0.
 */
package com.serenegiant.usb;

/** Library exception with a stable application-facing code and the original native result. */
public final class UvcException extends Exception {
    private final String code;
    private final int nativeCode;

    public UvcException(String code, String message, int nativeCode) {
        super(message);
        this.code = code;
        this.nativeCode = nativeCode;
    }

    public UvcException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.nativeCode = 0;
    }

    public String getCode() { return code; }
    public int getNativeCode() { return nativeCode; }
}
