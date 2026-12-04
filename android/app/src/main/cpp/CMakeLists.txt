cmake_minimum_required(VERSION 3.22.1)
project(surroundlink_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)

set(OPUS_BUILD_SHARED_LIBRARY OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
add_subdirectory("${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/opus" opus_build)
target_compile_options(opus PRIVATE -O2)

set(SL_SOURCES
    OboeAudioEngine.cpp
    OpusCodec.cpp
    JniBridge.cpp
)

add_library(surroundlink_native SHARED ${SL_SOURCES})
target_link_options(surroundlink_native PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(surroundlink_native PRIVATE oboe::oboe Opus::opus ${log-lib})
