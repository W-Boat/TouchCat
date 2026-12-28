cmake_minimum_required(VERSION 3.22)
project(touchcat_tests LANGUAGES CXX)

enable_testing()
find_package(PNG REQUIRED)
set(ENGINE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/cpp")
add_library(test_engine STATIC "${ENGINE_DIR}/engine.cpp" "${ENGINE_DIR}/catcursor/play/play.cpp")
target_include_directories(test_engine PUBLIC "${ENGINE_DIR}")
target_compile_features(test_engine PUBLIC cxx_std_20)

add_executable(native_tests tests.cpp)
target_link_libraries(native_tests PRIVATE test_engine PNG::PNG)
add_test(NAME native_engine COMMAND native_tests)

add_executable(tuning_tests tuning/tuning_tests.cpp)
target_link_libraries(tuning_tests PRIVATE test_engine)
add_test(NAME motion_and_play COMMAND tuning_tests)

add_executable(silhouettes silhouettes.cpp)
target_include_directories(silhouettes PRIVATE "${ENGINE_DIR}")
target_compile_features(silhouettes PRIVATE cxx_std_20)
add_test(NAME attached_limbs COMMAND silhouettes)
