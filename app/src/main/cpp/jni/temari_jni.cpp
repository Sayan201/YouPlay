// language: C++, file: temari_jni.cpp, target: Android arm64-v8a
// JNI bridge to the prebuilt Temari FairPlay sample decryptor (libtemari.so).
// All functions are panic-safe on the Rust side; a null/zero handle means
// "unavailable" so the Kotlin layer can degrade to no Apple Music decoding.

#include <jni.h>
#include <cstddef>
#include <cstdint>
#include <vector>

extern "C" {
void* tmpl_from_json(const char* ptr, size_t len);
void tmpl_destroy(void* tmpl);
size_t decrypt_samples_par(const void* tmpl, const uint8_t* const* ptrs,
                           const size_t* lens, size_t n, uint8_t* out);
}

namespace {

void* handleOf(jlong handle) {
    return reinterpret_cast<void*>(static_cast<uintptr_t>(handle));
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_music_bitchord_data_applemusic_TemariNative_nativeTmplFromJson(
        JNIEnv* env, jclass, jbyteArray json) {
    if (json == nullptr) return 0;
    const jsize len = env->GetArrayLength(json);
    if (len <= 0) return 0;
    std::vector<char> buf(static_cast<size_t>(len));
    env->GetByteArrayRegion(json, 0, len, reinterpret_cast<jbyte*>(buf.data()));
    if (env->ExceptionCheck()) return 0;
    void* tmpl = tmpl_from_json(buf.data(), static_cast<size_t>(len));
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(tmpl));
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_data_applemusic_TemariNative_nativeTmplDestroy(
        JNIEnv*, jclass, jlong handle) {
    if (handle != 0) tmpl_destroy(handleOf(handle));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_music_bitchord_data_applemusic_TemariNative_nativeDecryptSamples(
        JNIEnv* env, jclass, jlong handle, jobjectArray samples) {
    if (handle == 0 || samples == nullptr) return nullptr;
    const jsize n = env->GetArrayLength(samples);
    if (n < 0) return nullptr;

    std::vector<size_t> lens(static_cast<size_t>(n));
    std::vector<uint8_t> joined;
    size_t total = 0;
    for (jsize i = 0; i < n; ++i) {
        auto arr = static_cast<jbyteArray>(env->GetObjectArrayElement(samples, i));
        if (arr == nullptr) {
            if (env->ExceptionCheck()) return nullptr;
            lens[static_cast<size_t>(i)] = 0;
            continue;
        }
        const jsize len = env->GetArrayLength(arr);
        if (len < 0) {
            env->DeleteLocalRef(arr);
            return nullptr;
        }
        lens[static_cast<size_t>(i)] = static_cast<size_t>(len);
        total += static_cast<size_t>(len);
        env->DeleteLocalRef(arr);
        if (env->ExceptionCheck()) return nullptr;
    }

    if (total == 0) {
        return env->NewByteArray(0);
    }

    joined.resize(total);
    std::vector<const uint8_t*> ptrs(static_cast<size_t>(n), nullptr);
    size_t offset = 0;
    for (jsize i = 0; i < n; ++i) {
        ptrs[static_cast<size_t>(i)] = joined.data() + offset;
        const size_t len = lens[static_cast<size_t>(i)];
        if (len > 0) {
            auto arr = static_cast<jbyteArray>(env->GetObjectArrayElement(samples, i));
            if (arr == nullptr) {
                if (env->ExceptionCheck()) return nullptr;
                return nullptr;
            }
            env->GetByteArrayRegion(arr, 0, static_cast<jsize>(len),
                                    reinterpret_cast<jbyte*>(joined.data() + offset));
            env->DeleteLocalRef(arr);
            if (env->ExceptionCheck()) return nullptr;
        }
        offset += len;
    }

    std::vector<uint8_t> out(total);
    const size_t written = decrypt_samples_par(handleOf(handle), ptrs.data(),
                                               lens.data(), static_cast<size_t>(n),
                                               out.data());
    if (written != total) return nullptr;

    jbyteArray result = env->NewByteArray(static_cast<jsize>(written));
    if (result == nullptr) return nullptr;
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(written),
                            reinterpret_cast<const jbyte*>(out.data()));
    if (env->ExceptionCheck()) return nullptr;
    return result;
}
