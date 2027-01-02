cmake_minimum_required(VERSION 3.22.1)
project(tinyasr_jni C)

set(TINYASR_PREBUILT_EXTERNAL "/tmp/tinyasr-prebuilt/${ANDROID_ABI}/libtinyasr.a")
set(TINYASR_PREBUILT_LOCAL "${CMAKE_CURRENT_SOURCE_DIR}/libs/${ANDROID_ABI}/libtinyasr.a")

if(EXISTS "${TINYASR_PREBUILT_EXTERNAL}")
    set(TINYASR_PREBUILT_LIB "${TINYASR_PREBUILT_EXTERNAL}")
elseif(EXISTS "${TINYASR_PREBUILT_LOCAL}")
    set(TINYASR_PREBUILT_LIB "${TINYASR_PREBUILT_LOCAL}")
else()
    message(FATAL_ERROR "Missing prebuilt TinyASR archive at ${TINYASR_PREBUILT_EXTERNAL} or ${TINYASR_PREBUILT_LOCAL}. Run native/build_tinyasr_android.sh first.")
endif()

add_library(tinyasr_static STATIC IMPORTED)
set_target_properties(tinyasr_static PROPERTIES
    IMPORTED_LOCATION "${TINYASR_PREBUILT_LIB}"
)

add_library(tinyasr_jni SHARED tinyasr_jni.c)

target_include_directories(tinyasr_jni PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/include")
target_link_options(tinyasr_jni PRIVATE "-Wl,-z,max-page-size=16384")

find_library(log-lib log)

target_link_libraries(tinyasr_jni
    tinyasr_static
    ${log-lib}
    m
    dl
)
