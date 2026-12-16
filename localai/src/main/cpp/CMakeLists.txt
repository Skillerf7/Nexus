cmake_minimum_required(VERSION 3.22.1)
project(nexus_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()

# llama.cpp (MIT-Lizenz) wird beim Konfigurieren in einer festen Version geholt (braucht Internet im Build, z. B. GitHub Actions).
# Version ändern: -DLLAMA_CPP_TAG=<tag> (siehe localai/build.gradle.kts, Property nexusLlamaTag).
set(LLAMA_CPP_TAG "v1.0.0" CACHE STRING "llama.cpp Git-Tag")

include(FetchContent)

# Nur die Bibliothek bauen: kein Server, keine Beispiele, keine Tests, kein curl.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
# Konservative CPU-Basis (läuft auf jedem arm64-Gerät); keine GPU-/NPU-Backends.
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
  llama
  GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
  GIT_TAG ${LLAMA_CPP_TAG}
  GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(llama)

add_library(nexus_llama SHARED nexus_llama.cpp)
find_library(log-lib log)
target_link_libraries(nexus_llama PRIVATE llama ${log-lib})
# Android 15+/16: 16-KB-Seitengröße
target_link_options(nexus_llama PRIVATE -Wl,-z,max-page-size=16384)
