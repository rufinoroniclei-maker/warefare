cmake_minimum_required(VERSION 3.22.1)
project(blackwave_native LANGUAGES C CXX)

set(SDENGINE_JNI ON CACHE BOOL "" FORCE)
set(SDENGINE_JNI_CLASS "com/blackwave/music/NativeEngine" CACHE STRING "" FORCE)
set(SDENGINE_TOOLS OFF CACHE BOOL "" FORCE)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/demucs-android demucs-engine)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/lame/liblame/src/main/cpp lame-encoder)

add_library(blackwave_mp3 SHARED mp3_encoder.cpp)
target_include_directories(blackwave_mp3 PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/lame/liblame/src/main/cpp/liblame
)
target_link_libraries(blackwave_mp3 PRIVATE lame log)
