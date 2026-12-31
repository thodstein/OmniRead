cmake_minimum_required(VERSION 3.22.1)
project(omniread_native CXX)

add_library(omniread_native SHARED omniread_native.cpp)
target_compile_options(omniread_native PRIVATE -O2 -fvisibility=hidden -Wall -Wextra)
target_link_libraries(omniread_native log)
