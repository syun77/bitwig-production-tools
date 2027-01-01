cmake_minimum_required(VERSION 3.22)
set(CMAKE_OSX_DEPLOYMENT_TARGET 12.0)
project(MORPH VERSION 0.3.0 LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_OBJCXX_STANDARD 20)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
set(modules "${CMAKE_CURRENT_SOURCE_DIR}/upstream/modules")
add_subdirectory(upstream/modules/juce EXCLUDE_FROM_ALL)
add_subdirectory(upstream/modules/clap-juce-extensions EXCLUDE_FROM_ALL)
foreach(module gin gin_dsp gin_graphics gin_gui gin_metadata gin_network gin_plugin gin_simd gin_standaloneplugin)
    juce_add_module("${modules}/gin/modules/${module}")
endforeach()
juce_add_module("${modules}/melatonin_inspector")
set(src "${CMAKE_CURRENT_SOURCE_DIR}/upstream/plugin/Source")
set(overlay "${CMAKE_CURRENT_BINARY_DIR}/morph")
find_package(Python3 REQUIRED COMPONENTS Interpreter)
file(GLOB inputs CONFIGURE_DEPENDS "${src}/*.cpp" "${src}/*.h")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS
    processor.py ${inputs} "${src}/../Resources/layout.json")
execute_process(COMMAND "${Python3_EXECUTABLE}" "${CMAKE_CURRENT_SOURCE_DIR}/processor.py"
    "${src}" "${overlay}" COMMAND_ERROR_IS_FATAL ANY)
juce_add_binary_data(MORPH_Assets SOURCES "${overlay}/layout.json")
juce_add_plugin(MORPH
    COMPANY_NAME "PHAZ6 Audio" BUNDLE_ID audio.phaz6.morph
    PLUGIN_MANUFACTURER_CODE PhAz PLUGIN_CODE Mrph
    IS_SYNTH TRUE NEEDS_MIDI_INPUT TRUE EDITOR_WANTS_KEYBOARD_FOCUS TRUE
    COPY_PLUGIN_AFTER_BUILD FALSE)
clap_juce_extensions_plugin(TARGET MORPH CLAP_ID "audio.phaz6.morph" CLAP_FEATURES instrument synthesizer)
add_dependencies(MORPH_All MORPH_CLAP)
juce_generate_juce_header(MORPH)

file(GLOB sources CONFIGURE_DEPENDS "${overlay}/*.cpp" "${src}/FX/*.cpp")
target_sources(MORPH PRIVATE ${sources} "${modules}/MTS-ESP/Client/libMTSClient.cpp")
target_include_directories(MORPH PRIVATE "${src}" "../common" "${CMAKE_CURRENT_SOURCE_DIR}")
target_link_libraries(MORPH PRIVATE MORPH_Assets gin gin_dsp gin_graphics gin_gui gin_plugin gin_simd gin_standaloneplugin
    melatonin_inspector juce::juce_audio_utils juce::juce_cryptography juce::juce_gui_extra juce::juce_recommended_config_flags)
target_compile_definitions(MORPH PRIVATE JUCE_COREGRAPHICS_DRAW_ASYNC=1 JUCE_MODAL_LOOPS_PERMITTED=0
    JUCE_WEB_BROWSER=0 JUCE_USE_FLAC=1 JUCE_USE_CURL=0 JUCE_USE_MP3AUDIOFORMAT=0 JUCE_USE_LAME_AUDIO_FORMAT=0)
