cmake_minimum_required(VERSION 3.22.1)
project(ultimate_needle C CXX)

# The bridge between Kotlin and Cactus Needle's engine. The engine itself (libneedle.a, Apache-2.0) is fetched by
# scripts/fetch-needle.sh; when it is missing, or for processors it doesn't ship for, the bridge builds as a stub.
set(NEEDLE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/needle/${ANDROID_ABI}")
add_library(ultimate_needle SHARED needle_jni.c)
target_link_libraries(ultimate_needle log m)
if(WITH_NEEDLE AND EXISTS "${NEEDLE_DIR}/libneedle.a")
  target_compile_definitions(ultimate_needle PRIVATE HAVE_NEEDLE=1)
  target_include_directories(ultimate_needle PRIVATE "${NEEDLE_DIR}")
  # The engine is C++; the whole archive keeps its static initialisers.
  target_link_libraries(ultimate_needle "${NEEDLE_DIR}/libneedle.a" atomic)
  set_target_properties(ultimate_needle PROPERTIES LINKER_LANGUAGE CXX)
endif()

# TinyASR, the small speech recognizer (scripts/fetch-tinyasr.sh builds it). Only for the editions that use it, and only
# for processors it was built for: elsewhere there is no library, and Kotlin uses the phone's recognizer.
set(TINYASR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/tinyasr/${ANDROID_ABI}")
if(WITH_NEEDLE AND EXISTS "${TINYASR_DIR}/libtinyasr.a")
  add_library(ultimate_tinyasr SHARED tinyasr_jni.c)
  target_include_directories(ultimate_tinyasr PRIVATE "${TINYASR_DIR}")
  target_link_libraries(ultimate_tinyasr "${TINYASR_DIR}/libtinyasr.a" log m dl)
endif()
