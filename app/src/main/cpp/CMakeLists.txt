cmake_minimum_required(VERSION 3.22.1)
project(chiaki_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)

# Expects streetpea/chiaki-ng checked out recursively at <project_root>/third_party/chiaki-ng
# and prebuilt Android static deps (OpenSSL, Opus, json-c, libcurl) at <project_root>/third_party/android-deps/<ABI>.
get_filename_component(CROWN_PROJECT_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../.." ABSOLUTE)
set(CHIAKI_ROOT "${CROWN_PROJECT_ROOT}/third_party/chiaki-ng")
set(PREBUILT_DEPS_ROOT "${CROWN_PROJECT_ROOT}/third_party/android-deps/${ANDROID_ABI}")

if(NOT EXISTS "${CHIAKI_ROOT}/CMakeLists.txt" OR NOT EXISTS "${CHIAKI_ROOT}/lib/CMakeLists.txt")
    message(FATAL_ERROR "third_party/chiaki-ng is missing. Clone https://github.com/streetpea/chiaki-ng with --recurse-submodules before building with -PenableChiakiNative=true.")
endif()

if(NOT EXISTS "${CHIAKI_ROOT}/third-party/nanopb/CMakeLists.txt" AND NOT EXISTS "${CHIAKI_ROOT}/third-party/nanopb/pb.h")
    message(FATAL_ERROR "third_party/chiaki-ng/third-party/nanopb is missing. Run 'git submodule update --init --recursive' inside third_party/chiaki-ng.")
endif()

if(NOT EXISTS "${PREBUILT_DEPS_ROOT}/lib/libcrypto.a" OR NOT EXISTS "${PREBUILT_DEPS_ROOT}/lib/libssl.a")
    message(FATAL_ERROR "Prebuilt Android OpenSSL static libs not found at ${PREBUILT_DEPS_ROOT}/lib/lib{crypto,ssl}.a.")
endif()

if(NOT EXISTS "${PREBUILT_DEPS_ROOT}/lib/libopus.a")
    message(FATAL_ERROR "Prebuilt Android Opus static lib not found at ${PREBUILT_DEPS_ROOT}/lib/libopus.a.")
endif()

# Restrict CMake & pkg-config searches to our cross-compiled Android ABI prefix so host x86_64 libs are never picked up
list(PREPEND CMAKE_PREFIX_PATH "${PREBUILT_DEPS_ROOT}")
list(PREPEND CMAKE_FIND_ROOT_PATH "${PREBUILT_DEPS_ROOT}")
set(ENV{PKG_CONFIG_LIBDIR} "${PREBUILT_DEPS_ROOT}/lib/pkgconfig")
set(ENV{PKG_CONFIG_PATH} "${PREBUILT_DEPS_ROOT}/lib/pkgconfig")
set(ENV{PKG_CONFIG_SYSROOT_DIR} "")

# OpenSSL hints for FindOpenSSL
set(OPENSSL_ROOT_DIR "${PREBUILT_DEPS_ROOT}" CACHE PATH "" FORCE)
set(OPENSSL_INCLUDE_DIR "${PREBUILT_DEPS_ROOT}/include" CACHE PATH "" FORCE)
set(OPENSSL_CRYPTO_LIBRARY "${PREBUILT_DEPS_ROOT}/lib/libcrypto.a" CACHE FILEPATH "" FORCE)
set(OPENSSL_SSL_LIBRARY "${PREBUILT_DEPS_ROOT}/lib/libssl.a" CACHE FILEPATH "" FORCE)
set(OPENSSL_USE_STATIC_LIBS TRUE CACHE BOOL "" FORCE)

# Opus hints for FindOpus / PkgConfig
set(Opus_ROOT "${PREBUILT_DEPS_ROOT}" CACHE PATH "" FORCE)
set(OPUS_ROOT "${PREBUILT_DEPS_ROOT}" CACHE PATH "" FORCE)
set(OPUS_INCLUDE_DIR "${PREBUILT_DEPS_ROOT}/include/opus" CACHE PATH "" FORCE)
set(OPUS_INCLUDE_DIRS "${PREBUILT_DEPS_ROOT}/include/opus;${PREBUILT_DEPS_ROOT}/include" CACHE STRING "" FORCE)
set(OPUS_LIBRARY "${PREBUILT_DEPS_ROOT}/lib/libopus.a" CACHE FILEPATH "" FORCE)
set(OPUS_LIBRARIES "${PREBUILT_DEPS_ROOT}/lib/libopus.a" CACHE STRING "" FORCE)

# Optional json-c & libcurl prebuilt static libs (required by newer chiaki-ng libchiaki)
if(EXISTS "${PREBUILT_DEPS_ROOT}/lib/libjson-c.a")
    set(json-c_DIR "${PREBUILT_DEPS_ROOT}/lib/cmake/json-c" CACHE PATH "" FORCE)
    set(JSONC_INCLUDE_DIR "${PREBUILT_DEPS_ROOT}/include/json-c" CACHE PATH "" FORCE)
    set(JSONC_LIBRARY "${PREBUILT_DEPS_ROOT}/lib/libjson-c.a" CACHE FILEPATH "" FORCE)
endif()
if(EXISTS "${PREBUILT_DEPS_ROOT}/lib/libcurl.a")
    set(CURL_DIR "${PREBUILT_DEPS_ROOT}/lib/cmake/CURL" CACHE PATH "" FORCE)
    set(CURL_INCLUDE_DIR "${PREBUILT_DEPS_ROOT}/include" CACHE PATH "" FORCE)
    set(CURL_LIBRARY "${PREBUILT_DEPS_ROOT}/lib/libcurl.a" CACHE FILEPATH "" FORCE)
    set(CHIAKI_USE_SYSTEM_CURL ON CACHE BOOL "" FORCE)
endif()

# Build ONLY chiaki-lib (disable Qt GUI, CLI, tests, Borealis, RUDP/UPnP, FFmpeg, and chiaki-ng's own android/app)
set(CHIAKI_ENABLE_TESTS OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_CLI OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_GUI OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_ANDROID OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_BOREALIS OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_RUDP OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_SPEEX OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_SETSU OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_FFMPEG_DECODER OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_PI_DECODER OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_STEAMDECK_NATIVE OFF CACHE BOOL "" FORCE)
set(CHIAKI_ENABLE_STEAM_SHORTCUT OFF CACHE BOOL "" FORCE)
set(CHIAKI_LIB_ENABLE_OPUS ON CACHE BOOL "" FORCE)
set(CHIAKI_LIB_ENABLE_MBEDTLS OFF CACHE BOOL "" FORCE)
set(CHIAKI_USE_SYSTEM_NANOPB OFF CACHE BOOL "" FORCE)
set(CHIAKI_USE_SYSTEM_JERASURE OFF CACHE BOOL "" FORCE)
set(CHIAKI_USE_SYSTEM_GFCOMPLETE OFF CACHE BOOL "" FORCE)

add_subdirectory("${CHIAKI_ROOT}" "${CMAKE_CURRENT_BINARY_DIR}/chiaki-ng" EXCLUDE_FROM_ALL)

if(NOT TARGET chiaki-lib)
    message(FATAL_ERROR "chiaki-lib CMake target was not created from third_party/chiaki-ng. Refusing to build stub library.")
endif()

add_library(chiaki_jni SHARED chiaki_jni.cpp)
target_compile_definitions(chiaki_jni PRIVATE CROWN_HAS_LIBCHIAKI=1)

find_library(ANDROID_LOG_LIB log REQUIRED)
find_library(ANDROID_LIB android REQUIRED)
find_library(MEDIANDK_LIB mediandk REQUIRED)
find_library(ZLIB_LIB z REQUIRED)

target_include_directories(chiaki_jni PRIVATE
    "${CHIAKI_ROOT}/lib/include"
    "${CMAKE_CURRENT_BINARY_DIR}/chiaki-ng/lib/include"
    "${PREBUILT_DEPS_ROOT}/include"
)

target_link_libraries(chiaki_jni PRIVATE
    chiaki-lib
    "${PREBUILT_DEPS_ROOT}/lib/libopus.a"
    "${PREBUILT_DEPS_ROOT}/lib/libssl.a"
    "${PREBUILT_DEPS_ROOT}/lib/libcrypto.a"
    ${ANDROID_LOG_LIB}
    ${ANDROID_LIB}
    ${MEDIANDK_LIB}
    ${ZLIB_LIB}
)
