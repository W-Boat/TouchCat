#include <jni.h>
#include <android/bitmap.h>
#include <new>
#include <stdexcept>

#include "engine.h"

namespace {

using touchcat::Engine;

void fail(JNIEnv* env, const char* type, const char* message) {
    if (env->ExceptionCheck()) return;
    if (auto exception = env->FindClass(type)) env->ThrowNew(exception, message);
}

template<class F>
void checked(JNIEnv* env, F operation) {
    try {
        operation();
    } catch (const std::bad_alloc&) {
        fail(env, "java/lang/OutOfMemoryError", "Cannot allocate cat renderer");
    } catch (const std::invalid_argument& error) {
        fail(env, "java/lang/IllegalArgumentException", error.what());
    } catch (...) {
        fail(env, "java/lang/IllegalStateException", "Native cat renderer failed");
    }
}

Engine& engine(jlong handle) {
    if (!handle) throw std::invalid_argument("Missing engine handle");
    return *reinterpret_cast<Engine*>(handle);
}

class LockedBitmap {
public:
    LockedBitmap(JNIEnv* env, jobject bitmap) : env_(env), bitmap_(bitmap) {
        if (!bitmap) return;
        AndroidBitmapInfo info{};
        if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
            info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width == 0 ||
            info.width != info.height || info.width > 4096 || info.stride < info.width * 4) {
            throw std::invalid_argument("Expected a square ARGB_8888 bitmap");
        }
        void* pixels = nullptr;
        if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
            throw std::invalid_argument("Cannot lock bitmap pixels");
        }
        sprite = {static_cast<uint8_t*>(pixels), static_cast<int>(info.width), info.stride};
    }
    ~LockedBitmap() {
        if (bitmap_) AndroidBitmap_unlockPixels(env_, bitmap_);
    }
    LockedBitmap(const LockedBitmap&) = delete;
    LockedBitmap& operator=(const LockedBitmap&) = delete;
    touchcat::Sprite sprite{};

private:
    JNIEnv* env_;
    jobject bitmap_;
};

} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_io_github_wboat_touchcat_engine_NativeCat_create(JNIEnv* env, jobject, jfloat width, jfloat height) {
    jlong handle = 0;
    checked(env, [&] {
        if (!std::isfinite(width) || !std::isfinite(height) || width <= 0 || height <= 0) {
            throw std::invalid_argument("Expected positive view dimensions");
        }
        handle = reinterpret_cast<jlong>(new Engine(width, height));
    });
    return handle;
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_wboat_touchcat_engine_NativeCat_destroy(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<Engine*>(handle);
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_wboat_touchcat_engine_NativeCat_configure(JNIEnv* env, jobject, jlong handle,
                                                        jint coat, jfloat size, jint toy, jboolean funEnabled, jint reactions) {
    checked(env, [&] { engine(handle).configure(coat, size, toy, funEnabled == JNI_TRUE, reactions); });
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_wboat_touchcat_engine_NativeCat_preview(JNIEnv* env, jobject, jlong handle,
                                                      jint clip, jfloat angle, jboolean playing, jfloat seek) {
    checked(env, [&] { engine(handle).preview(clip, angle, playing == JNI_TRUE, seek); });
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_wboat_touchcat_engine_NativeCat_input(JNIEnv* env, jobject, jlong handle, jint action,
                                                    jfloat x, jfloat y, jlong timeMs) {
    checked(env, [&] {
        if (action < 0 || action > static_cast<jint>(touchcat::Action::Meow)) {
            throw std::invalid_argument("Unknown touch action");
        }
        engine(handle).input(static_cast<touchcat::Action>(action), x, y, timeMs);
    });
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_wboat_touchcat_engine_NativeCat_frame(JNIEnv* env, jobject, jlong handle, jlong nowMs,
                                                    jfloat dtSeconds, jobject cat, jobject toy, jfloatArray info) {
    checked(env, [&] {
        auto& renderer = engine(handle);
        touchcat::FrameInfo output{};
        if (!info || env->GetArrayLength(info) < static_cast<jsize>(output.size())) {
            throw std::invalid_argument("Frame info requires 15 floats");
        }
        if (!cat || !toy || env->IsSameObject(cat, toy)) {
            throw std::invalid_argument("Expected separate cat and toy bitmaps");
        }
        {
            LockedBitmap catImage(env, cat);
            LockedBitmap toyImage(env, renderer.hasToy() ? toy : nullptr);
            output = renderer.frame(nowMs, dtSeconds, catImage.sprite, toyImage.sprite);
        }
        env->SetFloatArrayRegion(info, 0, static_cast<jsize>(output.size()), output.data());
    });
}
