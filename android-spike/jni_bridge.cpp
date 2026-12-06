#include <jni.h>
#include <cstdint>
#include "npc/npc_capi.h"

extern "C" JNIEXPORT jlong JNICALL
Java_com_tower_aithena_AithenaNative_createWorld(
    JNIEnv*, jobject, jint width, jint height) {
    auto* world = npc_world_create(width, height);
    return reinterpret_cast<jlong>(world);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tower_aithena_AithenaNative_createNpc(
    JNIEnv* env, jobject, jlong worldHandle, jint id, jstring name, jint type) {
    auto* world = reinterpret_cast<NpcWorld*>(worldHandle);
    if (world == nullptr || name == nullptr || id <= 0) return 0;
    const char* utfName = env->GetStringUTFChars(name, nullptr);
    if (utfName == nullptr) return 0;
    NpcHandle npc = npc_create(world, static_cast<std::uint32_t>(id), utfName, static_cast<NpcType>(type));
    env->ReleaseStringUTFChars(name, utfName);
    return reinterpret_cast<jlong>(npc);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tower_aithena_AithenaNative_updateWorld(
    JNIEnv*, jobject, jlong handle, jfloat gameHours) {
    auto* world = reinterpret_cast<NpcWorld*>(handle);
    if (world == nullptr) return JNI_FALSE;
    npc_world_update(world, gameHours);
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tower_aithena_AithenaNative_destroyWorld(
    JNIEnv*, jobject, jlong handle) {
    auto* world = reinterpret_cast<NpcWorld*>(handle);
    if (world != nullptr) npc_world_destroy(world);
}
