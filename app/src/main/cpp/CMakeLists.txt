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

# TinyASR is Rust: cargo builds native/voice for this ABI as a static library, and it goes into the same .so.
# Needs Rust with the Android targets: rustup target add aarch64-linux-android x86_64-linux-android
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(RUST_TARGET aarch64-linux-android)
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(RUST_TARGET x86_64-linux-android)
else()
    message(FATAL_ERROR "No Rust target for ${ANDROID_ABI}")
endif()
find_program(CARGO cargo HINTS "$ENV{HOME}/.cargo/bin" "$ENV{USERPROFILE}/.cargo/bin" REQUIRED)
set(VOICE_SOURCE ${CMAKE_CURRENT_SOURCE_DIR}/../../../../native/voice)
set(VOICE_BUILD ${CMAKE_CURRENT_BINARY_DIR}/cargo)
set(VOICE_LIBRARY ${VOICE_BUILD}/${RUST_TARGET}/release/${CMAKE_STATIC_LIBRARY_PREFIX}daftar_voice${CMAKE_STATIC_LIBRARY_SUFFIX})
# Always run: cargo itself knows whether anything changed.
add_custom_target(daftar_voice_cargo
    COMMAND ${CARGO} build --release --locked --target ${RUST_TARGET} --manifest-path ${VOICE_SOURCE}/Cargo.toml --target-dir ${VOICE_BUILD}
    BYPRODUCTS ${VOICE_LIBRARY}
    VERBATIM)
add_library(daftar_voice STATIC IMPORTED)
set_target_properties(daftar_voice PROPERTIES IMPORTED_LOCATION ${VOICE_LIBRARY})
add_dependencies(daftar_voice daftar_voice_cargo)

add_library(daftar_models SHARED engine.cpp)
target_link_libraries(daftar_models llama whisper daftar_voice log dl m)
target_link_options(daftar_models PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
