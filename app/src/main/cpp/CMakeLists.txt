cmake_minimum_required(VERSION 3.22.1)
project(tinyasr_jni LANGUAGES C)

set(TINYASR_STATIC_LIB "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libtinyasr.a")
if(NOT EXISTS "${TINYASR_STATIC_LIB}")
    message(FATAL_ERROR "Missing ${TINYASR_STATIC_LIB}. Run native/build_tinyasr_android.sh first.")
endif()

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES
    IMPORTED_LOCATION "${TINYASR_STATIC_LIB}"
)

add_library(tinyasr_jni SHARED tinyasr_jni.c)

target_compile_features(tinyasr_jni PRIVATE c_std_11)
target_include_directories(tinyasr_jni PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/include")
target_link_options(tinyasr_jni PRIVATE "-Wl,-z,max-page-size=16384")

find_library(log-lib log)

target_link_libraries(tinyasr_jni
    tinyasr
    ${log-lib}
    m
    dl
)
