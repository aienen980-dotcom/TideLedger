#include "raid.hpp"
#include <jni.h>

#include <array>

namespace
{
tide::Game* Get(jlong p) { return reinterpret_cast<tide::Game*>(p); }
}

extern "C" JNIEXPORT jlong JNICALL Java_com_tideledger_mobile_Core_create(JNIEnv* env, jclass, jstring file)
{
    const char* text = env->GetStringUTFChars(file, nullptr);
    auto* game = new tide::Game(text ? text : "");
    if (text) env->ReleaseStringUTFChars(file, text);
    return reinterpret_cast<jlong>(game);
}

extern "C" JNIEXPORT void JNICALL Java_com_tideledger_mobile_Core_command(JNIEnv*, jclass, jlong ptr,
    jint action, jint a, jint b, jint c)
{
    auto* game = Get(ptr);
    if (!game) return;
    game->Command(action, a, b, c);
}

extern "C" JNIEXPORT void JNICALL Java_com_tideledger_mobile_Core_destroy(JNIEnv*, jclass, jlong ptr)
{
    delete Get(ptr);
}

extern "C" JNIEXPORT void JNICALL Java_com_tideledger_mobile_Core_advance(JNIEnv* env, jclass, jlong ptr,
    jfloat dt, jfloat forward, jfloat side, jfloat turn, jfloat pitch, jfloatArray output)
{
    auto* game = Get(ptr);
    if (!game) return;
    if (env->GetArrayLength(output) != tide::snap::Size) return;
    game->Frame(dt, forward, side, turn, pitch);
    std::array<float,tide::snap::Size> values;
    game->Snapshot(values.data(), tide::snap::Size);
    env->SetFloatArrayRegion(output, 0, tide::snap::Size, values.data());
}

extern "C" JNIEXPORT jfloatArray JNICALL Java_com_tideledger_mobile_Core_layout(JNIEnv* env, jclass, jlong ptr)
{
    auto* game = Get(ptr);
    if (!game) return nullptr;
    std::vector<float> data;
    for (const auto& s : game->station.shapes)
        if (s.visible) data.insert(data.end(), {s.at.x, s.at.y, s.at.z, s.size.x, s.size.y, s.size.z, s.yaw, s.pitch,
            static_cast<float>(s.material), static_cast<float>(s.mesh)});
    jfloatArray out=env->NewFloatArray(static_cast<jsize>(data.size()));
    if (out) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(data.size()), data.data());
    return out;
}

extern "C" JNIEXPORT jstring JNICALL Java_com_tideledger_mobile_Core_notice(JNIEnv* env, jclass, jlong ptr)
{
    auto* game = Get(ptr);
    if (!game) return nullptr;
    return env->NewStringUTF(game->notice.c_str());
}

extern "C" JNIEXPORT jfloatArray JNICALL Java_com_tideledger_mobile_Core_terrain(JNIEnv* env, jclass, jlong ptr)
{
    auto* game = Get(ptr);
    if (!game) return nullptr;
    const std::vector<float> data = game->station.terrain.Vertices();
    const jsize size = static_cast<jsize>(data.size());
    jfloatArray out = env->NewFloatArray(size);
    if (out) env->SetFloatArrayRegion(out,0,size,data.data());
    return out;
}

extern "C" JNIEXPORT jfloatArray JNICALL Java_com_tideledger_mobile_Core_dressing(JNIEnv* env, jclass, jlong ptr)
{
    auto* game = Get(ptr);
    if (!game) return nullptr;
    const auto& batches = game->station.dressing;
    size_t size = 0;
    for (const auto& batch : batches) size += batch.vertices.size() + 2;
    std::vector<float> data;
    data.reserve(size);
    for (const auto& batch : batches)
    {
        data.push_back(static_cast<float>(batch.material));
        data.push_back(static_cast<float>(batch.vertices.size()));
        data.insert(data.end(),batch.vertices.begin(),batch.vertices.end());
    }
    auto result = env->NewFloatArray(static_cast<jsize>(data.size()));
    if (result && !data.empty()) env->SetFloatArrayRegion(result,0,static_cast<jsize>(data.size()),data.data());
    return result;
}
