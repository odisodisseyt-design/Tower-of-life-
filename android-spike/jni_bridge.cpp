#include <jni.h>
#include "npc/npc_capi.h"

extern "C" JNIEXPORT jlong JNICALL
Java_com_tower_aithena_AithenaNative_createWorld(
    JNIEnv*, jclass, jint width, jint height) {
    auto* world = npc_world_create(width, height);
    return reinterpret_cast<jlong>(world);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tower_aithena_AithenaNative_updateWorld(
    JNIEnv*, jclass, jlong handle, jfloat gameHours) {
    auto* world = reinterpret_cast<NpcWorld*>(handle);
    if (world == nullptr) return JNI_FALSE;
    npc_world_update(world, gameHours);
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tower_aithena_AithenaNative_destroyWorld(
    JNIEnv*, jclass, jlong handle) {
    auto* world = reinterpret_cast<NpcWorld*>(handle);
    if (world != nullptr) npc_world_destroy(world);
}
