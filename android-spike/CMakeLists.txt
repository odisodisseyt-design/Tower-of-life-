cmake_minimum_required(VERSION 3.22)
project(AithenaAndroidSpike LANGUAGES C CXX)

if(NOT ANDROID)
    message(FATAL_ERROR "This proof-of-concept must be configured with the Android NDK toolchain")
endif()

if(NOT DEFINED AITHENA_SOURCE_DIR OR NOT EXISTS "${AITHENA_SOURCE_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "AITHENA_SOURCE_DIR must point to aithena source")
endif()

set(NPC_LUA_BRIDGE OFF CACHE BOOL "" FORCE)
set(NPC_SHARED ON CACHE BOOL "" FORCE)
set(NPC_BENCHMARKS OFF CACHE BOOL "" FORCE)
set(NPC_HEADER_CHECKS OFF CACHE BOOL "" FORCE)

add_subdirectory("${AITHENA_SOURCE_DIR}" "${CMAKE_BINARY_DIR}/aithena")

add_library(aithena_android_bridge SHARED jni_bridge.cpp)
target_include_directories(aithena_android_bridge PRIVATE "${AITHENA_SOURCE_DIR}/include")
target_link_libraries(aithena_android_bridge PRIVATE npc_shared)
target_compile_features(aithena_android_bridge PRIVATE cxx_std_17)
