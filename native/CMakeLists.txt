# proJV Android demo -- native side (design 07 section 3.3, C1).
#
# One CMake project, three layers, each built for the ABI the NDK toolchain
# selected (ANDROID_ABI):
#
#   mbedTLS 3.6.2   -- the TLS backend. The NDK ships no OpenSSL, so HTTPS for
#                      the vendored libcurl comes from mbedTLS;
#   libcurl 8.21.0  -- the vendored copy, built with CURL_USE_MBEDTLS=ON;
#   proJV_lib       -- the engine itself (the same sources the desktop builds),
#                      via add_subdirectory(PROJV_ROOT);
#   projv_jni       -- the shared library the app loads with System.loadLibrary.
cmake_minimum_required(VERSION 3.22)
project(projv_android_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Android 15+ runs on 16 KB page sizes (and the system warns about libraries
# aligned to 4 KB). NDK r27 still links with 4 KB by default; ask for 16 KB
# LOAD alignment on every shared library this project links.
add_link_options(-Wl,-z,max-page-size=16384)

if(NOT ANDROID)
    message(FATAL_ERROR "this project builds for Android only: pass the NDK toolchain file")
endif()

# Where the proJV checkout lives. Default: a sibling of this project (D:\ws\proJV).
set(PROJV_ROOT "${CMAKE_CURRENT_LIST_DIR}/../../proJV" CACHE PATH "proJV checkout")
if(NOT EXISTS "${PROJV_ROOT}/CMakeLists.txt")
    message(FATAL_ERROR "proJV not found at ${PROJV_ROOT}; pass -DPROJV_ROOT=...")
endif()
set(MBEDTLS_ROOT "${CMAKE_CURRENT_LIST_DIR}/../third_party/mbedtls-3.6.2")
set(CURL_ROOT "${PROJV_ROOT}/projv_harness/external/curl-8.21.0")

# --- 1. mbedTLS -------------------------------------------------------------
set(ENABLE_TESTING OFF CACHE BOOL "" FORCE)
set(ENABLE_PROGRAMS OFF CACHE BOOL "" FORCE)
set(MBEDTLS_FATAL_WARNINGS OFF CACHE BOOL "" FORCE)
add_subdirectory("${MBEDTLS_ROOT}" mbedtls EXCLUDE_FROM_ALL)

# --- 2. libcurl with mbedTLS ------------------------------------------------
set(CURL_USE_MBEDTLS ON CACHE BOOL "" FORCE)
set(CURL_USE_OPENSSL OFF CACHE BOOL "" FORCE)
set(BUILD_CURL_EXE OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(CURL_DISABLE_LDAP ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_LDAPS ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_RTSP ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_POP3 ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_IMAP ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_SMTP ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_GOPHER ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_MQTT ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_DICT ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_TFTP ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_TELNET ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_FILE ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_FTP ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_SMB ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_WEBSOCKETS ON CACHE BOOL "" FORCE)
set(CURL_USE_LIBPSL OFF CACHE BOOL "" FORCE)
set(USE_LIBIDN2 OFF CACHE BOOL "" FORCE)
set(USE_NGHTTP2 OFF CACHE BOOL "" FORCE)
set(CURL_ZLIB OFF CACHE BOOL "" FORCE)
set(CURL_BROTLI OFF CACHE BOOL "" FORCE)
set(CURL_ZSTD OFF CACHE BOOL "" FORCE)
# curl's FindMbedTLS takes these as given when preset (cmake/FindMbedTLS.cmake).
set(MBEDTLS_INCLUDE_DIR "${MBEDTLS_ROOT}/include" CACHE PATH "" FORCE)
set(MBEDTLS_LIBRARY mbedtls CACHE STRING "" FORCE)
set(MBEDX509_LIBRARY mbedx509 CACHE STRING "" FORCE)
set(MBEDCRYPTO_LIBRARY mbedcrypto CACHE STRING "" FORCE)
add_subdirectory("${CURL_ROOT}" curl EXCLUDE_FROM_ALL)

# --- 3. proJV_lib -----------------------------------------------------------
# The host hands curl in (see PROJV_ROOT/CMakeLists.txt, the ANDROID branch).
set(CURL_INCLUDE_DIR "${CURL_ROOT}/include")
set(CURL_LIBRARY libcurl)
add_subdirectory("${PROJV_ROOT}" projv)

# --- 4. JNI bridge ----------------------------------------------------------
add_library(projv_jni SHARED projv_jni.cpp)
target_link_libraries(projv_jni PRIVATE proJV_lib log)
target_compile_options(projv_jni PRIVATE -fvisibility=hidden)
# The bridge includes the vendored json.hpp directly (projv_harness/external).
target_include_directories(projv_jni PRIVATE "${PROJV_ROOT}/projv_harness/external")
target_include_directories(projv_jni PRIVATE "${PROJV_ROOT}/projv_harness")
