cmake_minimum_required(VERSION 3.24)
project(NeuralNoteCLI VERSION 0.1.0 LANGUAGES C CXX)

include(FetchContent)
find_package(PkgConfig REQUIRED)
pkg_check_modules(AUDIO REQUIRED IMPORTED_TARGET sndfile libswresample libavutil)

set(MUSCRIPTOR_METAL_PRECOMPILED OFF CACHE BOOL "Precompile Metal shaders")
FetchContent_Declare(muscriptor
    GIT_REPOSITORY https://github.com/DamRsn/muscriptor.cpp.git
    GIT_TAG 6edb16425d1d6b4c2a13f062659777066a2424c9
    SOURCE_SUBDIR cpp
)
set(JSON_BuildTests OFF CACHE BOOL "Build JSON library tests")
FetchContent_Declare(nlohmann_json
    GIT_REPOSITORY https://github.com/nlohmann/json.git
    GIT_TAG 55f93686c01528224f448c19128836e7df245f72
)
FetchContent_MakeAvailable(muscriptor nlohmann_json)

add_executable(neuralnote src/main.cpp src/audio.cpp src/midi.cpp)
target_compile_features(neuralnote PRIVATE cxx_std_23)
target_compile_definitions(neuralnote PRIVATE NEURALNOTE_VERSION="${PROJECT_VERSION}")
target_link_libraries(neuralnote PRIVATE muscriptor_ggml PkgConfig::AUDIO nlohmann_json::nlohmann_json)
install(TARGETS neuralnote RUNTIME DESTINATION bin)
