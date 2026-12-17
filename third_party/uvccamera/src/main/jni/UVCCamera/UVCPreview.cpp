/*
 * UVCCamera
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Licensed under the Apache License, Version 2.0.
 */
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <stdint.h>
#include <limits.h>
#include <android/native_window.h>
#include <android/log.h>

#include "utilbase.h"
#include "UVCPreview.h"
#include "libuvc_internal.h"

#define LOCAL_DEBUG 0
#define PREVIEW_PIXEL_BYTES 4

static const uint8_t YUY2_GUID[16] = {
    'Y', 'U', 'Y', '2', 0x00, 0x00, 0x10, 0x00,
    0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71
};

static uint64_t monotonicNs() {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0;
    return (uint64_t) ts.tv_sec * 1000000000ULL + (uint64_t) ts.tv_nsec;
}

static bool isSupportedFormat(const uvc_format_desc_t *format, int requested) {
    if (!format) return false;
    if (requested == UVC_FRAME_FORMAT_MJPEG) {
        return format->bDescriptorSubtype == UVC_VS_FORMAT_MJPEG;
    }
    if (requested == UVC_FRAME_FORMAT_YUYV) {
        return format->bDescriptorSubtype == UVC_VS_FORMAT_UNCOMPRESSED
                && memcmp(format->guidFormat, YUY2_GUID, sizeof(YUY2_GUID)) == 0;
    }
    return false;
}

static bool intervalMatches(const uvc_frame_desc_t *frame, uint32_t interval) {
    if (!frame || interval == 0) return false;
    if (frame->bFrameIntervalType == 0) {
        const uint32_t min = frame->dwMinFrameInterval;
        const uint32_t max = frame->dwMaxFrameInterval;
        const uint32_t step = frame->dwFrameIntervalStep;
        if (min == 0 || max < min || interval < min || interval > max) return false;
        return step == 0 || (interval - min) % step == 0;
    }
    if (!frame->intervals) return false;
    for (uint8_t i = 0; i < frame->bFrameIntervalType; ++i) {
        if (frame->intervals[i] == interval) return true;
    }
    return false;
}

static int findFrame(uvc_device_handle_t *devh, int format, int formatIndex,
        int frameIndex, int width, int height, int interval,
        uvc_streaming_interface_t **streamIf, uvc_frame_desc_t **frameDesc) {
    if (!devh || !devh->info || width <= 0 || height <= 0
            || width > 3840 || height > 2160 || interval <= 0) {
        return UVC_ERROR_INVALID_PARAM;
    }
    for (uvc_streaming_interface_t *stream = devh->info->stream_ifs;
            stream; stream = stream->next) {
        for (uvc_format_desc_t *fmt = stream->format_descs; fmt; fmt = fmt->next) {
            if (fmt->bFormatIndex != formatIndex || !isSupportedFormat(fmt, format)) continue;
            for (uvc_frame_desc_t *frame = fmt->frame_descs; frame; frame = frame->next) {
                if (frame->bFrameIndex == frameIndex && frame->wWidth == width
                        && frame->wHeight == height
                        && intervalMatches(frame, (uint32_t) interval)) {
                    *streamIf = stream;
                    *frameDesc = frame;
                    return UVC_SUCCESS;
                }
            }
        }
    }
    return UVC_ERROR_NOT_FOUND;
}

UVCPreview::UVCPreview(uvc_device_handle_t *devh)
: mDeviceHandle(devh), mPreviewWindow(NULL), mIsRunning(false), mThreadStarted(false),
  mStartCompleted(false), mStartResult(UVC_ERROR_OTHER), mSlotBytes(0),
  mFrameDesc(NULL), mRequestFormat(UVC_FRAME_FORMAT_UNKNOWN),
  mFrameWidth(0), mFrameHeight(0), mQueuedFrame(NULL) {
    memset(&mNegotiatedCtrl, 0, sizeof(mNegotiatedCtrl));
    memset(&mStats, 0, sizeof(mStats));
    mStats.byteMeasurementValid = true;
    pthread_mutex_init(&state_mutex, NULL);
    pthread_cond_init(&start_sync, NULL);
    pthread_mutex_init(&preview_mutex, NULL);
    pthread_cond_init(&preview_sync, NULL);
    pthread_mutex_init(&pool_mutex, NULL);
    pthread_mutex_init(&stats_mutex, NULL);
}

UVCPreview::~UVCPreview() {
    stopPreview();
    pthread_cond_destroy(&preview_sync);
    pthread_mutex_destroy(&preview_mutex);
    pthread_cond_destroy(&start_sync);
    pthread_mutex_destroy(&state_mutex);
    pthread_mutex_destroy(&pool_mutex);
    pthread_mutex_destroy(&stats_mutex);
}

uvc_frame_t *UVCPreview::get_frame() {
    uvc_frame_t *frame = NULL;
    pthread_mutex_lock(&pool_mutex);
    if (!mFramePool.isEmpty()) frame = mFramePool.last();
    pthread_mutex_unlock(&pool_mutex);
    return frame;
}

void UVCPreview::recycle_frame(uvc_frame_t *frame) {
    if (!frame) return;
    pthread_mutex_lock(&pool_mutex);
    if (mFramePool.size() < PREVIEW_POOL_SLOTS && frame->data_bytes == mSlotBytes) {
        frame->actual_bytes = 0;
        mFramePool.put(frame);
        frame = NULL;
    }
    pthread_mutex_unlock(&pool_mutex);
    if (frame) uvc_free_frame(frame);
}

int UVCPreview::init_pool(size_t slotBytes) {
    clear_pool();
    mSlotBytes = slotBytes;
    pthread_mutex_lock(&pool_mutex);
    for (int i = 0; i < PREVIEW_POOL_SLOTS; ++i) {
        uvc_frame_t *frame = uvc_allocate_frame(slotBytes);
        if (!frame) {
            for (int j = 0; j < mFramePool.size(); ++j) uvc_free_frame(mFramePool[j]);
            mFramePool.clear();
            pthread_mutex_unlock(&pool_mutex);
            mSlotBytes = 0;
            return UVC_ERROR_NO_MEM;
        }
        frame->actual_bytes = 0;
        mFramePool.put(frame);
    }
    pthread_mutex_unlock(&pool_mutex);
    return UVC_SUCCESS;
}

void UVCPreview::clear_pool() {
    pthread_mutex_lock(&pool_mutex);
    for (int i = 0; i < mFramePool.size(); ++i) uvc_free_frame(mFramePool[i]);
    mFramePool.clear();
    pthread_mutex_unlock(&pool_mutex);
    mSlotBytes = 0;
}

void UVCPreview::recordError() {
    pthread_mutex_lock(&stats_mutex);
    if (mStats.nativeErrorCount < INT64_MAX) ++mStats.nativeErrorCount;
    pthread_mutex_unlock(&stats_mutex);
}

int UVCPreview::startPreview(int format, int formatIndex, int frameIndex,
        int width, int height, int interval100ns, uint64_t poolBudgetBytes,
        ANativeWindow *previewWindow) {
    if (!previewWindow) return PREVIEW_ERROR_SURFACE;
    if (mIsRunning || mThreadStarted) {
        ANativeWindow_release(previewWindow);
        return UVC_ERROR_BUSY;
    }

    uvc_streaming_interface_t *streamIf = NULL;
    uvc_frame_desc_t *frameDesc = NULL;
    int result = findFrame(mDeviceHandle, format, formatIndex, frameIndex,
            width, height, interval100ns, &streamIf, &frameDesc);
    if (result != UVC_SUCCESS) {
        __android_log_print(ANDROID_LOG_ERROR, "UvcPreview",
                "findFrame failed result=%d format=%d formatIndex=%d frameIndex=%d size=%dx%d interval=%d",
                result, format, formatIndex, frameIndex, width, height, interval100ns);
        ANativeWindow_release(previewWindow);
        return PREVIEW_ERROR_NEGOTIATION;
    }

    uvc_stream_ctrl_t ctrl;
    memset(&ctrl, 0, sizeof(ctrl));
    ctrl.bmHint = 1;
    ctrl.bFormatIndex = (uint8_t) formatIndex;
    ctrl.bFrameIndex = (uint8_t) frameIndex;
    ctrl.dwFrameInterval = (uint32_t) interval100ns;
    ctrl.dwMaxVideoFrameSize = frameDesc->dwMaxVideoFrameBufferSize;
    ctrl.bInterfaceNumber = streamIf->bInterfaceNumber;
    result = uvc_probe_stream_ctrl(mDeviceHandle, &ctrl);
    __android_log_print(ANDROID_LOG_INFO, "UvcPreview",
            "probe result=%d request=%d/%d/%d size=%dx%d iface=%d maxFrame=%u payload=%u; got=%d/%d/%d maxFrame=%u payload=%u",
            result, formatIndex, frameIndex, interval100ns, width, height,
            ctrl.bInterfaceNumber, frameDesc->dwMaxVideoFrameBufferSize, ctrl.dwMaxPayloadTransferSize,
            ctrl.bFormatIndex, ctrl.bFrameIndex, ctrl.dwFrameInterval,
            ctrl.dwMaxVideoFrameSize, ctrl.dwMaxPayloadTransferSize);
    if (result != UVC_SUCCESS || ctrl.bFormatIndex != formatIndex
            || ctrl.bFrameIndex != frameIndex || ctrl.dwFrameInterval != (uint32_t) interval100ns) {
        ANativeWindow_release(previewWindow);
        return PREVIEW_ERROR_NEGOTIATION;
    }

    const uint64_t pixels = (uint64_t) width * (uint64_t) height;
    const uint64_t decodedBytes = pixels * 2ULL;
    const uint64_t rgbxBytes = pixels * 4ULL;
    uint64_t slotBytes = frameDesc->dwMaxVideoFrameBufferSize;
    if (slotBytes < decodedBytes) slotBytes = decodedBytes;
    if (slotBytes < rgbxBytes) slotBytes = rgbxBytes;
    if (slotBytes > SIZE_MAX || slotBytes > UINT64_MAX / PREVIEW_POOL_SLOTS
            || poolBudgetBytes < slotBytes * PREVIEW_POOL_SLOTS) {
        ANativeWindow_release(previewWindow);
        return PREVIEW_ERROR_MEMORY_BUDGET;
    }
    result = init_pool((size_t) slotBytes);
    if (result != UVC_SUCCESS) {
        ANativeWindow_release(previewWindow);
        return result;
    }
    if (ANativeWindow_setBuffersGeometry(previewWindow, width, height,
            WINDOW_FORMAT_RGBA_8888) != 0) {
        clear_pool();
        ANativeWindow_release(previewWindow);
        return PREVIEW_ERROR_SURFACE;
    }

    mNegotiatedCtrl = ctrl;
    mFrameDesc = frameDesc;
    mRequestFormat = format;
    mFrameWidth = (uint16_t) width;
    mFrameHeight = (uint16_t) height;
    mPreviewWindow = previewWindow;
    mStartCompleted = false;
    mStartResult = UVC_ERROR_OTHER;
    mIsRunning = true;

    pthread_mutex_lock(&stats_mutex);
    memset(&mStats, 0, sizeof(mStats));
    mStats.byteMeasurementValid = true;
    mStats.windowStartMonoNs = monotonicNs();
    pthread_mutex_unlock(&stats_mutex);

    result = pthread_create(&preview_thread, NULL, preview_thread_func, this);
    if (result != 0) {
        mIsRunning = false;
        clear_pool();
        ANativeWindow_release(mPreviewWindow);
        mPreviewWindow = NULL;
        return UVC_ERROR_OTHER;
    }
    mThreadStarted = true;

    pthread_mutex_lock(&state_mutex);
    while (!mStartCompleted) pthread_cond_wait(&start_sync, &state_mutex);
    result = mStartResult;
    pthread_mutex_unlock(&state_mutex);
    if (result != UVC_SUCCESS) {
        stopPreview();
        return result;
    }
    return UVC_SUCCESS;
}

int UVCPreview::stopPreview() {
    mIsRunning = false;
    pthread_mutex_lock(&state_mutex);
    mStartCompleted = true;
    if (mStartResult == UVC_ERROR_OTHER) mStartResult = UVC_ERROR_INTERRUPTED;
    pthread_cond_broadcast(&start_sync);
    pthread_mutex_unlock(&state_mutex);
    pthread_mutex_lock(&preview_mutex);
    pthread_cond_broadcast(&preview_sync);
    pthread_mutex_unlock(&preview_mutex);

    if (mThreadStarted) {
        if (pthread_join(preview_thread, NULL) != 0) recordError();
        mThreadStarted = false;
    }
    clearPreviewFrame();
    clear_pool();
    if (mPreviewWindow) {
        ANativeWindow_release(mPreviewWindow);
        mPreviewWindow = NULL;
    }
    mFrameDesc = NULL;
    return 0;
}

void UVCPreview::uvc_preview_frame_callback(uvc_frame_t *frame, void *vptr_args) {
    UVCPreview *preview = reinterpret_cast<UVCPreview *>(vptr_args);
    if (!preview || !preview->isRunning() || !frame) return;

    const uint64_t now = monotonicNs();
    pthread_mutex_lock(&preview->stats_mutex);
    if (preview->mStats.framesReceived < INT64_MAX) ++preview->mStats.framesReceived;
    preview->mStats.lastFrameMonoNs = now;
    const bool validBytes = frame->data && frame->actual_bytes > 0
            && frame->actual_bytes <= frame->data_bytes;
    if (validBytes) {
        if (preview->mStats.actualBytesSum > INT64_MAX - frame->actual_bytes) {
            preview->mStats.actualBytesSum = INT64_MAX;
            preview->mStats.byteMeasurementValid = false;
        } else {
            preview->mStats.actualBytesSum += frame->actual_bytes;
        }
        if (frame->actual_bytes > preview->mStats.maxFrameBytes)
            preview->mStats.maxFrameBytes = frame->actual_bytes;
    } else {
        preview->mStats.byteMeasurementValid = false;
        if (preview->mStats.nativeErrorCount < INT64_MAX) ++preview->mStats.nativeErrorCount;
    }
    pthread_mutex_unlock(&preview->stats_mutex);

    const size_t yuyvBytes = (size_t) frame->width * frame->height * 2;
    if (!validBytes || frame->frame_format != preview->mRequestFormat
            || frame->width != preview->mFrameWidth || frame->height != preview->mFrameHeight
            || frame->actual_bytes > preview->mSlotBytes
            || (frame->frame_format == UVC_FRAME_FORMAT_YUYV && frame->actual_bytes < yuyvBytes)) {
        return;
    }

    uvc_frame_t *copy = preview->get_frame();
    if (!copy) {
        pthread_mutex_lock(&preview->stats_mutex);
        if (preview->mStats.framesDropped < INT64_MAX) ++preview->mStats.framesDropped;
        pthread_mutex_unlock(&preview->stats_mutex);
        return;
    }
    memcpy(copy->data, frame->data, frame->actual_bytes);
    copy->width = frame->width;
    copy->height = frame->height;
    copy->frame_format = frame->frame_format;
    copy->step = frame->frame_format == UVC_FRAME_FORMAT_YUYV
            ? (frame->step ? frame->step : yuyvBytes / frame->height) : 0;
    copy->sequence = frame->sequence;
    copy->capture_time = frame->capture_time;
    copy->source = frame->source;
    copy->actual_bytes = frame->actual_bytes;
    preview->addPreviewFrame(copy);
}

void UVCPreview::addPreviewFrame(uvc_frame_t *frame) {
    pthread_mutex_lock(&preview_mutex);
    if (mIsRunning) {
        if (mQueuedFrame) {
            recycle_frame(mQueuedFrame);
            pthread_mutex_lock(&stats_mutex);
            if (mStats.framesDropped < INT64_MAX) ++mStats.framesDropped;
            pthread_mutex_unlock(&stats_mutex);
        }
        mQueuedFrame = frame;
        frame = NULL;
        pthread_cond_signal(&preview_sync);
    }
    pthread_mutex_unlock(&preview_mutex);
    if (frame) recycle_frame(frame);
}

uvc_frame_t *UVCPreview::waitPreviewFrame() {
    uvc_frame_t *frame = NULL;
    pthread_mutex_lock(&preview_mutex);
    while (mIsRunning && !mQueuedFrame) pthread_cond_wait(&preview_sync, &preview_mutex);
    if (mIsRunning && mQueuedFrame) {
        frame = mQueuedFrame;
        mQueuedFrame = NULL;
    }
    pthread_mutex_unlock(&preview_mutex);
    return frame;
}

void UVCPreview::clearPreviewFrame() {
    pthread_mutex_lock(&preview_mutex);
    if (mQueuedFrame) recycle_frame(mQueuedFrame);
    mQueuedFrame = NULL;
    pthread_mutex_unlock(&preview_mutex);
}

void *UVCPreview::preview_thread_func(void *vptr_args) {
    UVCPreview *preview = reinterpret_cast<UVCPreview *>(vptr_args);
    if (preview) preview->do_preview();
    return NULL;
}

void UVCPreview::do_preview() {
    int result = uvc_start_streaming_bandwidth(mDeviceHandle, &mNegotiatedCtrl,
            uvc_preview_frame_callback, this, 1.0f, 0);
    __android_log_print(ANDROID_LOG_INFO, "UvcPreview",
            "start_streaming result=%d format=%d size=%dx%d interval=%u payload=%u",
            result, mRequestFormat, mFrameWidth, mFrameHeight,
            mNegotiatedCtrl.dwFrameInterval, mNegotiatedCtrl.dwMaxPayloadTransferSize);
    pthread_mutex_lock(&state_mutex);
    mStartResult = result;
    mStartCompleted = true;
    pthread_cond_broadcast(&start_sync);
    pthread_mutex_unlock(&state_mutex);

    if (result == UVC_SUCCESS) {
        while (mIsRunning) {
            uvc_frame_t *input = waitPreviewFrame();
            if (!input) continue;
            const int inputFormat = input->frame_format;
            uvc_frame_t *yuyv = input;
            if (inputFormat == UVC_FRAME_FORMAT_MJPEG) {
                yuyv = get_frame();
                if (yuyv) {
                    result = uvc_mjpeg2yuyv(input, yuyv);
                    recycle_frame(input);
                } else {
                    result = UVC_ERROR_NO_MEM;
                    recycle_frame(input);
                }
            }
            if (result == UVC_SUCCESS && yuyv) {
                uvc_frame_t *rgbx = get_frame();
                if (rgbx) {
                    result = uvc_yuyv2rgbx(yuyv, rgbx);
                    recycle_frame(yuyv);
                    if (result == UVC_SUCCESS) {
                        if (copyToSurface(rgbx) == 0) {
                            pthread_mutex_lock(&stats_mutex);
                            if (mStats.framesRendered < INT64_MAX) ++mStats.framesRendered;
                            pthread_mutex_unlock(&stats_mutex);
                        } else {
                            recordError();
                        }
                    } else {
                        recordError();
                    }
                    recycle_frame(rgbx);
                } else {
                    recycle_frame(yuyv);
                    recordError();
                }
            } else {
                if (yuyv && yuyv != input) recycle_frame(yuyv);
                if (inputFormat != UVC_FRAME_FORMAT_MJPEG) recycle_frame(input);
                recordError();
            }
            result = UVC_SUCCESS;
        }
        uvc_stop_streaming(mDeviceHandle);
    } else {
        recordError();
    }
    mIsRunning = false;
}

int UVCPreview::copyToSurface(uvc_frame_t *frame) {
    if (!frame || !mPreviewWindow || frame->frame_format != UVC_FRAME_FORMAT_RGBX
            || !frame->data || frame->data_bytes < (size_t) frame->width * frame->height * 4) {
        return -1;
    }
    ANativeWindow_Buffer buffer;
    if (ANativeWindow_lock(mPreviewWindow, &buffer, NULL) != 0) return -1;
    const uint8_t *src = static_cast<const uint8_t *>(frame->data);
    uint8_t *dst = static_cast<uint8_t *>(buffer.bits);
    const int widthBytes = frame->width * 4;
    const int height = frame->height < (uint32_t) buffer.height ? frame->height : buffer.height;
    const int copyBytes = widthBytes < buffer.stride * 4 ? widthBytes : buffer.stride * 4;
    for (int row = 0; row < height; ++row) {
        memcpy(dst, src, copyBytes);
        src += widthBytes;
        dst += buffer.stride * 4;
    }
    return ANativeWindow_unlockAndPost(mPreviewWindow);
}

int UVCPreview::getNegotiatedMode(UvcModeData *mode) const {
    if (!mode || !mFrameDesc) return UVC_ERROR_INVALID_PARAM;
    memset(mode, 0, sizeof(*mode));
    mode->format = mRequestFormat;
    mode->formatIndex = mNegotiatedCtrl.bFormatIndex;
    mode->frameIndex = mNegotiatedCtrl.bFrameIndex;
    mode->width = mFrameWidth;
    mode->height = mFrameHeight;
    mode->interval100ns = mNegotiatedCtrl.dwFrameInterval;
    mode->defaultInterval100ns = mFrameDesc->dwDefaultFrameInterval;
    mode->minInterval100ns = mFrameDesc->dwMinFrameInterval;
    mode->maxInterval100ns = mFrameDesc->dwMaxFrameInterval;
    mode->stepInterval100ns = mFrameDesc->dwFrameIntervalStep;
    mode->maxFrameBufferBytes = mFrameDesc->dwMaxVideoFrameBufferSize;
    mode->intervalType = mFrameDesc->bFrameIntervalType;
    return UVC_SUCCESS;
}

void UVCPreview::readStats(UvcNativeStats *stats, uint64_t windowEndMonoNs) {
    if (!stats) return;
    pthread_mutex_lock(&stats_mutex);
    *stats = mStats;
    stats->windowEndMonoNs = windowEndMonoNs;
    pthread_mutex_unlock(&stats_mutex);
}
