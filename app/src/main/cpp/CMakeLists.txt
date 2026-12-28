cmake_minimum_required(VERSION 3.22)
project(touchcat LANGUAGES CXX)

add_library(touchcat SHARED engine.cpp jni.cpp catcursor/play/play.cpp)
target_compile_features(touchcat PRIVATE cxx_std_20)
# The software rasterizer also runs in debug builds on the preview screen.
target_compile_options(touchcat PRIVATE -O2 -fvisibility=hidden)
target_link_libraries(touchcat PRIVATE jnigraphics)
