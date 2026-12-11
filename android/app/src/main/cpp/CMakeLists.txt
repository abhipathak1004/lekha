cmake_minimum_required(VERSION 3.22.1)
project(lekha_llm LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LLAMA_DIR ${CMAKE_CURRENT_LIST_DIR}/llama.cpp)
if(NOT EXISTS ${LLAMA_DIR}/CMakeLists.txt)
    message(FATAL_ERROR "llama.cpp is missing. Run: python3 tools/fetch_android_libs.py")
endif()

# One static copy of llama.cpp inside our own library, with only what a phone needs.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# The OnePlus 11 (Snapdragon 8 Gen 2) has dot-product and int8 matrix instructions.
set(GGML_CPU_ARM_ARCH "armv8.6-a+i8mm+dotprod" CACHE STRING "" FORCE)
add_subdirectory(${LLAMA_DIR} llama)

add_library(lekha_llm SHARED lekha_llm_jni.cpp)
target_include_directories(lekha_llm PRIVATE
    ${CMAKE_CURRENT_LIST_DIR}
    ${LLAMA_DIR}/common
    ${LLAMA_DIR}/include
    ${LLAMA_DIR}/ggml/include)
target_link_libraries(lekha_llm llama llama-common android log)
