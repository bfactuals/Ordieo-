cmake_minimum_required(VERSION 3.22.1)
project(tinyasr_jni C)

set(TINYASR_ROOT "${CMAKE_SOURCE_DIR}/../../../../third_party/tinyasr")
set(TINYASR_STATIC_LIB "${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libtinyasr.a")

add_library(tinyasr_static STATIC IMPORTED)
set_target_properties(tinyasr_static PROPERTIES
    IMPORTED_LOCATION "${TINYASR_STATIC_LIB}"
)

add_library(tinyasr_jni SHARED tinyasr_jni.c)

target_include_directories(tinyasr_jni PRIVATE "${TINYASR_ROOT}/include")
target_link_libraries(tinyasr_jni
    tinyasr_static
    m
    dl
    log
)
