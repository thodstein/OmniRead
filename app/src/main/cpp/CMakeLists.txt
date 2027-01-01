cmake_minimum_required(VERSION 3.22.1)
project(omniread_native C CXX)
# Limit concurrent native compilations: the SQLite amalgamation needs a lot of RAM.
set_property(GLOBAL PROPERTY JOB_POOLS compile_pool=2 link_pool=1)
set(CMAKE_JOB_POOL_COMPILE compile_pool)
set(CMAKE_JOB_POOL_LINK link_pool)

add_library(omniread_native SHARED omniread_native.cpp)
target_compile_options(omniread_native PRIVATE -O2 -fvisibility=hidden -Wall -Wextra)
target_link_libraries(omniread_native log)

# SQLite amalgamation + sqlite-vec (vendored donors, see tools/update_donors.py)
set(SQLITE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/sqlite)
set(SQLITE_VEC_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/sqlite_vec)
add_library(omniread_sqlitevec SHARED
    sqlite_vec_jni.cpp
    ${SQLITE_VEC_DIR}/sqlite-vec.c
    ${SQLITE_DIR}/sqlite3.c
)
target_compile_definitions(omniread_sqlitevec PRIVATE
    SQLITE_CORE=1
    SQLITE_THREADSAFE=1
    SQLITE_OMIT_LOAD_EXTENSION=1
    SQLITE_DQS=0
    SQLITE_DEFAULT_MEMSTATUS=0
    SQLITE_ENABLE_FTS5=1
)
target_include_directories(omniread_sqlitevec PRIVATE ${SQLITE_DIR} ${SQLITE_VEC_DIR})
set_source_files_properties(${SQLITE_DIR}/sqlite3.c PROPERTIES COMPILE_OPTIONS "-w;-O0")
set_source_files_properties(${SQLITE_VEC_DIR}/sqlite-vec.c PROPERTIES COMPILE_OPTIONS "-w;-O1")
target_compile_options(omniread_sqlitevec PRIVATE -O2 -fvisibility=hidden -Wall)
target_link_libraries(omniread_sqlitevec log dl m)
