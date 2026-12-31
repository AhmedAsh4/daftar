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

add_subdirectory(../../../../native/llama.cpp llama)

# Daftar runs one family of models, Gemma 3, and llama.cpp knows over a hundred. Which one a file needs is picked in one switch,
# so a copy of that source with the other cases left out is built in its place, and none of the others is compiled at all.
# The submodule itself stays as it was. A file of another family is refused, as one that llama.cpp does not know is.
set(LLAMA_SOURCE ${CMAKE_CURRENT_SOURCE_DIR}/../../../../native/llama.cpp/src)
file(READ ${LLAMA_SOURCE}/llama-model.cpp LLAMA_MODEL)
string(REGEX REPLACE "        case LLM_ARCH_[A-Z0-9_]+:\n            return new llama_model_[a-z0-9_]+\\(params\\);\n" "" ONE_MODEL "${LLAMA_MODEL}")
string(REPLACE "static llama_model * llama_model_mapping(llm_arch arch, const llama_model_params & params) {\n    switch (arch) {\n"
    "static llama_model * llama_model_mapping(llm_arch arch, const llama_model_params & params) {\n    switch (arch) {\n        case LLM_ARCH_GEMMA3:\n            return new llama_model_gemma3(params);\n"
    ONE_MODEL "${ONE_MODEL}")
string(REGEX MATCHALL "return new llama_model_[a-z0-9_]+" MODELS_LEFT "${ONE_MODEL}")
if(NOT MODELS_LEFT STREQUAL "return new llama_model_gemma3")
    message(FATAL_ERROR "llama.cpp picks its models in another way than it did: ${MODELS_LEFT}")
endif()
file(WRITE ${CMAKE_CURRENT_BINARY_DIR}/one-model/llama-model.cpp "${ONE_MODEL}")
get_target_property(LLAMA_SOURCES llama SOURCES)
list(FILTER LLAMA_SOURCES EXCLUDE REGEX "(models/[^/]*|llama-model)\\.cpp$")
list(TRANSFORM LLAMA_SOURCES PREPEND ${LLAMA_SOURCE}/ REGEX "^[^/$:]+\\.|^\\.\\./")
set_target_properties(llama PROPERTIES UNITY_BUILD OFF
    SOURCES "${LLAMA_SOURCES};${LLAMA_SOURCE}/models/gemma3.cpp;${CMAKE_CURRENT_BINARY_DIR}/one-model/llama-model.cpp")

# Built to be small, except where a model spends its time. That is ggml-cpu, which is built as it always was: optimising
# it at link time made an answer a quarter slower. And it is what goes through the whole vocabulary for every word.
foreach(library llama ggml ggml-base)
    target_compile_options(${library} PRIVATE -Oz -flto=thin)
endforeach()
set_source_files_properties(${LLAMA_SOURCE}/llama-sampler.cpp ${LLAMA_SOURCE}/llama-grammar.cpp ${LLAMA_SOURCE}/llama-vocab.cpp
    TARGET_DIRECTORY llama PROPERTIES COMPILE_OPTIONS -O3)
# The C parts throw nothing, so they need no tables to unwind with.
foreach(library ggml-base ggml-cpu)
    target_compile_options(${library} PRIVATE $<$<COMPILE_LANGUAGE:C>:-fno-unwind-tables -fno-asynchronous-unwind-tables>)
endforeach()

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
target_link_libraries(daftar_models llama daftar_voice log dl m)
target_link_options(daftar_models PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384
    # Android 9 and up read packed relocations. Identical functions are kept once, where nothing compares their addresses: ggml does.
    -Wl,--pack-dyn-relocs=android+relr -Wl,--use-android-relr-tags -Wl,--icf=safe -Wl,-O2)
