/*
 * UVCCamera
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Licensed under the Apache License, Version 2.0.
 */
#ifndef UVCPREVIEW_H_
#define UVCPREVIEW_H_

#include "libUVCCamera.h"
#include <pthread.h>
#include <android/native_window.h>
#include "objectarray.h"

#pragma interface

#define PREVIEW_POOL_SLOTS 4
#define PREVIEW_ERROR_NEGOTIATION -1000
#define PREVIEW_ERROR_MEMORY_BUDGET -1001
#define PREVIEW_ERROR_SURFACE -1002

typedef struct {
    int format;
    uint8_t formatIndex;
    uint8_t frameIndex;
    uint16_t width;
    uint16_t height;
    uint32_t interval100ns;
    uint32_t defaultInterval100ns;
    uint32_t minInterval100ns;
    uint32_t maxInterval100ns;
    uint32_t stepInterval100ns;
    uint32_t maxFrameBufferBytes;
    uint8_t intervalType;
} UvcModeData;

typedef struct {
    uint64_t windowStartMonoNs;
    uint64_t windowEndMonoNs;
    uint64_t framesReceived;
    uint64_t framesRendered;
    uint64_t framesDropped;
    uint64_t actualBytesSum;
    uint64_t maxFrameBytes;
    uint64_t nativeErrorCount;
    uint64_t lastFrameMonoNs;
    bool byteMeasurementValid;
} UvcNativeStats;

class UVCPreview {
private:
    uvc_device_handle_t *mDeviceHandle;
    ANativeWindow *mPreviewWindow;
    volatile bool mIsRunning;
    bool mThreadStarted;
    bool mStartCompleted;
    int mStartResult;
    size_t mSlotBytes;
    uvc_stream_ctrl_t mNegotiatedCtrl;
    uvc_frame_desc_t *mFrameDesc;
    int mRequestFormat;
    uint16_t mFrameWidth;
    uint16_t mFrameHeight;

    pthread_t preview_thread;
    pthread_mutex_t state_mutex;
    pthread_cond_t start_sync;
    pthread_mutex_t preview_mutex;
    pthread_cond_t preview_sync;
    uvc_frame_t *mQueuedFrame;

    pthread_mutex_t pool_mutex;
    ObjectArray<uvc_frame_t *> mFramePool;
    pthread_mutex_t stats_mutex;
    UvcNativeStats mStats;

    uvc_frame_t *get_frame();
    void recycle_frame(uvc_frame_t *frame);
    int init_pool(size_t slotBytes);
    void clear_pool();
    void recordError();
    static void uvc_preview_frame_callback(uvc_frame_t *frame, void *vptr_args);
    void addPreviewFrame(uvc_frame_t *frame);
    uvc_frame_t *waitPreviewFrame();
    void clearPreviewFrame();
    static void *preview_thread_func(void *vptr_args);
    void do_preview();
    int copyToSurface(uvc_frame_t *frame);

public:
    UVCPreview(uvc_device_handle_t *devh);
    ~UVCPreview();

    bool isRunning() const { return mIsRunning; }
    int startPreview(int format, int formatIndex, int frameIndex,
            int width, int height, int interval100ns,
            uint64_t poolBudgetBytes, ANativeWindow *previewWindow);
    int stopPreview();
    int getNegotiatedMode(UvcModeData *mode) const;
    void readStats(UvcNativeStats *stats, uint64_t windowEndMonoNs);
};

#endif
