# The small language models that run on the phone: llama.cpp, with the few functions ai/Llm.kt calls.
# Built by scripts/build-native.sh, which fetches llama.cpp and passes its place as LLAMA.
cmake_minimum_required(VERSION 3.22)
project(localboli_ai C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
# would be one more library to ship
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
add_compile_options(-ffunction-sections -fdata-sections)
add_subdirectory("${LLAMA}" llama EXCLUDE_FROM_ALL)

add_library(localboli_ai SHARED ai.cpp)
target_link_libraries(localboli_ai PRIVATE llama)
target_link_options(localboli_ai PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections -Wl,-z,max-page-size=16384 -Wl,--no-undefined)
