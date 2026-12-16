cmake_minimum_required(VERSION 3.22)
project(daftar_models C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(BUILD_SHARED_LIBS OFF)

set(LLAMA_BUILD_COMMON OFF CACHE BOOL "")
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "")
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "")
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "")
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "")
set(GGML_OPENMP OFF CACHE BOOL "")
set(GGML_LLAMAFILE OFF CACHE BOOL "")
set(GGML_NATIVE OFF CACHE BOOL "")
if(ANDROID_ABI STREQUAL "arm64-v8a")
    # Engine.kt checks for these instructions before loading the library.
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "")
else()
    # The emulator, with nothing beyond what every x86_64 Android device has.
    foreach(feature AVX AVX2 BMI2 FMA F16C)
        set(GGML_${feature} OFF CACHE BOOL "")
    endforeach()
endif()

# llama.cpp comes first: both bring ggml, and the first one in is used for both.
add_subdirectory(../../../../native/llama.cpp llama)
add_subdirectory(../../../../native/whisper.cpp whisper)

add_library(daftar_models SHARED engine.cpp)
target_link_libraries(daftar_models llama whisper log)
target_link_options(daftar_models PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
