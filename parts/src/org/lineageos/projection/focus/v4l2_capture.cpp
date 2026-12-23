//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

#include <jni.h>
#include <linux/videodev2.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <fcntl.h>
#include <unistd.h>

#include <cerrno>
#include <cstdint>
#include <cstring>
#include <vector>

namespace {

constexpr uint32_t kWidth = 640;
constexpr uint32_t kHeight = 480;
constexpr uint32_t kBufferCount = 2;

struct Buffer {
    void* address = MAP_FAILED;
    size_t length = 0;
};

struct Capture {
    int fd = -1;
    Buffer buffers[kBufferCount];
    uint32_t bytesPerLine = kWidth * 2;
    bool streaming = false;

    ~Capture() {
        if (streaming) {
            v4l2_buf_type type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
            ioctl(fd, VIDIOC_STREAMOFF, &type);
        }
        for (const Buffer& buffer : buffers) {
            if (buffer.address != MAP_FAILED) munmap(buffer.address, buffer.length);
        }
        if (fd >= 0) ::close(fd);
    }
};

bool Ioctl(int fd, unsigned long request, void* arg) {
    int result;
    do {
        result = ioctl(fd, request, arg);
    } while (result < 0 && errno == EINTR);
    return result >= 0;
}

bool Configure(Capture* capture) {
    v4l2_capability capability{};
    if (!Ioctl(capture->fd, VIDIOC_QUERYCAP, &capability)) return false;
    const uint32_t caps = (capability.capabilities & V4L2_CAP_DEVICE_CAPS)
            ? capability.device_caps : capability.capabilities;
    if (!(caps & V4L2_CAP_VIDEO_CAPTURE) || !(caps & V4L2_CAP_STREAMING)) return false;

    v4l2_format format{};
    format.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    format.fmt.pix.width = kWidth;
    format.fmt.pix.height = kHeight;
    format.fmt.pix.pixelformat = V4L2_PIX_FMT_YUYV;
    format.fmt.pix.field = V4L2_FIELD_ANY;
    if (!Ioctl(capture->fd, VIDIOC_S_FMT, &format)
            || format.fmt.pix.width != kWidth
            || format.fmt.pix.height != kHeight
            || format.fmt.pix.pixelformat != V4L2_PIX_FMT_YUYV) return false;
    capture->bytesPerLine = format.fmt.pix.bytesperline;
    if (capture->bytesPerLine < kWidth * 2) return false;

    v4l2_requestbuffers request{};
    request.count = kBufferCount;
    request.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    request.memory = V4L2_MEMORY_MMAP;
    if (!Ioctl(capture->fd, VIDIOC_REQBUFS, &request)
            || request.count < kBufferCount) return false;

    for (uint32_t i = 0; i < kBufferCount; ++i) {
        v4l2_buffer buffer{};
        buffer.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
        buffer.memory = V4L2_MEMORY_MMAP;
        buffer.index = i;
        if (!Ioctl(capture->fd, VIDIOC_QUERYBUF, &buffer)) return false;
        capture->buffers[i].length = buffer.length;
        capture->buffers[i].address = mmap(nullptr, buffer.length, PROT_READ | PROT_WRITE,
                MAP_SHARED, capture->fd, buffer.m.offset);
        if (capture->buffers[i].address == MAP_FAILED
                || !Ioctl(capture->fd, VIDIOC_QBUF, &buffer)) return false;
    }

    v4l2_buf_type type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    if (!Ioctl(capture->fd, VIDIOC_STREAMON, &type)) return false;
    capture->streaming = true;
    return true;
}

bool SetControl(int fd, uint32_t id, int32_t value) {
    v4l2_control control{};
    control.id = id;
    control.value = value;
    return Ioctl(fd, VIDIOC_S_CTRL, &control);
}

Capture* OpenCapture(const char* path) {
    auto capture = new Capture();
    capture->fd = ::open(path, O_RDWR | O_NONBLOCK | O_CLOEXEC);
    if (capture->fd < 0 || !Configure(capture)) {
        delete capture;
        return nullptr;
    }
    return capture;
}

}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_org_lineageos_projection_focus_V4l2Capture_canOpen(
        JNIEnv* env, jclass, jstring path) {
    const char* chars = env->GetStringUTFChars(path, nullptr);
    if (!chars) return JNI_FALSE;
    Capture* capture = OpenCapture(chars);
    const bool opened = capture != nullptr;
    env->ReleaseStringUTFChars(path, chars);
    delete capture;
    return opened ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_lineageos_projection_focus_V4l2Capture_open(
        JNIEnv* env, jclass, jstring path) {
    const char* chars = env->GetStringUTFChars(path, nullptr);
    if (!chars) return 0;
    Capture* capture = OpenCapture(chars);
    env->ReleaseStringUTFChars(path, chars);
    return reinterpret_cast<jlong>(capture);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_lineageos_projection_focus_V4l2Capture_setExposure(
        JNIEnv*, jclass, jlong handle, jint exposure) {
    auto* capture = reinterpret_cast<Capture*>(handle);
    if (!capture || capture->fd < 0 || exposure < 1) return JNI_FALSE;

    // The stock L018 native routine first switches off automatic exposure and
    // then writes V4L2_CID_EXPOSURE_ABSOLUTE. Some UVC drivers reject the
    // former even though they accept the latter, so the absolute exposure is
    // the required result of this helper.
    SetControl(capture->fd, V4L2_CID_EXPOSURE_AUTO, V4L2_EXPOSURE_MANUAL);
    return SetControl(capture->fd, V4L2_CID_EXPOSURE_ABSOLUTE, exposure)
            ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_lineageos_projection_focus_V4l2Capture_readLuma(
        JNIEnv* env, jclass, jlong handle) {
    auto* capture = reinterpret_cast<Capture*>(handle);
    if (!capture || capture->fd < 0) return nullptr;

    pollfd descriptor{capture->fd, POLLIN, 0};
    int ready;
    do {
        ready = poll(&descriptor, 1, 2000);
    } while (ready < 0 && errno == EINTR);
    if (ready <= 0 || !(descriptor.revents & POLLIN)) return nullptr;

    v4l2_buffer buffer{};
    buffer.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    buffer.memory = V4L2_MEMORY_MMAP;
    if (!Ioctl(capture->fd, VIDIOC_DQBUF, &buffer)) return nullptr;
    if (buffer.index >= kBufferCount) return nullptr;
    if (buffer.bytesused < capture->bytesPerLine * kHeight) {
        Ioctl(capture->fd, VIDIOC_QBUF, &buffer);
        return nullptr;
    }

    jbyteArray output = env->NewByteArray(kWidth * kHeight);
    if (output) {
        std::vector<jbyte> luma(kWidth * kHeight);
        const auto* input = static_cast<const uint8_t*>(capture->buffers[buffer.index].address);
        for (uint32_t y = 0; y < kHeight; ++y) {
            for (uint32_t x = 0; x < kWidth; ++x) {
                luma[y * kWidth + x] =
                        static_cast<jbyte>(input[y * capture->bytesPerLine + x * 2]);
            }
        }
        env->SetByteArrayRegion(output, 0, luma.size(), luma.data());
    }
    if (!Ioctl(capture->fd, VIDIOC_QBUF, &buffer)) return nullptr;
    return output;
}

extern "C" JNIEXPORT void JNICALL
Java_org_lineageos_projection_focus_V4l2Capture_close(
        JNIEnv*, jclass, jlong handle) {
    delete reinterpret_cast<Capture*>(handle);
}
