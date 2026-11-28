cmake_minimum_required(VERSION 3.22.1)
project(englishomega_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# JNI bridge is intentionally isolated. Upstream engines are wired as pinned
# source dependencies in a later native build step; no fake inference is returned.
add_library(englishomega_native SHARED native_bridge.cpp)
find_library(log-lib log)
target_link_libraries(englishomega_native ${log-lib})
